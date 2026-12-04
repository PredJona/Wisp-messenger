package com.wisp.repositorio.dto;

public record MensajeDTO(int idMensaje, int idConversacion, int remitenteId,
        int destinatarioId, String contenido, String fechaHora, String estadoEnvio) { }
