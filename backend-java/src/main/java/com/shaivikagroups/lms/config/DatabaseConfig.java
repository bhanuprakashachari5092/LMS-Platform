package com.shaivikagroups.lms.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Enterprise Database Configuration for KaizenQ LMS.
 *
 * Provides:
 *  1. Multi-provider PostgreSQL connection resolution:
 *     - Render Managed PostgreSQL (DATABASE_URL, INTERNAL_DATABASE_URL, EXTERNAL_DATABASE_URL)
 *     - Neon / Supabase / Railway / Vercel (DATABASE_URL, POSTGRES_URL, DATABASE_URL_UNPOOLED)
 *     - Standard Spring Boot JDBC (SPRING_DATASOURCE_URL, SPRING_DATASOURCE_USERNAME, SPRING_DATASOURCE_PASSWORD)
 *     - Discrete environment parameters (DB_HOST, DB_PORT, DB_NAME, DB_USERNAME, DB_PASSWORD)
 *  2. Strict Production Guardrails:
 *     - NEVER connects to localhost:5432 in production mode (SPRING_PROFILES_ACTIVE=prod).
 *     - Fails fast with clear actionable error banner if remote credentials are missing.
 *  3. Seamless Local Development:
 *     - Automatically reads .env / .env.local when running locally.
 *     - Gracefully falls back to local PostgreSQL (localhost:5432) ONLY when in dev mode.
 *  4. Preserves Flyway database migrations and JPA/Hibernate configuration.
 */
