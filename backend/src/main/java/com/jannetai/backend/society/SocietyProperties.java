package com.jannetai.backend.society;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;

/**
 * JanNet Society settings ({@code app.society.*} in application.yml).
 *
 * <p>Each society has its own MySQL database and its own MySQL user. The
 * provisioner account creates them; requests always use the society user.
 * Society features are switched off until {@link #isConfigured()} is true.
 */
@ConfigurationProperties(prefix = "app.society")
public class SocietyProperties {

    /** Minimum length of {@link #credentialSecret}, in bytes (256 bits). */
    public static final int MIN_SECRET_BYTES = 32;

    private String dbHost = "localhost";
    private int dbPort = 3306;
    private String dbUrlOptions = "useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=utf8";
    /** Host part of each society MySQL user ('%' = any host). Narrow it in production, e.g. 172.18.%. */
    private String dbUserHost = "%";
    private String provisionerUsername;
    private String provisionerPassword;
    private String credentialSecret;
    private int poolMaxSize = 3;
    private long poolIdleTimeoutMs = 300_000;
    private long connectionTimeoutMs = 5_000;

    /** True when both the provisioner account and a strong credential secret are set. */
    public boolean isConfigured() {
        return provisionerUsername != null && !provisionerUsername.isBlank()
                && credentialSecret != null
                && credentialSecret.getBytes(StandardCharsets.UTF_8).length >= MIN_SECRET_BYTES;
    }

    /** JDBC URL for one database on the society MySQL server. */
    public String jdbcUrl(String databaseName) {
        String url = "jdbc:mysql://" + dbHost + ":" + dbPort + "/" + databaseName;
        return dbUrlOptions == null || dbUrlOptions.isBlank() ? url : url + "?" + dbUrlOptions;
    }

    public String getDbHost() {
        return dbHost;
    }

    public void setDbHost(String dbHost) {
        this.dbHost = dbHost;
    }

    public int getDbPort() {
        return dbPort;
    }

    public void setDbPort(int dbPort) {
        this.dbPort = dbPort;
    }

    public String getDbUrlOptions() {
        return dbUrlOptions;
    }

    public void setDbUrlOptions(String dbUrlOptions) {
        this.dbUrlOptions = dbUrlOptions;
    }

    public String getDbUserHost() {
        return dbUserHost;
    }

    public void setDbUserHost(String dbUserHost) {
        this.dbUserHost = dbUserHost;
    }

    public String getProvisionerUsername() {
        return provisionerUsername;
    }

    public void setProvisionerUsername(String provisionerUsername) {
        this.provisionerUsername = provisionerUsername;
    }

    public String getProvisionerPassword() {
        return provisionerPassword;
    }

    public void setProvisionerPassword(String provisionerPassword) {
        this.provisionerPassword = provisionerPassword;
    }

    public String getCredentialSecret() {
        return credentialSecret;
    }

    public void setCredentialSecret(String credentialSecret) {
        this.credentialSecret = credentialSecret;
    }

    public int getPoolMaxSize() {
        return poolMaxSize;
    }

    public void setPoolMaxSize(int poolMaxSize) {
        this.poolMaxSize = poolMaxSize;
    }

    public long getPoolIdleTimeoutMs() {
        return poolIdleTimeoutMs;
    }

    public void setPoolIdleTimeoutMs(long poolIdleTimeoutMs) {
        this.poolIdleTimeoutMs = poolIdleTimeoutMs;
    }

    public long getConnectionTimeoutMs() {
        return connectionTimeoutMs;
    }

    public void setConnectionTimeoutMs(long connectionTimeoutMs) {
        this.connectionTimeoutMs = connectionTimeoutMs;
    }
}
