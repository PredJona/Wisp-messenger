package com.wisp.repositorio;

import com.wisp.modelo.Mensaje;
import com.wisp.repositorio.dto.MensajeDTO;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Persiste texto validado por el modelo y confirma solo después de guardarlo. */
public final class MensajeDAO {
    private final ConexionBD bd;

    public MensajeDAO(ConexionBD bd) {
        this.bd = bd;
    }

    public MensajeDTO guardar(int conversacion, Mensaje mensaje) throws SQLException {
        if (!mensaje.validarContenido()) {
            throw new IllegalArgumentException("Contenido inválido.");
        }
        int a = mensaje.obtenerRemitente().obtenerIdUsuario();
        int b = mensaje.obtenerDestinatario().obtenerIdUsuario();
        String sql = "INSERT INTO mensajes(id_conversacion, remitente_id, destinatario_id, contenido) "
                + "SELECT id_conversacion, ?, ?, ? FROM conversaciones WHERE id_conversacion = ? "
                + "AND usuario1_id = ? AND usuario2_id = ? RETURNING *";
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, a);
            p.setInt(2, b);
            p.setString(3, mensaje.obtenerContenido());
            p.setInt(4, conversacion);
            p.setInt(5, Math.min(a, b));
            p.setInt(6, Math.max(a, b));
            try (ResultSet r = p.executeQuery()) {
                if (r.next()) {
                    return mapear(r);
                }
            }
        }
        throw new IllegalArgumentException("Los participantes no pertenecen a la conversación.");
    }

    public List<MensajeDTO> listarPorConversacion(int conversacion) throws SQLException {
        List<MensajeDTO> mensajes = new ArrayList<>();
        try (Connection c = bd.obtenerConexion();
                PreparedStatement p = c.prepareStatement(
                        "SELECT * FROM mensajes WHERE id_conversacion = ? ORDER BY id_mensaje")) {
            p.setInt(1, conversacion);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    mensajes.add(mapear(r));
                }
            }
        }
        return mensajes;
    }

    private static MensajeDTO mapear(ResultSet r) throws SQLException {
        return new MensajeDTO(r.getInt("id_mensaje"), r.getInt("id_conversacion"),
                r.getInt("remitente_id"), r.getInt("destinatario_id"),
                r.getString("contenido"), r.getString("fecha_hora"), r.getString("estado_envio"));
    }
}
