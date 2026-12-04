package com.wisp.modelo;

import java.util.Objects;

/**
 * Representa un mensaje especializado que transporta un archivo adjunto entre usuarios.
 */
public class MensajeArchivo extends Mensaje {

    private final ArchivoAdjunto archivoAdjunto;

    /**
     * Crea un mensaje con archivo adjunto y descripción opcional.
     *
     * @param idMensaje identificador del mensaje
     * @param remitente usuario que envía el mensaje
     * @param destinatario usuario que recibe el mensaje
     * @param contenido descripción opcional del archivo
     * @param fechaHora fecha y hora del envío
     * @param archivoAdjunto archivo asociado al mensaje
     * @throws IllegalArgumentException si el archivo es nulo o sus participantes no coinciden
     */
    public MensajeArchivo(int idMensaje, Usuario remitente, Usuario destinatario,
            String contenido, String fechaHora, ArchivoAdjunto archivoAdjunto) {
        this(validarArchivoAdjunto(remitente, destinatario, archivoAdjunto),
                idMensaje, remitente, destinatario, contenido, fechaHora);
    }

    private MensajeArchivo(ArchivoAdjunto archivoAdjunto, int idMensaje,
            Usuario remitente, Usuario destinatario, String contenido, String fechaHora) {
        super(idMensaje, remitente, destinatario, contenido, fechaHora);
        this.archivoAdjunto = archivoAdjunto;
    }

    private static ArchivoAdjunto validarArchivoAdjunto(
            Usuario remitente, Usuario destinatario, ArchivoAdjunto archivoAdjunto) {
        if (archivoAdjunto == null) {
            throw new IllegalArgumentException(
                    "El archivo adjunto es obligatorio para un mensaje de archivo.");
        }
        if (remitente != null && destinatario != null
                && (!remitente.equals(archivoAdjunto.obtenerRemitente())
                        || !destinatario.equals(archivoAdjunto.obtenerDestinatario()))) {
            throw new IllegalArgumentException(
                    "Los participantes del archivo adjunto deben coincidir con los del mensaje.");
        }
        return archivoAdjunto;
    }

    @Override
    public String obtenerTipo() {
        return "ARCHIVO";
    }

    /**
     * Valida que el archivo adjunto sea válido y que la descripción opcional
     * no supere el límite de caracteres.
     *
     * @return true si el mensaje de archivo es válido
     */
    @Override
    public boolean validarContenido() {
        return archivoAdjunto.validarArchivo()
                && obtenerContenido().length() <= LONGITUD_MAXIMA_CONTENIDO;
    }

    @Override
    public String obtenerResumen() {
        String detalleTexto = obtenerContenido().isBlank()
                ? ""
                : " - " + obtenerContenido();
        return String.format("[%s] %s -> %s [ARCHIVO: %s (%s, %.0f B)]%s (%s)",
                obtenerFechaHora(),
                obtenerRemitente().obtenerNombreUsuario(),
                obtenerDestinatario().obtenerNombreUsuario(),
                archivoAdjunto.obtenerNombreArchivo(),
                archivoAdjunto.obtenerTipoArchivo(),
                archivoAdjunto.obtenerTamanioBytes(),
                detalleTexto,
                obtenerEstadoEnvio());
    }

    /**
     * Obtiene el archivo adjunto asociado a este mensaje.
     *
     * @return archivo adjunto
     */
    public ArchivoAdjunto obtenerArchivoAdjunto() {
        return archivoAdjunto;
    }

    @Override
    public boolean equals(Object otro) {
        if (this == otro) {
            return true;
        }
        if (!super.equals(otro)) {
            return false;
        }
        MensajeArchivo otroArchivo = (MensajeArchivo) otro;
        return Objects.equals(archivoAdjunto, otroArchivo.archivoAdjunto);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), archivoAdjunto);
    }
}
