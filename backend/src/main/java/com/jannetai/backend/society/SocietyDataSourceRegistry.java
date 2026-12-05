package com.jannetai.backend.society;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One small connection pool per society database, created on first use.
 *
 * <p>Each pool logs in as that society's own MySQL user, which MySQL only lets
 * into that one database. Pools keep no idle connections (minimum idle 0) and
 * close idle ones after {@code app.society.pool-idle-timeout-ms}, so societies
 * that are not in use cost almost no memory on a small server.
 */
@Component
public class SocietyDataSourceRegistry implements DisposableBean {

    private final SocietyProperties properties;
    private final SocietyCredentials credentials;
    private final Map<String, HikariDataSource> pools = new ConcurrentHashMap<>();

    public SocietyDataSourceRegistry(SocietyProperties properties, SocietyCredentials credentials) {
        this.properties = properties;
        this.credentials = credentials;
    }

    /** The pool for one society database, using that society's own MySQL user. */
    public DataSource forDatabase(String dbName) {
        if (!properties.isConfigured()) {
            throw new SocietyNotConfiguredException();
        }
        String db = SocietyNames.requireSocietyDbName(dbName);
        return pools.computeIfAbsent(db, this::createPool);
    }

    /** Closes one society's pool, e.g. after the society is suspended. */
    public void evict(String dbName) {
        HikariDataSource pool = pools.remove(dbName);
        if (pool != null) {
            pool.close();
        }
    }

    /** Number of open pools; used by tests and monitoring. */
    public int poolCount() {
        return pools.size();
    }

    private HikariDataSource createPool(String db) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("society-" + db);
        config.setJdbcUrl(properties.jdbcUrl(db));
        config.setUsername(credentials.usernameFor(db));
        config.setPassword(credentials.passwordFor(db));
        config.setMaximumPoolSize(Math.max(1, properties.getPoolMaxSize()));
        config.setMinimumIdle(0);
        config.setIdleTimeout(Math.max(10_000, properties.getPoolIdleTimeoutMs()));
        config.setConnectionTimeout(Math.max(250, properties.getConnectionTimeoutMs()));
        // Do not open a connection while building the pool; fail on first real use instead.
        config.setInitializationFailTimeout(-1);
        return new HikariDataSource(config);
    }

    @Override
    public void destroy() {
        pools.values().forEach(HikariDataSource::close);
        pools.clear();
    }
}
