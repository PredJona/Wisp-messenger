package com.wisp.repositorio;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Inicializa idempotentemente el esquema incluido en el ZIP. */
public final class DatabaseInitializer {
    private DatabaseInitializer() { }

    public static void inicializar(ConexionBD bd) throws SQLException, IOException {
        String esquema;
        try (InputStream entrada = DatabaseInitializer.class.getResourceAsStream("/schema.sql")) {
            if (entrada == null) {
                throw new IOException("Falta schema.sql");
            }
            esquema = new String(entrada.readAllBytes(), StandardCharsets.UTF_8)
                    .replaceAll("(?m)^\\s*--.*$", "");
        }
        try (Connection conexion = bd.obtenerConexion();
                Statement sentencia = conexion.createStatement()) {
            sentencia.execute("PRAGMA journal_mode = WAL");
            conexion.setAutoCommit(false);
            for (String instruccion : esquema.split(";")) {
                if (!instruccion.isBlank()) {
                    sentencia.execute(instruccion.trim());
                }
            }
            conexion.commit();
        }
    }
}
