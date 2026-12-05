package com.wisp.repositorio.dto;

/**
 * Datos persistidos de una conversación privada entre dos usuarios.
 *
 * @param idConversacion identificador único de la conversación
 * @param usuario1Id identificador menor del par de usuarios
 * @param usuario2Id identificador mayor del par de usuarios
 * @param fechaCreacion marca temporal ISO-8601 de creación
 */
public record ConversacionDTO(
        int idConversacion,
        int usuario1Id,
        int usuario2Id,
        String fechaCreacion) {
}
