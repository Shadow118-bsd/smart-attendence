package com.smartattendance.m3;

import org.testcontainers.containers.PostgreSQLContainer;

/** Use an explicitly selected disposable database. Never fall back to the application datasource. */
public final class M3TestDatabase {
    private M3TestDatabase() {}

    private static boolean containerMode() {
        return Boolean.getBoolean("m3.testcontainers");
    }

    public static boolean enabled() {
        return containerMode() || System.getenv().getOrDefault("M3_TEST_POSTGRES_URL","").startsWith("jdbc:postgresql:");
    }

    // One container per Surefire JVM, cleaned up by Testcontainers after the Spring contexts close.
    private static final class Container {
        static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:16");
        static { DB.start(); }
    }

    public static String url() {
        return containerMode() ? Container.DB.getJdbcUrl() : System.getenv("M3_TEST_POSTGRES_URL");
    }

    public static String user() {
        return containerMode() ? Container.DB.getUsername() : System.getenv().getOrDefault("M3_TEST_POSTGRES_USER","postgres");
    }

    public static String password() {
        return containerMode() ? Container.DB.getPassword() : System.getenv().getOrDefault("M3_TEST_POSTGRES_PASSWORD","");
    }
}
