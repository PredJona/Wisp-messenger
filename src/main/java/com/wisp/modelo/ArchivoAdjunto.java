package com.wisp.modelo;

/**
 * Representa un archivo adjunto enviado entre dos usuarios dentro de Wisp.
 */
public class ArchivoAdjunto {

    public static final double TAMANIO_MAXIMO_BYTES = 25.0 * 1024 * 1024;
    public static final double INCREMENTO_PROGRESO_DEFECTO = 25.0;
    public static final String ESTADO_PENDIENTE = "Pendiente";
    public static final String ESTADO_EN_PROGRESO = "En progreso";
    public static final String ESTADO_COMPLETADO = "Completado";
    public static final String ESTADO_ERROR = "Error";

    private final String nombreArchivo;
    private final String tipoArchivo;
    private final double tamanioBytes;
    private final Usuario remitente;
    private final Usuario destinatario;
    private String estadoTransferencia;
    private double progresoPorcentaje;

    /**
     * Crea la representación de un archivo adjunto.
     *
     * @param nombreArchivo nombre del archivo
     * @param tipoArchivo tipo o extensión MIME del archivo
     * @param tamanioBytes tamaño del archivo en bytes
     * @param remitente usuario que envía el archivo
     * @param destinatario usuario que recibe el archivo
     */
    public ArchivoAdjunto(String nombreArchivo, String tipoArchivo,
            double tamanioBytes, Usuario remitente, Usuario destinatario) {
        this.nombreArchivo = nombreArchivo == null ? "" : nombreArchivo.trim();
        this.tipoArchivo = tipoArchivo == null ? "" : tipoArchivo.trim();
        this.tamanioBytes = tamanioBytes;
        this.remitente = remitente;
        this.destinatario = destinatario;
        this.estadoTransferencia = ESTADO_PENDIENTE;
        this.progresoPorcentaje = 0.0;
    }

    /**
     * Valida que el archivo tenga metadatos completos, tamaño dentro del límite
     * y participantes distintos.
     *
     * @return true si el archivo cumple todas las reglas de validación
     */
    public boolean validarArchivo() {
        if (nombreArchivo.isBlank() || tipoArchivo.isBlank()) {
            return false;
        }
        if (tamanioBytes <= 0 || tamanioBytes > TAMANIO_MAXIMO_BYTES) {
            return false;
        }
        return remitente != null
                && destinatario != null
                && !remitente.equals(destinatario);
    }

    /**
     * Avanza el progreso de transferencia en un incremento estándar del 25%.
     *
     * @throws IllegalStateException si el archivo no pasa la validación
     */
    public void actualizarProgreso() {
        actualizarProgreso(Math.min(100.0, progresoPorcentaje + INCREMENTO_PROGRESO_DEFECTO));
    }

    /**
     * Actualiza el progreso de la transferencia a un porcentaje específico.
     *
     * @param nuevoPorcentaje valor entre 0 y 100
     * @throws IllegalStateException si el archivo no es válido
     * @throws IllegalArgumentException si el porcentaje está fuera de rango
     */
    public void actualizarProgreso(double nuevoPorcentaje) {
        if (!validarArchivo()) {
            this.estadoTransferencia = ESTADO_ERROR;
            throw new IllegalStateException(
                    "No se puede transferir un archivo adjunto inválido.");
        }
        if (nuevoPorcentaje < 0.0 || nuevoPorcentaje > 100.0) {
            throw new IllegalArgumentException(
                    "El progreso debe estar entre 0 y 100.");
        }

        this.progresoPorcentaje = nuevoPorcentaje;
        if (progresoPorcentaje >= 100.0) {
            this.estadoTransferencia = ESTADO_COMPLETADO;
        } else if (progresoPorcentaje > 0.0) {
            this.estadoTransferencia = ESTADO_EN_PROGRESO;
        } else {
            this.estadoTransferencia = ESTADO_PENDIENTE;
        }
    }

    /**
     * Indica si la transferencia del archivo se completó.
     *
     * @return true si el progreso alcanzó el 100% y el estado es Completado
     */
    public boolean estaCompleto() {
        return progresoPorcentaje >= 100.0
                && ESTADO_COMPLETADO.equals(estadoTransferencia);
    }

    public String obtenerNombreArchivo() {
        return nombreArchivo;
    }

    public String obtenerTipoArchivo() {
        return tipoArchivo;
    }

    public double obtenerTamanioBytes() {
        return tamanioBytes;
    }

    public Usuario obtenerRemitente() {
        return remitente;
    }

    public Usuario obtenerDestinatario() {
        return destinatario;
    }

    public String obtenerEstadoTransferencia() {
        return estadoTransferencia;
    }

    public double obtenerProgresoPorcentaje() {
        return progresoPorcentaje;
    }
}
