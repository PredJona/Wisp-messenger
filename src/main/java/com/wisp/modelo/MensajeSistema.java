package com.wisp.modelo;

/**
 * Representa un aviso automático generado por el sistema dentro de una conversación.
 */
public class MensajeSistema extends Mensaje {

    /**
     * Crea un aviso del sistema dirigido a un usuario participante.
     *
     * @param idMensaje identificador del mensaje
     * @param destinatario usuario destinatario del aviso
     * @param contenido texto del aviso del sistema
     * @param fechaHora fecha y hora del evento
     */
    public MensajeSistema(int idMensaje, Usuario destinatario,
            String contenido, String fechaHora) {
        super(idMensaje, destinatario, contenido, fechaHora);
    }

    @Override
    public String obtenerTipo() {
        return "SISTEMA";
    }

    @Override
    public String obtenerResumen() {
        return String.format("[%s] [SISTEMA] para %s: %s (%s)",
                obtenerFechaHora(),
                obtenerDestinatario().obtenerNombreUsuario(),
                obtenerContenido(),
                obtenerEstadoEnvio());
    }
}
