package com.wisp.repositorio;

import com.wisp.repositorio.dto.MensajeDTO;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Operaciones de acceso a datos para mensajes privados en SQLite.
 */
public class MensajeDAO {

    /** Serializa la escritura SQLite y confirma mensaje y solicitud en la misma transacción. */
    public com.wisp.repositorio.dto.ResultadoEnvio guardarIdempotente(
            int remitente, int destinatario, String contenido, String solicitud) throws SQLException {
        String texto = validarContenido(contenido);
        try (Connection c = ConexionBD.obtenerConexion(); Statement tx = c.createStatement()) {
            tx.execute("BEGIN IMMEDIATE");
            try {
                String previoSql = "SELECT m.* FROM mensajes m JOIN solicitudes_envio s "
                        + "ON s.id_mensaje = m.id_mensaje WHERE s.remitente_id = ? AND s.solicitud_id = ?";
                try (var s = c.prepareStatement(previoSql)) {
                    s.setInt(1, remitente);
                    s.setString(2, solicitud);
                    try (var r = s.executeQuery()) {
                        if (r.next()) {
                            MensajeDTO previo = mapear(r);
                            if (previo.destinatarioId() != destinatario || !previo.contenido().equals(texto)) {
                                throw new IllegalArgumentException("Solicitud reutilizada con otro contenido.");
                            }
                            tx.execute("COMMIT");
                            return new com.wisp.repositorio.dto.ResultadoEnvio(previo, false);
                        }
                    }
                }
                try (var s = c.prepareStatement("INSERT INTO conversaciones(usuario1_id, usuario2_id) "
                        + "VALUES (?, ?) ON CONFLICT(usuario1_id, usuario2_id) DO NOTHING")) {
                    s.setInt(1, Math.min(remitente, destinatario));
                    s.setInt(2, Math.max(remitente, destinatario));
                    s.executeUpdate();
                }
                try (var s = c.prepareStatement("INSERT INTO mensajes "
                        + "(id_conversacion, remitente_id, destinatario_id, contenido) "
                        + "SELECT id_conversacion, ?, ?, ? FROM conversaciones WHERE usuario1_id = ? AND usuario2_id = ?")) {
                    s.setInt(1, remitente);
                    s.setInt(2, destinatario);
                    s.setString(3, texto);
                    s.setInt(4, Math.min(remitente, destinatario));
                    s.setInt(5, Math.max(remitente, destinatario));
                    s.executeUpdate();
                }
                MensajeDTO mensaje;
                try (var s = c.createStatement();
                        var r = s.executeQuery("SELECT * FROM mensajes WHERE id_mensaje = last_insert_rowid()")) {
                    if (!r.next()) {
                        throw new SQLException("No se recuperó el mensaje insertado.");
                    }
                    mensaje = mapear(r);
                }
                try (var s = c.prepareStatement("INSERT INTO solicitudes_envio VALUES (?, ?, ?)")) {
                    s.setInt(1, remitente);
                    s.setString(2, solicitud);
                    s.setInt(3, mensaje.idMensaje());
                    s.executeUpdate();
                }
                tx.execute("COMMIT");
                return new com.wisp.repositorio.dto.ResultadoEnvio(mensaje, true);
            } catch (SQLException | RuntimeException e) {
                tx.execute("ROLLBACK");
                throw e;
            }
        }
    }

    private static final int LONGITUD_MAXIMA_MENSAJE = 1000;
    private static final Set<String> ESTADOS_VALIDOS = Set.of(
            "PENDIENTE", "ENVIADO", "ENTREGADO", "LEIDO", "NO_ENTREGADO");

