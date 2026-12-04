package com.wisp.modelo;

/**
 * Representa un archivo adjunto enviado entre dos usuarios dentro de Wisp.
 */
public class ArchivoAdjunto {

    public static final long TAMANIO_MAXIMO_BYTES = 25L * 1024L * 1024L;
    public static final double INCREMENTO_PROGRESO_DEFECTO = 25.0;
    public static final String ESTADO_PENDIENTE = "Pendiente";
    public static final String ESTADO_EN_PROGRESO = "En progreso";
    public static final String ESTADO_COMPLETADO = "Completado";
    public static final String ESTADO_ERROR = "Error";

    private final String nombreArchivo;
    private final String tipoArchivo;
    private final long tamanioBytes;
    private final Usuario remitente;
    private final Usuario destinatario;
    private String estadoTransferencia;
    private double progresoPorcentaje;

    /**
     * Crea la representación de un archivo adjunto.
     *
     * @param nombreArchivo nombre del archivo
     * @param tipoArchivo tipo o extensión MIME del archivo
     * @param tamanioBytes tamaño exacto del archivo en bytes enteros
     * @param remitente usuario que envía el archivo
     * @param destinatario usuario que recibe el archivo
     */
    public ArchivoAdjunto(String nombreArchivo, String tipoArchivo,
            long tamanioBytes, Usuario remitente, Usuario destinatario) {
        this.nombreArchivo = nombreArchivo == null ? "" : nombreArchivo.trim();
        this.tipoArchivo = tipoArchivo == null ? "" : tipoArchivo.trim();
        this.tamanioBytes = tamanioBytes;
        this.remitente = remitente;
        this.destinatario = destinatario;
        this.estadoTransferencia = ESTADO_PENDIENTE;
        this.progresoPorcentaje = 0.0;
    }

    /**
     * Valida que el archivo tenga metadatos completos, tamaño entero dentro del límite
     * y participantes distintos.
     *
     * @return true si el archivo cumple todas las reglas de validación
     */
    public boolean validarArchivo() {
        if (nombreArchivo.isBlank() || tipoArchivo.isBlank()) {
            return false;
        }
        if (tamanioBytes <= 0L || tamanioBytes > TAMANIO_MAXIMO_BYTES) {
            return false;
        }
        return remitente != null
                && destinatario != null
                && !remitente.equals(destinatario);
    }

    /**
     * Avanza el progreso de transferencia en un incremento estándar del 25%.
     *
     * @throws IllegalStateException si el archivo es inválido o la transferencia ya terminó
     */
    public void actualizarProgreso() {
        actualizarProgreso(Math.min(100.0, progresoPorcentaje + INCREMENTO_PROGRESO_DEFECTO));
    }

    /**
     * Actualiza el progreso de la transferencia respetando transiciones válidas de estado:
     * Pendiente (0%) -> En progreso (0% < p < 100%) -> Completado (100%).
     * El estado Completado es terminal y el progreso no puede retroceder.
     *
     * @param nuevoPorcentaje valor finito entre 0 y 100 mayor o igual al progreso actual
     * @throws IllegalStateException si el archivo es inválido, la transferencia ya terminó o el progreso retrocede
     * @throws IllegalArgumentException si el porcentaje es NaN, infinito o está fuera de [0, 100]
     */
    public void actualizarProgreso(double nuevoPorcentaje) {
        if (!validarArchivo()) {
            this.estadoTransferencia = ESTADO_ERROR;
            throw new IllegalStateException(
                    "No se puede transferir un archivo adjunto inválido.");
        }
        if (ESTADO_COMPLETADO.equals(this.estadoTransferencia)) {
            throw new IllegalStateException(
                    "La transferencia ya fue completada y no puede modificarse.");
        }
        if (!Double.isFinite(nuevoPorcentaje)
                || nuevoPorcentaje < 0.0
                || nuevoPorcentaje > 100.0) {
            throw new IllegalArgumentException(
                    "El progreso debe ser un número finito entre 0 y 100.");
        }
        if (nuevoPorcentaje < this.progresoPorcentaje) {
            throw new IllegalStateException(
                    "El progreso de la transferencia no puede retroceder.");
        }

        this.progresoPorcentaje = nuevoPorcentaje;
        if (progresoPorcentaje == 100.0) {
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
        return progresoPorcentaje == 100.0
                && ESTADO_COMPLETADO.equals(estadoTransferencia);
    }

    public String obtenerNombreArchivo() {
        return nombreArchivo;
    }

    public String obtenerTipoArchivo() {
        return tipoArchivo;
    }

    public long obtenerTamanioBytes() {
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
