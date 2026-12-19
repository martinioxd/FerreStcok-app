package com.example.myapplication.data.remote.mariadb;

/**
 * Configuración de conexión simplificada para modo Offline-First.
 * <p>
 * Ya no hay conexión a MariaDB remoto. Los valores por defecto son seguros
 * para compilación pero nunca se usan en ejecución.
 * </p>
 */
public final class MariaDbConfig {

    // Valores por defecto seguros - nunca se usan en ejecución
    public static final String HOST = "";
    public static final int PORT = 3306;
    public static final String DATABASE = "";
    public static final String USERNAME = "";
    public static final String PASSWORD = "";

    // Timeouts (útiles solo para compilación)
    public static final int CONNECT_TIMEOUT_MS = 5000;
    public static final int SOCKET_TIMEOUT_MS = 10000;

    // URL JDBC - vacía en modo offline-first
    public static String buildJdbcUrl() {
        return "";
    }

    // Constructor privado — clase de utilidad, no instanciable
    private MariaDbConfig() {}
}