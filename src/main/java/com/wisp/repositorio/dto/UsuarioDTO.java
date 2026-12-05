package com.wisp.repositorio.dto;

/**
 * Datos persistidos de un usuario registrado en Wisp.
 *
 * @param idUsuario identificador único del usuario
 * @param nombreUsuario nombre visible del usuario
 * @param fechaRegistro marca temporal ISO-8601 de alta
 * @param ultimoAcceso marca temporal ISO-8601 del último inicio de sesión o null
 */
public record UsuarioDTO(
        int idUsuario,
        String nombreUsuario,
        String fechaRegistro,
        String ultimoAcceso) {
}
