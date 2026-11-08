package com.shaivikagroups.lms.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

public class DatabaseConfigTests {

    private final DatabaseConfig config = new DatabaseConfig();

    @Test
    @DisplayName("Parses Render Managed PostgreSQL External URL with credentials and SSL")
    void testParseRenderExternalUrl() {
        String renderUrl = "postgres://kaizenq_user:SecretP%40ssword123@dpg-c1234567890-a.oregon-postgres.render.com:5432/kaizenq_db";
        DatabaseConfig.DatabaseDetails details = (DatabaseConfig.DatabaseDetails) ReflectionTestUtils.invokeMethod(
                config, "parsePostgresUri", renderUrl
        );

        assertNotNull(details);
        assertEquals("kaizenq_user", details.username);
        assertEquals("SecretP@ssword123", details.password);
        assertEquals("dpg-c1234567890-a.oregon-postgres.render.com", details.host);
        assertEquals(5432, details.port);
        assertEquals("kaizenq_db", details.databaseName);
        assertTrue(details.isRemote);
        assertTrue(details.jdbcUrl.startsWith("jdbc:postgresql://dpg-c1234567890-a.oregon-postgres.render.com:5432/kaizenq_db"));
        assertTrue(details.jdbcUrl.contains("sslmode=require"));
    }

    @Test
    @DisplayName("Parses Render Internal URL with private host and default port")
    void testParseRenderInternalUrl() {
        String internalUrl = "postgres://kaizenq_db_user:KzqPass99@dpg-c1234567890-a/kaizenq_db";
        DatabaseConfig.DatabaseDetails details = (DatabaseConfig.DatabaseDetails) ReflectionTestUtils.invokeMethod(
                config, "parsePostgresUri", internalUrl
        );

        assertNotNull(details);
        assertEquals("kaizenq_db_user", details.username);
        assertEquals("KzqPass99", details.password);
        assertEquals("dpg-c1234567890-a", details.host);
        assertEquals(5432, details.port);
        assertEquals("kaizenq_db", details.databaseName);
        assertTrue(details.isRemote);
        assertTrue(details.jdbcUrl.startsWith("jdbc:postgresql://dpg-c1234567890-a:5432/kaizenq_db"));
        assertTrue(details.jdbcUrl.contains("sslmode="));
    }

    @Test
    @DisplayName("Parses Neon / Supabase cloud PostgreSQL URL")
    void testParseNeonUrl() {
        String neonUrl = "postgresql://user_neon:PassNeon123@ep-cool-butterfly-123456.us-east-2.aws.neon.tech/neondb?sslmode=require";
        DatabaseConfig.DatabaseDetails details = (DatabaseConfig.DatabaseDetails) ReflectionTestUtils.invokeMethod(
                config, "parsePostgresUri", neonUrl
        );

        assertNotNull(details);
        assertEquals("user_neon", details.username);
        assertEquals("PassNeon123", details.password);
        assertEquals("ep-cool-butterfly-123456.us-east-2.aws.neon.tech", details.host);
        assertEquals(5432, details.port);
        assertEquals("neondb", details.databaseName);
        assertTrue(details.isRemote);
        assertEquals("jdbc:postgresql://ep-cool-butterfly-123456.us-east-2.aws.neon.tech:5432/neondb?sslmode=require", details.jdbcUrl);
    }

    @Test
    @DisplayName("Parses standard JDBC URL without modification")
    void testParseStandardJdbcUrl() {
        String standardJdbc = "jdbc:postgresql://custom-db.kaizenq.in:5432/kaizenq_prod?sslmode=verify-full";
        DatabaseConfig.DatabaseDetails details = (DatabaseConfig.DatabaseDetails) ReflectionTestUtils.invokeMethod(
                config, "parsePostgresUri", standardJdbc
        );

        assertNotNull(details);
        assertEquals(standardJdbc, details.jdbcUrl);
        assertEquals("custom-db.kaizenq.in", details.host);
        assertTrue(details.isRemote);
    }

    @Test
    @DisplayName("Production validation strictly rejects localhost and 127.0.0.1")
    void testProductionRejectsLocalhost() {
        DatabaseConfig.DatabaseDetails localhostDetails = new DatabaseConfig.DatabaseDetails();
        localhostDetails.host = "localhost";
        localhostDetails.jdbcUrl = "jdbc:postgresql://localhost:5432/kaizenq_lms";
        localhostDetails.isRemote = false;

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            ReflectionTestUtils.invokeMethod(config, "validateProductionConfiguration", localhostDetails);
        });

        assertTrue(ex.getMessage().contains("Production startup aborted"));
        assertTrue(ex.getMessage().contains("Refusing to connect to localhost:5432"));
    }

    @Test
    @DisplayName("Production validation strictly rejects empty or unconfigured database")
    void testProductionRejectsEmptyDatabase() {
        DatabaseConfig.DatabaseDetails emptyDetails = new DatabaseConfig.DatabaseDetails();
        emptyDetails.jdbcUrl = null;
        emptyDetails.isRemote = false;

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            ReflectionTestUtils.invokeMethod(config, "validateProductionConfiguration", emptyDetails);
        });

        assertTrue(ex.getMessage().contains("Production startup aborted"));
    }

    @Test
    @DisplayName("Localhost detection correctly classifies local vs remote hosts")
    void testIsLocalhost() {
        assertTrue((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", "localhost"));
        assertTrue((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", "127.0.0.1"));
        assertTrue((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", "::1"));
        assertTrue((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", "0.0.0.0"));
        assertTrue((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", ""));
        assertTrue((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", (Object) null));

        assertFalse((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", "dpg-c1234567890-a"));
        assertFalse((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", "dpg-c1234567890-a.oregon-postgres.render.com"));
        assertFalse((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", "ep-cool-butterfly.us-east-2.aws.neon.tech"));
        assertFalse((Boolean) ReflectionTestUtils.invokeMethod(config, "isLocalhost", "db.kaizenq.in"));
    }
}

