package com.wisp.repositorio;

import com.wisp.modelo.Usuario;
import com.wisp.repositorio.dto.UsuarioDTO;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Operaciones de usuarios adaptadas del DAO original. */
public final class UsuarioDAO {
    private final ConexionBD bd;

    public UsuarioDAO(ConexionBD bd) {
        this.bd = bd;
    }

    public UsuarioDTO registrar(String nombre) throws SQLException {
        String limpio = new Usuario(1, nombre).obtenerNombreUsuario();
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement(
                        "INSERT INTO usuarios(nombre_usuario) VALUES (?) RETURNING *")) {
            p.setString(1, limpio);
            try (ResultSet r = p.executeQuery()) {
                if (r.next()) {
                    return mapear(r);
                }
            }
        }
        throw new SQLException("No se pudo registrar el usuario.");
    }

    public Optional<UsuarioDTO> buscarPorId(int id) throws SQLException {
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement("SELECT * FROM usuarios WHERE id_usuario = ?")) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Optional.of(mapear(r)) : Optional.empty();
            }
        }
    }

    public Optional<UsuarioDTO> buscarPorNombre(String nombre) throws SQLException {
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement("SELECT * FROM usuarios WHERE nombre_usuario = ? COLLATE NOCASE")) {
            p.setString(1, nombre);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Optional.of(mapear(r)) : Optional.empty();
            }
        }
    }

    public List<UsuarioDTO> listarTodos() throws SQLException {
        List<UsuarioDTO> usuarios = new ArrayList<>();
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement("SELECT * FROM usuarios ORDER BY id_usuario");
                ResultSet r = p.executeQuery()) {
            while (r.next()) {
                usuarios.add(mapear(r));
            }
        }
        return usuarios;
    }

    public boolean actualizarUltimoAcceso(int id) throws SQLException {
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement(
                        "UPDATE usuarios SET ultimo_acceso = strftime('%Y-%m-%dT%H:%M:%fZ','now') WHERE id_usuario = ?")) {
            p.setInt(1, id);
            return p.executeUpdate() == 1;
        }
    }

    private static UsuarioDTO mapear(ResultSet r) throws SQLException {
        return new UsuarioDTO(r.getInt("id_usuario"), r.getString("nombre_usuario"),
                r.getString("fecha_registro"), r.getString("ultimo_acceso"));
    }
}