@Configuration
public class DatabaseConfig {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConfig.class);

    @Autowired
    private Environment environment;

    @Value("${DATABASE_URL_UNPOOLED:${DATABASE_URL:}}")
    private String databaseUrl;

    @Value("${INTERNAL_DATABASE_URL:${EXTERNAL_DATABASE_URL:}}")
    private String renderDatabaseUrl;

    @Value("${POSTGRES_URL:${POSTGRESQL_URL:}}")
    private String postgresUrl;

    @Value("${spring.datasource.url:}")
    private String springDatasourceUrl;

    @Value("${spring.datasource.username:}")
    private String springDatasourceUsername;

    @Value("${spring.datasource.password:}")
    private String springDatasourcePassword;

    @Value("${spring.profiles.active:dev}")
    private String activeProfile;

    public static class DatabaseDetails {
        public String jdbcUrl;
        public String username;
        public String password;
        public String host;
        public int port = 5432;
        public String databaseName;
        public boolean isRemote;
    }

    @Bean
    @Primary
    @Profile("!test")
    public DataSource configuredDataSource() {
        boolean isProd = isProductionEnvironment();
        DatabaseDetails details = resolveDatabaseDetails(isProd);

        // Production Guard: Strict validation to prevent localhost fallback
        if (isProd) {
            validateProductionConfiguration(details);
        }

        HikariConfig config = new HikariConfig();
        config.setDriverClassName("org.postgresql.Driver");
        config.setJdbcUrl(details.jdbcUrl);
        if (details.username != null && !details.username.isBlank()) {
            config.setUsername(details.username);
        }
        if (details.password != null) {
            config.setPassword(details.password);
        }

        // Connection pool tuning for Render and Cloud PostgreSQL
        config.setMaximumPoolSize(isProd ? 15 : 10);
        config.setMinimumIdle(isProd ? 3 : 2);
        config.setConnectionTimeout(30000);
        config.setIdleTimeout(300000);
        config.setMaxLifetime(1800000);
        config.setPoolName(isProd ? "KaizenQ-HikariCP-Prod" : "KaizenQ-HikariCP-Dev");

        log.info("[DATABASE CONFIG] Initializing PostgreSQL DataSource with pool '{}': {}",
                config.getPoolName(),
                details.jdbcUrl.replaceAll(":[^/@]+@", ":****@"));

        return new HikariDataSource(config);
    }

    /**
     * Determines whether the application is running in production mode.
     */
    private boolean isProductionEnvironment() {
        if (activeProfile != null) {
            for (String p : activeProfile.split(",")) {
                String trimmed = p.trim().toLowerCase();
                if ("prod".equals(trimmed) || "production".equals(trimmed)) {
                    return true;
                }
            }
        }
        if (environment != null) {
            for (String p : environment.getActiveProfiles()) {
                String trimmed = p.trim().toLowerCase();
                if ("prod".equals(trimmed) || "production".equals(trimmed)) {
                    return true;
                }
            }
        }
        String sysProfile = System.getenv("SPRING_PROFILES_ACTIVE");
        if (sysProfile != null && (sysProfile.equalsIgnoreCase("prod") || sysProfile.equalsIgnoreCase("production"))) {
            return true;
        }
        return false;
    }

    /**
     * Validates that production mode has a genuine remote PostgreSQL target.
     * Throws an explicit, formatted exception if localhost or missing credentials are detected.
     */
    private void validateProductionConfiguration(DatabaseDetails details) {
        boolean invalid = (details == null || details.jdbcUrl == null || details.jdbcUrl.isBlank() || !details.isRemote);

        if (invalid) {
            String detectedTarget = details != null && details.jdbcUrl != null ? details.jdbcUrl : "NONE (Empty/Unconfigured)";
            String errorMessage = "\n" +
                    "********************************************************************************\n" +
                    "  [FATAL STARTUP ERROR] KAIZENQ BACKEND DATABASE CONFIGURATION FAILED!\n" +
                    "********************************************************************************\n" +
                    "  Active Profile:       prod\n" +
                    "  Detected Target:      " + detectedTarget + "\n" +
                    "  Failure Reason:       Application attempted to connect to 'localhost:5432'\n" +
                    "                        or no remote PostgreSQL credentials were provided.\n" +
                    "                        Containerized services on Render CANNOT use localhost!\n" +
                    "\n" +
                    "  HOW TO RESOLVE ON RENDER (Dashboard -> Environment):\n" +
                    "  Option 1 (Recommended - Render Managed PostgreSQL):\n" +
                    "    Variable: DATABASE_URL (or INTERNAL_DATABASE_URL)\n" +
                    "    Value:    postgres://user:password@dpg-xxxxxxxxx:5432/kaizenq_db\n" +
                    "\n" +
                    "  Option 2 (External PostgreSQL / Neon / Supabase / AWS):\n" +
                    "    Variable: DATABASE_URL\n" +
                    "    Value:    postgresql://user:password@ep-xxxx.region.neon.tech/neondb?sslmode=require\n" +
                    "\n" +
                    "  Option 3 (Discrete Parameters):\n" +
                    "    Variables: DB_HOST, DB_PORT, DB_NAME, DB_USERNAME, DB_PASSWORD\n" +
                    "\n" +
                    "  Option 4 (Standard Spring Boot JDBC):\n" +
                    "    Variables: SPRING_DATASOURCE_URL, SPRING_DATASOURCE_USERNAME, SPRING_DATASOURCE_PASSWORD\n" +
                    "********************************************************************************\n";

            log.error(errorMessage);
            throw new IllegalStateException("Production startup aborted: Remote PostgreSQL database configuration is missing or resolved to localhost. Refusing to connect to localhost:5432 in production mode.");
        }
    }

    /**
     * Resolves database credentials and JDBC URL from all supported environment variable formats.
     */
    private DatabaseDetails resolveDatabaseDetails(boolean isProd) {
        // Priority 1: Direct full connection URI (Render DATABASE_URL / INTERNAL_DATABASE_URL / POSTGRES_URL)
        String rawUri = findFirstNonBlank(
                System.getenv("DATABASE_URL"),
                System.getenv("INTERNAL_DATABASE_URL"),
                System.getenv("EXTERNAL_DATABASE_URL"),
                databaseUrl,
                renderDatabaseUrl,
                postgresUrl,
                System.getenv("POSTGRES_URL"),
                System.getenv("DATABASE_URL_UNPOOLED")
        );

        if (rawUri != null && (rawUri.startsWith("postgres://") || rawUri.startsWith("postgresql://") || rawUri.startsWith("jdbc:postgresql://"))) {
            DatabaseDetails parsed = parsePostgresUri(rawUri);
            overlayDiscreteOverrides(parsed);
            return parsed;
        }

        // Priority 2: Standard Spring Boot JDBC URL (SPRING_DATASOURCE_URL)
        String jdbcUrlEnv = findFirstNonBlank(
                System.getenv("SPRING_DATASOURCE_URL"),
                springDatasourceUrl
        );

        if (jdbcUrlEnv != null && !jdbcUrlEnv.isBlank() && (!isProd || !isLocalhostUrl(jdbcUrlEnv))) {
            DatabaseDetails details = new DatabaseDetails();
            details.jdbcUrl = jdbcUrlEnv.trim();
            details.username = findFirstNonBlank(
                    System.getenv("SPRING_DATASOURCE_USERNAME"),
                    System.getenv("DB_USERNAME"),
                    System.getenv("DB_USER"),
                    System.getenv("PGUSER"),
                    springDatasourceUsername
            );
            details.password = findFirstNonBlank(
                    System.getenv("SPRING_DATASOURCE_PASSWORD"),
                    System.getenv("DB_PASSWORD"),
                    System.getenv("DB_PASS"),
                    System.getenv("PGPASSWORD"),
                    springDatasourcePassword
            );
            details.host = extractHostFromJdbcUrl(details.jdbcUrl);
            details.isRemote = !isLocalhost(details.host);
            return details;
        }

        // Priority 3: Discrete host/port/dbname parameters (DB_HOST, PGHOST, etc.)
        String discreteHost = findFirstNonBlank(System.getenv("DB_HOST"), System.getenv("PGHOST"));
        if (discreteHost != null && !discreteHost.isBlank()) {
            DatabaseDetails details = new DatabaseDetails();
            details.host = discreteHost.trim();
            String portStr = findFirstNonBlank(System.getenv("DB_PORT"), System.getenv("PGPORT"));
            details.port = (portStr != null && portStr.matches("\\d+")) ? Integer.parseInt(portStr) : 5432;
            details.databaseName = findFirstNonBlank(System.getenv("DB_NAME"), System.getenv("PGDATABASE"), System.getenv("DB_DATABASE"), "kaizenq_lms");
            details.username = findFirstNonBlank(System.getenv("DB_USERNAME"), System.getenv("DB_USER"), System.getenv("PGUSER"), System.getenv("SPRING_DATASOURCE_USERNAME"), "postgres");
            details.password = findFirstNonBlank(System.getenv("DB_PASSWORD"), System.getenv("DB_PASS"), System.getenv("PGPASSWORD"), System.getenv("SPRING_DATASOURCE_PASSWORD"), "");
            String sslMode = findFirstNonBlank(System.getenv("DB_SSLMODE"), "require");
            details.jdbcUrl = String.format("jdbc:postgresql://%s:%d/%s?sslmode=%s", details.host, details.port, details.databaseName, sslMode);
            details.isRemote = !isLocalhost(details.host);
            return details;
        }

        // Priority 4: Development environment auto-discovery (.env / .env.local)
        if (!isProd) {
            Map<String, String> dotEnv = loadDotEnv();
            String envUrl = findFirstNonBlank(dotEnv.get("DATABASE_URL"), dotEnv.get("DATABASE_URL_UNPOOLED"), dotEnv.get("SPRING_DATASOURCE_URL"));
            if (envUrl != null && !envUrl.isBlank()) {
                log.info("[DATABASE CONFIG] Loaded local database configuration from .env file: {}", envUrl.replaceAll(":[^/@]+@", ":****@"));
                DatabaseDetails parsed = parsePostgresUri(envUrl);
                overlayDiscreteOverrides(parsed);
                return parsed;
            }

            // Fallback for local development workstation ONLY
            log.warn("[DATABASE CONFIG] No remote database configured. Falling back to local PostgreSQL at localhost:5432 (DEV ONLY).");
            DatabaseDetails devDefault = new DatabaseDetails();
            devDefault.host = "localhost";
            devDefault.port = 5432;
            devDefault.databaseName = "kaizenq_lms";
            devDefault.username = "postgres";
            devDefault.password = "postgres";
            devDefault.jdbcUrl = "jdbc:postgresql://localhost:5432/kaizenq_lms";
            devDefault.isRemote = false;
            return devDefault;
        }

        // Production with NO remote database provided
        DatabaseDetails unconfigured = new DatabaseDetails();
        unconfigured.isRemote = false;
        unconfigured.jdbcUrl = null;
        return unconfigured;
    }

    /**
     * Parses postgres://, postgresql://, or jdbc:postgresql:// URIs safely,
     * including URIs with complex passwords containing special characters.
     */
    private DatabaseDetails parsePostgresUri(String uriString) {
        DatabaseDetails details = new DatabaseDetails();
        String cleaned = uriString.trim();

        if (cleaned.startsWith("jdbc:postgresql://")) {
            details.jdbcUrl = cleaned;
            details.host = extractHostFromJdbcUrl(cleaned);
            details.isRemote = !isLocalhost(details.host);
            return details;
        }

        // Strip scheme prefix (postgres:// or postgresql://)
        String withoutScheme = cleaned.replaceFirst("^postgres(ql)?://", "");

        String userInfo = null;
        String hostPortAndPath = withoutScheme;

        // Extract userInfo if present
        int atIdx = withoutScheme.indexOf('@');
        if (atIdx >= 0) {
            userInfo = withoutScheme.substring(0, atIdx);
            hostPortAndPath = withoutScheme.substring(atIdx + 1);
        }

        if (userInfo != null) {
            int colonIdx = userInfo.indexOf(':');
            if (colonIdx >= 0) {
                details.username = decodeUriComponent(userInfo.substring(0, colonIdx));
                details.password = decodeUriComponent(userInfo.substring(colonIdx + 1));
            } else {
                details.username = decodeUriComponent(userInfo);
                details.password = "";
            }
        }

        // Split hostPort and path/query
        String hostPort = hostPortAndPath;
        String pathAndQuery = "";
        int slashIdx = hostPortAndPath.indexOf('/');
        if (slashIdx >= 0) {
            hostPort = hostPortAndPath.substring(0, slashIdx);
            pathAndQuery = hostPortAndPath.substring(slashIdx + 1);
        }

        // Split host and port
        int portColonIdx = hostPort.lastIndexOf(':');
        if (portColonIdx >= 0) {
            details.host = hostPort.substring(0, portColonIdx);
            String portPart = hostPort.substring(portColonIdx + 1);
            details.port = portPart.matches("\\d+") ? Integer.parseInt(portPart) : 5432;
        } else {
            details.host = hostPort;
            details.port = 5432;
        }

        // Split databaseName and query parameters
        String dbName = pathAndQuery;
        String query = "";
        int queryQuestionIdx = pathAndQuery.indexOf('?');
        if (queryQuestionIdx >= 0) {
            dbName = pathAndQuery.substring(0, queryQuestionIdx);
            query = pathAndQuery.substring(queryQuestionIdx + 1);
        }

        details.databaseName = (dbName != null && !dbName.isBlank()) ? dbName : "kaizenq_lms";

        // Handle sslmode parameter for Cloud PostgreSQL
        if (!query.contains("sslmode")) {
            // For external Cloud databases (Neon, Supabase, Render external), require SSL
            if (details.host != null && (details.host.contains("render.com") || details.host.contains("neon.tech") || details.host.contains("supabase"))) {
                query = query.isBlank() ? "sslmode=require" : query + "&sslmode=require";
            } else if (details.host != null && details.host.startsWith("dpg-")) {
                // Render internal private networking (dpg-... without domain) uses private network
                query = query.isBlank() ? "sslmode=prefer" : query + "&sslmode=prefer";
            } else if (!isLocalhost(details.host)) {
                query = query.isBlank() ? "sslmode=require" : query + "&sslmode=require";
            }
        }

        String finalQuery = query.isBlank() ? "" : "?" + query;
        details.jdbcUrl = String.format("jdbc:postgresql://%s:%d/%s%s", details.host, details.port, details.databaseName, finalQuery);
        details.isRemote = !isLocalhost(details.host);

        return details;
    }

    private void overlayDiscreteOverrides(DatabaseDetails details) {
        String overrideUser = findFirstNonBlank(
                System.getenv("SPRING_DATASOURCE_USERNAME"),
                System.getenv("DB_USERNAME"),
                System.getenv("DB_USER"),
                System.getenv("PGUSER")
        );
        if (overrideUser != null && !overrideUser.isBlank()) {
            details.username = overrideUser.trim();
        }

        String overridePass = findFirstNonBlank(
                System.getenv("SPRING_DATASOURCE_PASSWORD"),
                System.getenv("DB_PASSWORD"),
                System.getenv("DB_PASS"),
                System.getenv("PGPASSWORD")
        );
        if (overridePass != null) {
            details.password = overridePass.trim();
        }
    }

    private boolean isLocalhost(String host) {
        if (host == null || host.isBlank()) return true;
        String h = host.trim().toLowerCase();
        return h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1") || h.equals("0.0.0.0") || h.endsWith(".localhost");
    }

    private boolean isLocalhostUrl(String url) {
        if (url == null) return true;
        String u = url.toLowerCase();
        return u.contains("localhost") || u.contains("127.0.0.1") || u.contains("::1");
    }

    private String extractHostFromJdbcUrl(String jdbcUrl) {
        try {
            String stripped = jdbcUrl.replaceFirst("^jdbc:postgresql://", "");
            int slashIdx = stripped.indexOf('/');
            String hostPort = slashIdx >= 0 ? stripped.substring(0, slashIdx) : stripped;
            int atIdx = hostPort.lastIndexOf('@');
            if (atIdx >= 0) {
                hostPort = hostPort.substring(atIdx + 1);
            }
            int colonIdx = hostPort.lastIndexOf(':');
            return colonIdx >= 0 ? hostPort.substring(0, colonIdx) : hostPort;
        } catch (Exception e) {
            return "unknown";
        }
    }

    private String decodeUriComponent(String component) {
        if (component == null) return "";
        try {
            return URLDecoder.decode(component, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return component;
        }
    }

    private String findFirstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.trim().isEmpty()) {
                return c.trim();
            }
        }
        return null;
    }

    private Map<String, String> loadDotEnv() {
        Map<String, String> envMap = new HashMap<>();
        String[] candidatePaths = {
                ".env.local",
                "../.env.local",
                "../../.env.local",
                ".env",
                "../.env"
        };

        for (String path : candidatePaths) {
            File f = new File(path);
            if (f.exists() && f.isFile()) {
                try (BufferedReader reader = new BufferedReader(new FileReader(f))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        line = line.trim();
                        if (line.isEmpty() || line.startsWith("#")) continue;
                        int eqIdx = line.indexOf('=');
                        if (eqIdx > 0) {
                            String key = line.substring(0, eqIdx).trim();
                            String val = line.substring(eqIdx + 1).trim();
                            if ((val.startsWith("\"") && val.endsWith("\"")) ||
                                    (val.startsWith("'") && val.endsWith("'"))) {
                                val = val.substring(1, val.length() - 1);
                            }
                            envMap.putIfAbsent(key, val);
                        }
                    }
                } catch (Exception e) {
                    log.debug("Error reading dotenv file {}: {}", path, e.getMessage());
                }
            }
        }
        return envMap;
    }
}
