package com.wisp.repositorio;

import com.wisp.repositorio.dto.UsuarioDTO;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Operaciones de persistencia para usuarios y verificación de credenciales.
 */
public class UsuarioDAO {

    private static final int LONGITUD_MAXIMA_NOMBRE = 50;

    /**
     * Crea un usuario sin clave configurada (hash vacío) para entornos de desarrollo local.
     *
     * @param nombre nombre único del usuario
     * @return DTO del usuario insertado
     * @throws SQLException si falla la inserción o ya existe el nombre
     */
    public UsuarioDTO crear(String nombre) throws SQLException {
        String nombreLimpio = validarNombre(nombre);
        return insertarUsuario(nombreLimpio, "");
    }

    /**
     * Crea un usuario almacenando su clave derivada con PBKDF2-HMAC-SHA256.
     *
     * @param nombre nombre único del usuario
     * @param clave clave de acceso no vacía
     * @return DTO del usuario insertado
     * @throws SQLException si falla la inserción o ya existe el nombre
     */
    public UsuarioDTO crearConClave(String nombre, char[] clave) throws SQLException {
        String nombreLimpio = validarNombre(nombre);
        String hash = SeguridadCredenciales.generarHash(clave);
        return insertarUsuario(nombreLimpio, hash);
    }

    /**
     * Busca un usuario por su identificador numérico.
     *
     * @param id identificador del usuario
     * @return usuario encontrado o vacío
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public Optional<UsuarioDTO> buscarPorId(int id) throws SQLException {
        if (id <= 0) {
            return Optional.empty();
        }
        try (Connection conexion = ConexionBD.obtenerConexion()) {
            return buscarPorIdEnConexion(conexion, id);
        }
    }

    /**
     * Busca un usuario por nombre sin distinguir mayúsculas/minúsculas.
     *
     * @param nombre nombre de usuario buscado
     * @return usuario encontrado o vacío
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public Optional<UsuarioDTO> buscarPorNombre(String nombre) throws SQLException {
        if (nombre == null || nombre.isBlank()) {
            return Optional.empty();
        }
        String nombreLimpio = nombre.trim();
        if (nombreLimpio.length() > LONGITUD_MAXIMA_NOMBRE) {
            return Optional.empty();
        }
        String sql = "SELECT id_usuario, nombre_usuario, fecha_registro, ultimo_acceso "
                + "FROM usuarios WHERE nombre_usuario = ? COLLATE NOCASE";
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, nombreLimpio);
            try (ResultSet resultado = sentencia.executeQuery()) {
                return resultado.next() ? Optional.of(mapear(resultado)) : Optional.empty();
            }
        }
    }

    /**
     * Comprueba si el usuario tiene una clave PBKDF2 configurada.
     *
     * @param idUsuario identificador del usuario
     * @return true si posee hash de clave no vacío
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public boolean tieneClaveConfigurada(int idUsuario) throws SQLException {
        if (idUsuario <= 0) {
            return false;
        }
        String sql = "SELECT password_hash FROM usuarios WHERE id_usuario = ?";
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idUsuario);
            try (ResultSet resultado = sentencia.executeQuery()) {
                if (!resultado.next()) {
                    return false;
                }
                return SeguridadCredenciales.tieneHashConfigurado(resultado.getString("password_hash"));
            }
        }
    }

    /**
     * Verifica la clave suministrada contra el hash PBKDF2 del usuario.
     *
     * @param idUsuario identificador del usuario
     * @param clave clave a comprobar
     * @return true si el usuario existe, tiene clave y coincide
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public boolean verificarCredenciales(int idUsuario, char[] clave) throws SQLException {
        if (idUsuario <= 0 || clave == null || clave.length == 0) {
            return false;
        }
        String sql = "SELECT password_hash FROM usuarios WHERE id_usuario = ?";
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idUsuario);
            try (ResultSet resultado = sentencia.executeQuery()) {
                if (!resultado.next()) {
                    return false;
                }
                return SeguridadCredenciales.verificar(clave, resultado.getString("password_hash"));
            }
        }
    }

    /**
     * Lista todos los usuarios ordenados alfabéticamente.
     *
     * @return lista de usuarios registrados
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public List<UsuarioDTO> listarTodos() throws SQLException {
        String sql = "SELECT id_usuario, nombre_usuario, fecha_registro, ultimo_acceso "
                + "FROM usuarios ORDER BY nombre_usuario COLLATE NOCASE, id_usuario ASC";
        List<UsuarioDTO> usuarios = new ArrayList<>();
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql);
             ResultSet resultado = sentencia.executeQuery()) {
            while (resultado.next()) {
                usuarios.add(mapear(resultado));
            }
        }
        return usuarios;
    }

    /**
     * Actualiza la fecha/hora de último acceso del usuario al instante actual UTC.
     *
     * @param idUsuario identificador del usuario
     * @return true si el registro existía y fue actualizado
     * @throws SQLException si ocurre un error de acceso a datos
     */
    public boolean actualizarUltimoAcceso(int idUsuario) throws SQLException {
        if (idUsuario <= 0) {
            return false;
        }
        String sql = "UPDATE usuarios SET ultimo_acceso = strftime('%Y-%m-%dT%H:%M:%fZ', 'now') "
                + "WHERE id_usuario = ?";
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idUsuario);
            return sentencia.executeUpdate() == 1;
        }
    }

    private UsuarioDTO insertarUsuario(String nombreLimpio, String passwordHash) throws SQLException {
        String sql = "INSERT INTO usuarios(nombre_usuario, password_hash) VALUES (?, ?)";
        try (Connection conexion = ConexionBD.obtenerConexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, nombreLimpio);
            sentencia.setString(2, passwordHash);
            sentencia.executeUpdate();
            try (Statement consultaId = conexion.createStatement();
                 ResultSet resultadoId = consultaId.executeQuery("SELECT last_insert_rowid()")) {
                if (resultadoId.next()) {
                    return buscarPorIdEnConexion(conexion, resultadoId.getInt(1))
                            .orElseThrow(() -> new SQLException("No se pudo recuperar el usuario creado."));
                }
            }
        }
        throw new SQLException("No se pudo insertar el usuario.");
    }

    private Optional<UsuarioDTO> buscarPorIdEnConexion(Connection conexion, int idUsuario)
            throws SQLException {
        String sql = "SELECT id_usuario, nombre_usuario, fecha_registro, ultimo_acceso "
                + "FROM usuarios WHERE id_usuario = ?";
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idUsuario);
            try (ResultSet resultado = sentencia.executeQuery()) {
                return resultado.next() ? Optional.of(mapear(resultado)) : Optional.empty();
            }
        }
    }

    private UsuarioDTO mapear(ResultSet resultado) throws SQLException {
        return new UsuarioDTO(
                resultado.getInt("id_usuario"),
                resultado.getString("nombre_usuario"),
                resultado.getString("fecha_registro"),
                resultado.getString("ultimo_acceso"));
    }

    private String validarNombre(String nombreUsuario) {
        if (nombreUsuario == null || nombreUsuario.isBlank()) {
            throw new IllegalArgumentException("El nombre de usuario no puede estar vacío.");
        }
        String nombre = nombreUsuario.trim();
        if (nombre.length() > LONGITUD_MAXIMA_NOMBRE) {
            throw new IllegalArgumentException("El nombre de usuario no puede superar 50 caracteres.");
        }
        return nombre;
    }
}
