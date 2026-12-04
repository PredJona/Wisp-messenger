package com.wisp.repositorio;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** SQLite: una conexión por operación; ruta configurable para pruebas aisladas. */
public final class ConexionBD {
    private final String url;

    public ConexionBD(Path ruta) throws IOException {
        Path absoluta = ruta.toAbsolutePath().normalize();
        Path padre = absoluta.getParent();
        if (padre == null) {
            throw new IOException("La ruta SQLite debe identificar un archivo, no una raíz.");
        }
        Files.createDirectories(padre);
        url = "jdbc:sqlite:" + absoluta;
    }

    public Connection obtenerConexion() throws SQLException {
        Connection conexion = DriverManager.getConnection(url);
        try (Statement sentencia = conexion.createStatement()) {
            sentencia.execute("PRAGMA foreign_keys = ON");
            sentencia.execute("PRAGMA busy_timeout = 5000");
        } catch (SQLException e) {
            conexion.close();
            throw e;
        }
        return conexion;
    }
}
