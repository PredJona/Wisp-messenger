package com.wisp.repositorio.dto;

/**
 * Datos persistidos de un mensaje privado en SQLite.
 *
 * @param idMensaje identificador único del mensaje
 * @param idConversacion identificador de la conversación asociada
 * @param remitenteId identificador del usuario emisor
 * @param destinatarioId identificador del usuario receptor
 * @param contenido texto del mensaje
 * @param fechaHora marca temporal ISO-8601 de creación
 * @param estadoEnvio estado actual del envío (PENDIENTE, ENVIADO, ENTREGADO, LEIDO, NO_ENTREGADO)
 */
public record MensajeDTO(
        int idMensaje,
        int idConversacion,
        int remitenteId,
        int destinatarioId,
        String contenido,
        String fechaHora,
        String estadoEnvio) {
}
