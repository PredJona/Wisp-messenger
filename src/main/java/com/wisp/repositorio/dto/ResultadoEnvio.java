package com.wisp.repositorio.dto;

/** Resultado persistente de una solicitud, diferenciando inserción de reintento. */
public record ResultadoEnvio(MensajeDTO mensaje, boolean nuevo) {
}
