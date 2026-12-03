package com.wisp.modelo;

import java.util.Objects;

/**
 * Representa a una persona que participa en conversaciones de Wisp.
 */
public class Usuario {

    public static final String ESTADO_CONECTADO = "Conectado";
    public static final String ESTADO_DESCONECTADO = "Desconectado";
    public static final String ESTADO_AUSENTE = "Ausente";
    public static final int LONGITUD_MAXIMA_NOMBRE = 50;

    private final int idUsuario;
    private final String nombreUsuario;
    private String estadoConexion;

    /**
     * Crea un usuario con sus datos básicos y estado inicial desconectado.
     *
     * @param idUsuario identificador positivo del usuario
     * @param nombreUsuario nombre no vacío del usuario
     * @throws IllegalArgumentException si el identificador o el nombre no son válidos
     */
    public Usuario(int idUsuario, String nombreUsuario) {
        if (idUsuario <= 0) {
            throw new IllegalArgumentException(
                    "El identificador del usuario debe ser mayor que cero.");
        }
        if (nombreUsuario == null || nombreUsuario.isBlank()) {
            throw new IllegalArgumentException(
                    "El nombre de usuario no puede estar vacío.");
        }
        String nombreLimpio = nombreUsuario.trim();
        if (nombreLimpio.length() > LONGITUD_MAXIMA_NOMBRE) {
            throw new IllegalArgumentException(
                    "El nombre de usuario no puede superar los "
                            + LONGITUD_MAXIMA_NOMBRE + " caracteres.");
        }

        this.idUsuario = idUsuario;
        this.nombreUsuario = nombreLimpio;
        this.estadoConexion = ESTADO_DESCONECTADO;
    }

    /**
     * Muestra en consola los datos básicos del usuario.
     */
    public void mostrarDatos() {
        System.out.println(this);
    }

    /**
     * Cambia el estado de conexión del usuario tras validar que sea un estado permitido.
     *
     * @param nuevoEstado nuevo estado de conexión ("Conectado", "Desconectado" o "Ausente")
     * @throws IllegalArgumentException si el estado es nulo o no reconocido
     */
    public void cambiarEstadoConexion(String nuevoEstado) {
        if (nuevoEstado == null || nuevoEstado.isBlank()) {
            throw new IllegalArgumentException(
                    "El estado de conexión no puede estar vacío.");
        }

        String estadoNormalizado = normalizarEstado(nuevoEstado.trim());
        if (estadoNormalizado == null) {
            throw new IllegalArgumentException(
                    "Estado de conexión no válido: " + nuevoEstado
                            + ". Valores permitidos: Conectado, Desconectado, Ausente.");
        }
        this.estadoConexion = estadoNormalizado;
    }

    /**
     * Obtiene el identificador único del usuario.
     *
     * @return identificador del usuario
     */
    public int obtenerIdUsuario() {
        return idUsuario;
    }

    /**
     * Obtiene el nombre del usuario.
     *
     * @return nombre del usuario
     */
    public String obtenerNombreUsuario() {
        return nombreUsuario;
    }

    /**
     * Obtiene el estado de conexión actual del usuario.
     *
     * @return estado de conexión
     */
    public String obtenerEstadoConexion() {
        return estadoConexion;
    }

    /**
     * Indica si el usuario se encuentra conectado y disponible para recibir mensajes.
     *
     * @return true si el estado actual es Conectado
     */
    public boolean estaConectado() {
        return ESTADO_CONECTADO.equals(estadoConexion);
    }

    private String normalizarEstado(String estado) {
        if (ESTADO_CONECTADO.equalsIgnoreCase(estado)) {
            return ESTADO_CONECTADO;
        }
        if (ESTADO_DESCONECTADO.equalsIgnoreCase(estado)) {
            return ESTADO_DESCONECTADO;
        }
        if (ESTADO_AUSENTE.equalsIgnoreCase(estado)) {
            return ESTADO_AUSENTE;
        }
        return null;
    }

    @Override
    public boolean equals(Object otro) {
        if (this == otro) {
            return true;
        }
        if (!(otro instanceof Usuario usuario)) {
            return false;
        }
        return idUsuario == usuario.idUsuario;
    }

    @Override
    public int hashCode() {
        return Objects.hash(idUsuario);
    }

    @Override
    public String toString() {
        return "Usuario #" + idUsuario + " - " + nombreUsuario
                + " (" + estadoConexion + ")";
    }
}
