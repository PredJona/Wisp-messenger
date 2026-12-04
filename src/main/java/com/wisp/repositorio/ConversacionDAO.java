package com.wisp.repositorio;

import com.wisp.repositorio.dto.ConversacionDTO;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Conserva la pareja canónica de participantes y la unicidad en SQLite. */
public final class ConversacionDAO {
    private final ConexionBD bd;

    public ConversacionDAO(ConexionBD bd) {
        this.bd = bd;
    }

    public ConversacionDTO obtenerOCrear(int a, int b) throws SQLException {
        validar(a, b);
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement(
                        "INSERT INTO conversaciones(usuario1_id, usuario2_id) VALUES (?, ?) "
                        + "ON CONFLICT(usuario1_id, usuario2_id) DO NOTHING")) {
            p.setInt(1, Math.min(a, b));
            p.setInt(2, Math.max(a, b));
            p.executeUpdate();
        }
        return buscarEntre(a, b).orElseThrow(() -> new SQLException("Conversación no recuperada."));
    }

    public Optional<ConversacionDTO> buscarEntre(int a, int b) throws SQLException {
        validar(a, b);
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement(
                        "SELECT * FROM conversaciones WHERE usuario1_id = ? AND usuario2_id = ?")) {
            p.setInt(1, Math.min(a, b));
            p.setInt(2, Math.max(a, b));
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Optional.of(mapear(r)) : Optional.empty();
            }
        }
    }

    public List<ConversacionDTO> listarDeUsuario(int id) throws SQLException {
        List<ConversacionDTO> conversaciones = new ArrayList<>();
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement(
                        "SELECT * FROM conversaciones WHERE usuario1_id = ? OR usuario2_id = ? ORDER BY id_conversacion")) {
            p.setInt(1, id);
            p.setInt(2, id);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    conversaciones.add(mapear(r));
                }
            }
        }
        return conversaciones;
    }

    private static void validar(int a, int b) {
        if (a <= 0 || b <= 0 || a == b) {
            throw new IllegalArgumentException("Participantes inválidos.");
        }
    }

    private static ConversacionDTO mapear(ResultSet r) throws SQLException {
        return new ConversacionDTO(r.getInt("id_conversacion"), r.getInt("usuario1_id"),
                r.getInt("usuario2_id"), r.getString("fecha_creacion"));
    }
}
