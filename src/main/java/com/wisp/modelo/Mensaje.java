package com.wisp.modelo;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Representa un mensaje de texto enviado entre dos usuarios y sirve como clase base
 * para otros tipos especializados de mensajes en Wisp.
 */
public class Mensaje {

    public static final int LONGITUD_MAXIMA_CONTENIDO = 1000;
    public static final String ESTADO_PENDIENTE = "Pendiente";
    public static final String ESTADO_ENVIADO = "Enviado";
    public static final String ESTADO_ENTREGADO = "Entregado";
    public static final String ESTADO_NO_ENTREGADO = "No entregado";

    private static final DateTimeFormatter FORMATO_FECHA =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final int idMensaje;
    private final Usuario remitente;
    private final Usuario destinatario;
    private final String contenido;
    private final String fechaHora;
    private String estadoEnvio;

    /**
     * Crea un mensaje de texto entre dos usuarios distintos.
     *
     * @param idMensaje identificador positivo del mensaje
     * @param remitente usuario que envía el mensaje
     * @param destinatario usuario que recibe el mensaje
     * @param contenido texto del mensaje
     * @param fechaHora fecha y hora del envío; si está vacía se asigna la hora actual
     * @throws IllegalArgumentException si el identificador es inválido o los participantes no cumplen las reglas
     */
    public Mensaje(int idMensaje, Usuario remitente, Usuario destinatario,
            String contenido, String fechaHora) {
        this(validarMensajeUsuario(idMensaje, remitente, destinatario),
                remitente, destinatario, contenido, fechaHora, ESTADO_PENDIENTE);
    }

    /**
     * Constructor protegido para subclases de avisos generados por el sistema sin remitente humano.
     *
     * @param idMensaje identificador positivo del mensaje
     * @param destinatario usuario al que va dirigido el aviso
     * @param contenido texto del aviso
     * @param fechaHora fecha y hora del aviso
     */
    protected Mensaje(int idMensaje, Usuario destinatario,
            String contenido, String fechaHora) {
        this(validarMensajeSistema(idMensaje, destinatario),
                null, destinatario, contenido, fechaHora, ESTADO_ENVIADO);
    }

    private Mensaje(int idMensaje, Usuario remitente, Usuario destinatario,
            String contenido, String fechaHora, String estadoInicial) {
        this.idMensaje = idMensaje;
        this.remitente = remitente;
        this.destinatario = destinatario;
        this.contenido = contenido == null ? "" : contenido.trim();
        this.fechaHora = normalizarFechaHora(fechaHora);
        this.estadoEnvio = estadoInicial;
    }

    private static int validarMensajeUsuario(int idMensaje, Usuario remitente, Usuario destinatario) {
        if (idMensaje <= 0) {
            throw new IllegalArgumentException(
                    "El identificador del mensaje debe ser mayor que cero.");
        }
        if (remitente == null || destinatario == null) {
            throw new IllegalArgumentException(
                    "El remitente y el destinatario son obligatorios.");
        }
        if (remitente.equals(destinatario)) {
            throw new IllegalArgumentException(
                    "Un usuario no puede enviarse un mensaje a sí mismo.");
        }
        return idMensaje;
    }

    private static int validarMensajeSistema(int idMensaje, Usuario destinatario) {
        if (idMensaje <= 0) {
            throw new IllegalArgumentException(
                    "El identificador del mensaje debe ser mayor que cero.");
        }
        if (destinatario == null) {
            throw new IllegalArgumentException(
                    "El destinatario es obligatorio.");
        }
        return idMensaje;
    }

    /**
     * Valida que el contenido del mensaje no esté vacío ni supere la longitud máxima.
     *
     * @return true si el contenido es válido
     */
    public boolean validarContenido() {
        return !contenido.isBlank()
                && contenido.length() <= LONGITUD_MAXIMA_CONTENIDO;
    }

    /**
     * Devuelve el tipo de mensaje para distinguir subclases de forma polimórfica.
     *
     * @return tipo del mensaje
     */
    public String obtenerTipo() {
        return "TEXTO";
    }

    /**
     * Muestra en consola el resumen legible del mensaje.
     */
    public void mostrarMensaje() {
        System.out.println(obtenerResumen());
    }

    /**
     * Construye una representación legible del mensaje.
     *
     * @return resumen formateado del mensaje
     */
    public String obtenerResumen() {
        return String.format("[%s] %s -> %s: %s (%s)",
                fechaHora,
                remitente.obtenerNombreUsuario(),
                destinatario.obtenerNombreUsuario(),
                contenido,
                estadoEnvio);
    }

    /**
     * Actualiza el estado de envío validando que sea uno de los estados permitidos.
     *
     * @param nuevoEstado nuevo estado de envío
     * @throws IllegalArgumentException si el estado no es válido
     */
    public void cambiarEstadoEnvio(String nuevoEstado) {
        if (nuevoEstado == null || nuevoEstado.isBlank()) {
            throw new IllegalArgumentException(
                    "El estado de envío no puede estar vacío.");
        }
        String estadoNormalizado = normalizarEstadoEnvio(nuevoEstado.trim());
        if (estadoNormalizado == null) {
            throw new IllegalArgumentException(
                    "Estado de envío no válido: " + nuevoEstado);
        }
        this.estadoEnvio = estadoNormalizado;
    }

    public int obtenerIdMensaje() {
        return idMensaje;
    }

    public Usuario obtenerRemitente() {
        return remitente;
    }

    public Usuario obtenerDestinatario() {
        return destinatario;
    }

    public String obtenerContenido() {
        return contenido;
    }

    public String obtenerFechaHora() {
        return fechaHora;
    }

    public String obtenerEstadoEnvio() {
        return estadoEnvio;
    }

    private static String normalizarFechaHora(String valorFechaHora) {
        if (valorFechaHora == null || valorFechaHora.isBlank()) {
            return LocalDateTime.now().format(FORMATO_FECHA);
        }
        return valorFechaHora.trim();
    }

    private String normalizarEstadoEnvio(String estado) {
        if (ESTADO_PENDIENTE.equalsIgnoreCase(estado)) {
            return ESTADO_PENDIENTE;
        }
        if (ESTADO_ENVIADO.equalsIgnoreCase(estado)) {
            return ESTADO_ENVIADO;
        }
        if (ESTADO_ENTREGADO.equalsIgnoreCase(estado)) {
            return ESTADO_ENTREGADO;
        }
        if (ESTADO_NO_ENTREGADO.equalsIgnoreCase(estado)) {
            return ESTADO_NO_ENTREGADO;
        }
        return null;
    }

    @Override
    public boolean equals(Object otro) {
        if (this == otro) {
            return true;
        }
        if (otro == null || getClass() != otro.getClass()) {
            return false;
        }
        Mensaje mensaje = (Mensaje) otro;
        return idMensaje == mensaje.idMensaje;
    }

    @Override
    public int hashCode() {
        return Objects.hash(idMensaje);
    }

    @Override
    public String toString() {
        return obtenerResumen();
    }
}
