package com.jannetai.backend.society;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Creates a society's own database and MySQL user, and runs the society
 * migrations ({@code database/society-migrations}) in it.
 *
 * <p>Uses the provisioner account ({@code app.society.provisioner-*}), which
 * may CREATE DATABASE, CREATE USER and GRANT. The society user only gets
 * SELECT, INSERT, UPDATE and DELETE, table by table, on its own database's
 * application tables. It has no rights on any other database, cannot create,
 * change or drop tables, and cannot touch Flyway's migration history.
 *
 * <p>DDL statements cannot use JDBC placeholders, so every database name is
 * checked with {@link SocietyNames#requireSocietyDbName}, every password with
 * {@link #SAFE_PASSWORD}, the user host with {@link #SAFE_HOST} and every table
 * name with {@link #SAFE_TABLE} before it is placed in a statement.
 */
@Component
public class SocietyProvisioner {

    static final String MIGRATIONS_LOCATION = "classpath:db/society-migration";
    static final String HISTORY_TABLE = "flyway_schema_history";

    private static final Logger log = LoggerFactory.getLogger(SocietyProvisioner.class);
    private static final Pattern SAFE_PASSWORD = Pattern.compile("^[A-Za-z0-9_-]{20,}$");
    private static final Pattern SAFE_HOST = Pattern.compile("^[A-Za-z0-9.%_:-]{1,60}$");
    private static final Pattern SAFE_TABLE = Pattern.compile("^[a-z][a-z0-9_]{0,63}$");

    private final SocietyProperties properties;
    private final SocietyCredentials credentials;

    public SocietyProvisioner(SocietyProperties properties, SocietyCredentials credentials) {
        this.properties = properties;
        this.credentials = credentials;
    }

    /**
     * For a brand-new society: refuses if the database already exists, so a
     * leftover database (and its data) is never silently adopted by a new
     * society that happens to reuse the same code.
     */
    public int provisionNew(String dbName) {
        requireConfigured();
        String db = SocietyNames.requireSocietyDbName(dbName);
        if (databaseExists(db)) {
            throw new IllegalStateException("Database " + db + " already exists; choose another society code");
        }
        return provision(db);
    }

    /**
     * Creates or repairs the database and user, then migrates the schema and
     * refreshes the user's table grants. Safe to run again: it finishes a
     * half-created society and re-syncs the password with the current secret.
     * Returns the number of migrations applied.
     */
    public int provision(String dbName) {
        requireConfigured();
        String db = SocietyNames.requireSocietyDbName(dbName);
        String user = credentials.usernameFor(db);
        String host = userHost();
        String password = credentials.passwordFor(db);
        if (!SAFE_PASSWORD.matcher(password).matches()) {
            throw new IllegalStateException("Derived society password has unexpected characters");
        }
        try (Connection connection = provisionerConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE IF NOT EXISTS `" + db
                    + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
            statement.execute("CREATE USER IF NOT EXISTS '" + user + "'@'" + host + "' IDENTIFIED BY '"
                    + password + "'");
            statement.execute("ALTER USER '" + user + "'@'" + host + "' IDENTIFIED BY '" + password + "'");
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not create database or user for society database " + db, ex);
        }
        int applied = migrate(db);
        log.info("Society database {} provisioned ({} migration(s) applied)", db, applied);
        return applied;
    }

    /**
     * Applies pending society migrations to one society database, then grants
     * the society user access to every application table (new tables from the
     * migrations included). Returns the number of migrations applied.
     */
    public int migrate(String dbName) {
        requireConfigured();
        String db = SocietyNames.requireSocietyDbName(dbName);
        MigrateResult result = Flyway.configure(SocietyProvisioner.class.getClassLoader())
                .dataSource(properties.jdbcUrl(db), properties.getProvisionerUsername(),
                        properties.getProvisionerPassword())
                .locations(MIGRATIONS_LOCATION)
                .table(HISTORY_TABLE)
                .failOnMissingLocations(true)
                .validateOnMigrate(true)
                .load()
                .migrate();
        grantTables(db);
        return result.migrationsExecuted;
    }

    /**
     * Removes a society database and its user. Package-private on purpose:
     * only the isolation tests use it to clean up after themselves. Deleting a
     * real society's data is not a feature of this application.
     */
    void dropForTests(String dbName) {
        requireConfigured();
        String db = SocietyNames.requireSocietyDbName(dbName);
        try (Connection connection = provisionerConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS `" + db + "`");
            statement.execute("DROP USER IF EXISTS '" + db + "'@'" + userHost() + "'");
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not drop society database " + db, ex);
        }
    }

    private void grantTables(String db) {
        String user = credentials.usernameFor(db);
        String host = userHost();
        try (Connection connection = provisionerConnection();
             Statement statement = connection.createStatement()) {
            for (String table : applicationTables(connection, db)) {
                statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `" + db + "`.`" + table
                        + "` TO '" + user + "'@'" + host + "'");
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not grant table access for society database " + db, ex);
        }
    }

    private static List<String> applicationTables(Connection connection, String db) throws SQLException {
        List<String> tables = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT table_name FROM information_schema.tables "
                        + "WHERE table_schema = ? AND table_type = 'BASE TABLE' ORDER BY table_name")) {
            query.setString(1, db);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    String table = rows.getString(1);
                    if (HISTORY_TABLE.equalsIgnoreCase(table)) {
                        continue;
                    }
                    if (!SAFE_TABLE.matcher(table).matches()) {
                        throw new IllegalStateException("Unexpected table name in " + db + ": " + table);
                    }
                    tables.add(table);
                }
            }
        }
        return tables;
    }

    private boolean databaseExists(String db) {
        try (Connection connection = provisionerConnection();
             PreparedStatement query = connection.prepareStatement(
                     "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = ?")) {
            query.setString(1, db);
            try (ResultSet rows = query.executeQuery()) {
                return rows.next() && rows.getInt(1) > 0;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Could not check for database " + db, ex);
        }
    }

    private String userHost() {
        String host = properties.getDbUserHost();
        if (host == null || !SAFE_HOST.matcher(host).matches()) {
            throw new IllegalStateException("app.society.db-user-host has unexpected characters: " + host);
        }
        return host;
    }

    private Connection provisionerConnection() throws SQLException {
        return DriverManager.getConnection(properties.jdbcUrl(""), properties.getProvisionerUsername(),
                properties.getProvisionerPassword());
    }

    private void requireConfigured() {
        if (!properties.isConfigured()) {
            throw new SocietyNotConfiguredException();
        }
    }
}
