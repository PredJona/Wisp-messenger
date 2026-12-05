package com.wisp.repositorio;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Inicializa el esquema SQLite de Wisp y siembra opcionalmente los usuarios de demostración.
 */
public final class DatabaseInitializer {

    private static final List<String> USUARIOS_PRUEBA = List.of("Adriana", "Angela");

    private DatabaseInitializer() {
    }

    /**
     * Ejecuta de manera idempotente {@code /schema.sql} y habilita modo WAL.
     *
     * @throws SQLException si falla la lectura o ejecución del esquema
     */
    public static void inicializar() throws SQLException {
        String esquema = leerEsquema();

        try (Connection conexion = ConexionBD.obtenerConexion();
             Statement sentencia = conexion.createStatement()) {
            for (String instruccion : esquema.split(";")) {
                String sql = instruccion.trim();
                if (!sql.isEmpty()) {
                    sentencia.execute(sql);
                }
            }
            migrarColumnasUsuarios(sentencia);
            sentencia.execute("PRAGMA journal_mode = WAL");
        }
    }

    private static void migrarColumnasUsuarios(Statement sentencia) throws SQLException {
        boolean tienePasswordHash = false;
        try (ResultSet columnas = sentencia.executeQuery("PRAGMA table_info(usuarios)")) {
            while (columnas.next()) {
                if ("password_hash".equalsIgnoreCase(columnas.getString("name"))) {
                    tienePasswordHash = true;
                    break;
                }
            }
        }
        if (!tienePasswordHash) {
            sentencia.execute(
                    "ALTER TABLE usuarios ADD COLUMN password_hash TEXT NOT NULL DEFAULT ''");
        }
    }

    /**
     * Inserta de forma idempotente los usuarios iniciales {@code Adriana} y {@code Angela}
     * cuando {@code sembrar} es verdadero.
     *
     * @param sembrar indica si debe ejecutarse el sembrado
     * @param claveOpcional clave inicial opcional para proteger las cuentas sembradas
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public static void asegurarUsuariosPrueba(boolean sembrar, char[] claveOpcional)
            throws SQLException {
        if (!sembrar) {
            return;
        }
        UsuarioDAO usuarioDAO = new UsuarioDAO();
        boolean usarClave = claveOpcional != null && claveOpcional.length > 0;
        for (String nombre : USUARIOS_PRUEBA) {
            if (usuarioDAO.buscarPorNombre(nombre).isEmpty()) {
                if (usarClave) {
                    usuarioDAO.crearConClave(nombre, claveOpcional);
                } else {
                    usuarioDAO.crear(nombre);
                }
            }
        }
    }

    private static String leerEsquema() throws SQLException {
        try (InputStream recurso = DatabaseInitializer.class.getResourceAsStream("/schema.sql")) {
            if (recurso == null) {
                throw new SQLException("No se encontró el recurso /schema.sql en el classpath.");
            }
            String contenido = new String(recurso.readAllBytes(), StandardCharsets.UTF_8);
            return contenido.replaceAll("(?m)^\\s*--.*$", "");
        } catch (IOException e) {
            throw new SQLException("No se pudo leer el archivo de esquema SQL.", e);
        }
    }
}
