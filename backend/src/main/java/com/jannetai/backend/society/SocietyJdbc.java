package com.jannetai.backend.society;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.function.Function;

/**
 * Database access for society features. Every query made through
 * {@link #current()} runs in the current request's society database, as that
 * society's own MySQL user.
 *
 * <p>Society features use plain JDBC on purpose: the application's JPA
 * EntityManager stays bound to the platform database only, so a society query
 * can never fall back to it.
 */
@Component
public class SocietyJdbc {

    private final SocietyDataSourceRegistry registry;

    public SocietyJdbc(SocietyDataSourceRegistry registry) {
        this.registry = registry;
    }

    /** Queries for the current request's society (HTTP 403 if the request has none). */
    public NamedParameterJdbcTemplate current() {
        return new NamedParameterJdbcTemplate(registry.forDatabase(SocietyContext.require().dbName()));
    }

    /**
     * Runs several statements in the current request's society database as one
     * transaction: all of them are saved, or none (e.g. a CSV import).
     */
    public <T> T inTransaction(Function<NamedParameterJdbcTemplate, T> work) {
        DataSource dataSource = registry.forDatabase(SocietyContext.require().dbName());
        NamedParameterJdbcTemplate db = new NamedParameterJdbcTemplate(dataSource);
        return new TransactionTemplate(new DataSourceTransactionManager(dataSource))
                .execute(status -> work.apply(db));
    }

    /**
     * Same as {@link #inTransaction(Function)} for a named society database.
     * Only for system work outside a member's request (scheduled jobs, tests).
     */
    public <T> T inTransaction(String dbName, Function<NamedParameterJdbcTemplate, T> work) {
        DataSource dataSource = registry.forDatabase(dbName);
        NamedParameterJdbcTemplate db = new NamedParameterJdbcTemplate(dataSource);
        return new TransactionTemplate(new DataSourceTransactionManager(dataSource))
                .execute(status -> work.apply(db));
    }

    /**
     * Queries for a named society database. Only for system work that is not
     * part of a member's request (provisioning checks, scheduled jobs, tests);
     * request handlers must use {@link #current()}.
     */
    public NamedParameterJdbcTemplate forDatabase(String dbName) {
        return new NamedParameterJdbcTemplate(registry.forDatabase(dbName));
    }
}
