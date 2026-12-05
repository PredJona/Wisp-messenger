package com.wisp.repositorio;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Gestiona la apertura de conexiones SQLite configuradas para Wisp Messenger.
 */
public final class ConexionBD {

    private static final String PROPIEDAD_RUTA_BD = "wisp.db.path";
    private static final String ENV_RUTA_BD = "WISP_DB_PATH";
    private static final String ENV_BD_TEMPORAL = "WISP_DB_TEMP";
    private static final String RUTA_POR_DEFECTO = "data/wisp.db";
    private static final String VALOR_TEMPORAL = "temp";
    private static final Object CERROJO_TEMPORAL = new Object();

    private static volatile Path rutaTemporal;

    private ConexionBD() {
    }

    /**
     * Abre una nueva conexión a SQLite con claves foráneas y tiempo de espera activos.
     *
     * @return conexión SQLite lista para usar
     * @throws SQLException si ocurre un error al preparar o abrir la base de datos
     */
    public static Connection obtenerConexion() throws SQLException {
        Path ruta = resolverRuta();

        try {
            Path directorio = ruta.getParent();
            if (directorio != null) {
                Files.createDirectories(directorio);
            }
        } catch (IOException e) {
            throw new SQLException("No se pudo preparar el directorio de la base de datos.", e);
        }

        Connection conexion = DriverManager.getConnection("jdbc:sqlite:" + ruta);
        boolean configurada = false;
        try (Statement sentencia = conexion.createStatement()) {
            sentencia.execute("PRAGMA foreign_keys = ON");
            sentencia.execute("PRAGMA busy_timeout = 5000");
            configurada = true;
            return conexion;
        } finally {
            if (!configurada) {
                conexion.close();
            }
        }
    }

    /**
     * Reinicia la ruta temporal cacheada y elimina de forma silenciosa los archivos asociados.
     */
    public static void limpiarCacheTemporal() {
        synchronized (CERROJO_TEMPORAL) {
            Path anterior = rutaTemporal;
            rutaTemporal = null;
            if (anterior != null) {
                eliminarSilenciosamente(anterior);
                eliminarSilenciosamente(Path.of(anterior + "-wal"));
                eliminarSilenciosamente(Path.of(anterior + "-shm"));
            }
        }
    }

    static Path resolverRuta() throws SQLException {
        String propiedad = System.getProperty(PROPIEDAD_RUTA_BD);
        if (propiedad != null && !propiedad.isBlank()) {
            String valor = propiedad.trim();
            if (VALOR_TEMPORAL.equalsIgnoreCase(valor)) {
                return obtenerOCrearRutaTemporal();
            }
            return Path.of(valor).toAbsolutePath().normalize();
        }

        if ("true".equalsIgnoreCase(System.getenv(ENV_BD_TEMPORAL))) {
            return obtenerOCrearRutaTemporal();
        }

        String entorno = System.getenv(ENV_RUTA_BD);
        if (entorno != null && !entorno.isBlank()) {
            String valor = entorno.trim();
            if (VALOR_TEMPORAL.equalsIgnoreCase(valor)) {
                return obtenerOCrearRutaTemporal();
            }
            return Path.of(valor).toAbsolutePath().normalize();
        }

        return Path.of(RUTA_POR_DEFECTO).toAbsolutePath().normalize();
    }

    private static Path obtenerOCrearRutaTemporal() throws SQLException {
        Path actual = rutaTemporal;
        if (actual != null) {
            return actual;
        }
        synchronized (CERROJO_TEMPORAL) {
            if (rutaTemporal == null) {
                try {
                    Path temporal = Files.createTempFile("wisp-", ".db")
                            .toAbsolutePath()
                            .normalize();
                    temporal.toFile().deleteOnExit();
                    rutaTemporal = temporal;
                } catch (IOException e) {
                    throw new SQLException("No se pudo crear el archivo temporal de SQLite.", e);
                }
            }
            return rutaTemporal;
        }
    }

    private static void eliminarSilenciosamente(Path archivo) {
        try {
            Files.deleteIfExists(archivo);
        } catch (IOException ignored) {
            // En Windows SQLite puede liberar el descriptor al recolectar conexiones.
        }
    }
}
