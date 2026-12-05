package com.wisp.repositorio;

import com.wisp.repositorio.dto.ConversacionDTO;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Operaciones de acceso a datos para conversaciones privadas 1 a 1.
 */
public class ConversacionDAO {

    /**
     * Obtiene la conversación existente entre dos usuarios o la crea de forma segura.
     *
     * @param primerUsuarioId identificador de uno de los participantes
     * @param segundoUsuarioId identificador del otro participante
     * @return conversación persistida
     * @throws SQLException si falla el acceso a SQLite
     */
    public ConversacionDTO obtenerOCrear(int primerUsuarioId, int segundoUsuarioId)
            throws SQLException {
        validarParticipantes(primerUsuarioId, segundoUsuarioId);
        int usuario1 = Math.min(primerUsuarioId, segundoUsuarioId);
        int usuario2 = Math.max(primerUsuarioId, segundoUsuarioId);

        try (Connection conexion = ConexionBD.obtenerConexion()) {
            Optional<ConversacionDTO> existente = buscarEnConexion(conexion, usuario1, usuario2);
            if (existente.isPresent()) {
                return existente.get();
            }

            String insertar = "INSERT INTO conversaciones(usuario1_id, usuario2_id) VALUES (?, ?)";
            try (PreparedStatement sentencia = conexion.prepareStatement(insertar)) {
                sentencia.setInt(1, usuario1);
                sentencia.setInt(2, usuario2);
                sentencia.executeUpdate();
            } catch (SQLException e) {
                Optional<ConversacionDTO> creadaEnParalelo = buscarEnConexion(conexion, usuario1, usuario2);
                if (creadaEnParalelo.isPresent()) {
                    return creadaEnParalelo.get();
                }
                throw e;
            }
            return buscarEnConexion(conexion, usuario1, usuario2)
                    .orElseThrow(() -> new SQLException("No se pudo recuperar la conversación creada."));
        }
    }

    /**
     * Busca una conversación existente entre dos usuarios sin crearla.
     *
     * @param primerUsuarioId primer participante
     * @param segundoUsuarioId segundo participante
     * @return conversación encontrada o vacío
     * @throws SQLException si falla la consulta
     */
    public Optional<ConversacionDTO> buscarEntreUsuarios(int primerUsuarioId, int segundoUsuarioId)
            throws SQLException {
        if (primerUsuarioId <= 0 || segundoUsuarioId <= 0 || primerUsuarioId == segundoUsuarioId) {
            return Optional.empty();
        }
        int usuario1 = Math.min(primerUsuarioId, segundoUsuarioId);
        int usuario2 = Math.max(primerUsuarioId, segundoUsuarioId);
        try (Connection conexion = ConexionBD.obtenerConexion()) {
            return buscarEnConexion(conexion, usuario1, usuario2);
        }
    }

    /**
     * Busca una conversación por su identificador primario.
     *
     * @param idConversacion identificador de la conversación
     * @return conversación o vacío
     * @throws SQLException si falla la consulta
     */
    public Optional<ConversacionDTO> buscarPorId(int idConversacion) throws SQLException {
        if (idConversacion <= 0) {
            return Optional.empty();
        }
        String sql = "SELECT id_conversacion, usuario1_id, usuario2_id, fecha_creacion "
                + "FROM conversaciones WHERE id_conversacion = ?";
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idConversacion);
            try (ResultSet resultado = sentencia.executeQuery()) {
                return resultado.next() ? Optional.of(mapear(resultado)) : Optional.empty();
            }
        }
    }

    /**
     * Lista todas las conversaciones en las que participa un usuario.
     *
     * @param idUsuario identificador del usuario
     * @return lista de conversaciones
     * @throws SQLException si falla la consulta
     */
    public List<ConversacionDTO> listarDeUsuario(int idUsuario) throws SQLException {
        String sql = "SELECT id_conversacion, usuario1_id, usuario2_id, fecha_creacion "
                + "FROM conversaciones WHERE usuario1_id = ? OR usuario2_id = ? "
                + "ORDER BY fecha_creacion DESC, id_conversacion DESC";
        List<ConversacionDTO> conversaciones = new ArrayList<>();
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idUsuario);
            sentencia.setInt(2, idUsuario);
            try (ResultSet resultado = sentencia.executeQuery()) {
                while (resultado.next()) {
                    conversaciones.add(mapear(resultado));
                }
            }
        }
        return conversaciones;
    }

    private Optional<ConversacionDTO> buscarEnConexion(Connection conexion, int usuario1, int usuario2)
            throws SQLException {
        String sql = "SELECT id_conversacion, usuario1_id, usuario2_id, fecha_creacion "
                + "FROM conversaciones WHERE usuario1_id = ? AND usuario2_id = ?";
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, usuario1);
            sentencia.setInt(2, usuario2);
            try (ResultSet resultado = sentencia.executeQuery()) {
                return resultado.next() ? Optional.of(mapear(resultado)) : Optional.empty();
            }
        }
    }

    private ConversacionDTO mapear(ResultSet resultado) throws SQLException {
        return new ConversacionDTO(
                resultado.getInt("id_conversacion"),
                resultado.getInt("usuario1_id"),
                resultado.getInt("usuario2_id"),
                resultado.getString("fecha_creacion"));
    }

    private void validarParticipantes(int primero, int segundo) {
        if (primero <= 0 || segundo <= 0) {
            throw new IllegalArgumentException("Los identificadores de usuario deben ser positivos.");
        }
        if (primero == segundo) {
            throw new IllegalArgumentException("Un usuario no puede abrir una conversación consigo mismo.");
        }
    }
}