    /**
     * Guarda un mensaje validando contenido (1..1000), estado inicial y pertenencia a la conversación.
     *
     * @param idConversacion identificador de la conversación
     * @param remitenteId identificador del emisor
     * @param destinatarioId identificador del receptor
     * @param contenido cuerpo del mensaje
     * @param estadoInicial estado de envío inicial (p. ej. ENVIADO)
     * @return mensaje persistido con su id y fecha generados
     * @throws SQLException si falla la inserción en SQLite
     */
    public MensajeDTO guardar(
            int idConversacion,
            int remitenteId,
            int destinatarioId,
            String contenido,
            String estadoInicial) throws SQLException {
        String texto = validarContenido(contenido);
        String estado = validarEstado(estadoInicial);

        String sql = "INSERT INTO mensajes("
                + "id_conversacion, remitente_id, destinatario_id, contenido, estado_envio"
                + ") VALUES (?, ?, ?, ?, ?)";
        try (Connection conexion = ConexionBD.obtenerConexion()) {
            validarParticipacion(conexion, idConversacion, remitenteId, destinatarioId);
            try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
                sentencia.setInt(1, idConversacion);
                sentencia.setInt(2, remitenteId);
                sentencia.setInt(3, destinatarioId);
                sentencia.setString(4, texto);
                sentencia.setString(5, estado);
                sentencia.executeUpdate();
            }

            String consultaSql = "SELECT id_mensaje, id_conversacion, remitente_id, destinatario_id, "
                    + "contenido, fecha_hora, estado_envio "
                    + "FROM mensajes WHERE id_mensaje = last_insert_rowid()";
            try (PreparedStatement consulta = conexion.prepareStatement(consultaSql);
                 ResultSet resultado = consulta.executeQuery()) {
                if (resultado.next()) {
                    return mapear(resultado);
                }
            }
        }
        throw new SQLException("No se pudo recuperar el mensaje guardado.");
    }

    /**
     * Busca un mensaje por su identificador único.
     *
     * @param idMensaje identificador del mensaje
     * @return mensaje encontrado o vacío
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public Optional<MensajeDTO> buscarPorId(int idMensaje) throws SQLException {
        if (idMensaje <= 0) {
            return Optional.empty();
        }
        String sql = "SELECT id_mensaje, id_conversacion, remitente_id, destinatario_id, "
                + "contenido, fecha_hora, estado_envio "
                + "FROM mensajes WHERE id_mensaje = ?";
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idMensaje);
            try (ResultSet resultado = sentencia.executeQuery()) {
                return resultado.next() ? Optional.of(mapear(resultado)) : Optional.empty();
            }
        }
    }

    /**
     * Lista cronológicamente los mensajes asociados a una conversación.
     *
     * @param idConversacion identificador de la conversación
     * @return lista ordenada de mensajes
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public List<MensajeDTO> listarPorConversacion(int idConversacion) throws SQLException {
        String sql = "SELECT id_mensaje, id_conversacion, remitente_id, destinatario_id, "
                + "contenido, fecha_hora, estado_envio "
                + "FROM mensajes WHERE id_conversacion = ? ORDER BY fecha_hora ASC, id_mensaje ASC";
        List<MensajeDTO> mensajes = new ArrayList<>();
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idConversacion);
            try (ResultSet resultado = sentencia.executeQuery()) {
                while (resultado.next()) {
                    mensajes.add(mapear(resultado));
                }
            }
        }
        return mensajes;
    }

    /**
     * Actualiza el estado de envío de un mensaje existente.
     *
     * @param idMensaje identificador del mensaje
     * @param nuevoEstado nuevo estado permitido
     * @return true si el mensaje existía y fue actualizado
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public boolean actualizarEstado(int idMensaje, String nuevoEstado) throws SQLException {
        String estado = validarEstado(nuevoEstado);
        if (idMensaje <= 0) {
            return false;
        }
        String sql = "UPDATE mensajes SET estado_envio = ? WHERE id_mensaje = ?";
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, estado);
            sentencia.setInt(2, idMensaje);
            return sentencia.executeUpdate() == 1;
        }
    }

    private void validarParticipacion(
            Connection conexion,
            int idConversacion,
            int remitenteId,
            int destinatarioId) throws SQLException {
        if (idConversacion <= 0 || remitenteId <= 0 || destinatarioId <= 0) {
            throw new IllegalArgumentException("Los identificadores deben ser positivos.");
        }
        if (remitenteId == destinatarioId) {
            throw new IllegalArgumentException("El remitente y destinatario deben ser distintos.");
        }

        String sql = "SELECT 1 FROM conversaciones WHERE id_conversacion = ? "
                + "AND ((usuario1_id = ? AND usuario2_id = ?) OR (usuario1_id = ? AND usuario2_id = ?))";
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idConversacion);
            sentencia.setInt(2, remitenteId);
            sentencia.setInt(3, destinatarioId);
            sentencia.setInt(4, destinatarioId);
            sentencia.setInt(5, remitenteId);
            try (ResultSet resultado = sentencia.executeQuery()) {
                if (!resultado.next()) {
                    throw new IllegalArgumentException(
                            "El remitente y destinatario no pertenecen a esa conversación.");
                }
            }
        }
    }

    private String validarContenido(String contenido) {
        if (contenido == null || contenido.isBlank()) {
            throw new IllegalArgumentException("El mensaje no puede estar vacío.");
        }
        String texto = contenido.trim();
        if (texto.length() > LONGITUD_MAXIMA_MENSAJE) {
            throw new IllegalArgumentException("El mensaje supera el límite de 1000 caracteres.");
        }
        return texto;
    }

    private String validarEstado(String estadoEnvio) {
        String estado = estadoEnvio == null ? "" : estadoEnvio.trim().toUpperCase(Locale.ROOT);
        if (!ESTADOS_VALIDOS.contains(estado)) {
            throw new IllegalArgumentException("Estado de mensaje no válido: " + estadoEnvio);
        }
        return estado;
    }

    private MensajeDTO mapear(ResultSet resultado) throws SQLException {
        return new MensajeDTO(
                resultado.getInt("id_mensaje"),
                resultado.getInt("id_conversacion"),
                resultado.getInt("remitente_id"),
                resultado.getInt("destinatario_id"),
                resultado.getString("contenido"),
                resultado.getString("fecha_hora"),
                resultado.getString("estado_envio"));
    }
}
