package com.wisp.modelo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Representa una conversación entre dos usuarios y administra su historial de mensajes en memoria.
 */
public class Conversacion {

    private final int idConversacion;
    private final Usuario participanteUno;
    private final Usuario participanteDos;
    private final List<Mensaje> mensajes;
    private final Set<Integer> idsMensajes;
    private Mensaje ultimoMensaje;

    /**
     * Crea una conversación privada entre dos usuarios distintos.
     *
     * @param idConversacion identificador positivo de la conversación
     * @param participanteUno primer participante
     * @param participanteDos segundo participante
     * @throws IllegalArgumentException si el identificador es inválido o los participantes no son válidos
     */
    public Conversacion(int idConversacion, Usuario participanteUno,
            Usuario participanteDos) {
        this(validarConversacion(idConversacion, participanteUno, participanteDos),
                participanteUno, participanteDos, new ArrayList<>(), new HashSet<>());
    }

    private Conversacion(int idConversacion, Usuario participanteUno,
            Usuario participanteDos, List<Mensaje> mensajesIniciales,
            Set<Integer> idsMensajesIniciales) {
        this.idConversacion = idConversacion;
        this.participanteUno = participanteUno;
        this.participanteDos = participanteDos;
        this.mensajes = mensajesIniciales;
        this.idsMensajes = idsMensajesIniciales;
    }

    private static int validarConversacion(int idConversacion, Usuario participanteUno,
            Usuario participanteDos) {
        if (idConversacion <= 0) {
            throw new IllegalArgumentException(
                    "El identificador de la conversación debe ser mayor que cero.");
        }
        if (participanteUno == null || participanteDos == null) {
            throw new IllegalArgumentException(
                    "Ambos participantes son obligatorios para crear una conversación.");
        }
        if (participanteUno.equals(participanteDos)) {
            throw new IllegalArgumentException(
                    "Una conversación debe realizarse entre dos usuarios distintos.");
        }
        return idConversacion;
    }

    /**
     * Valida y registra un mensaje único en el historial en memoria actualizando el último mensaje.
     *
     * @param mensaje mensaje a registrar (texto, archivo o sistema)
     * @return true si el mensaje fue válido, tenía un ID único y quedó registrado
     */
    public boolean registrarUltimoMensaje(Mensaje mensaje) {
        if (mensaje == null || !mensaje.validarContenido()) {
            return false;
        }
        if (!perteneceAConversacion(mensaje)) {
            return false;
        }
        // Se garantiza unicidad por identificador para evitar historial inconsistente o borrados múltiples.
        if (idsMensajes.contains(mensaje.obtenerIdMensaje())) {
            return false;
        }

        if (Mensaje.ESTADO_PENDIENTE.equals(mensaje.obtenerEstadoEnvio())) {
            mensaje.cambiarEstadoEnvio(Mensaje.ESTADO_ENVIADO);
        }
        idsMensajes.add(mensaje.obtenerIdMensaje());
        mensajes.add(mensaje);
        ultimoMensaje = mensaje;
        return true;
    }

    /**
     * Muestra en consola un resumen de la conversación y su último mensaje.
     */
    public void mostrarResumen() {
        System.out.println(obtenerTextoResumen());
    }

    /**
     * Construye el resumen textual de la conversación.
     *
     * @return resumen legible de participantes y estado del historial
     */
    public String obtenerTextoResumen() {
        String detalleUltimo = ultimoMensaje == null
                ? "Sin mensajes registrados"
                : ultimoMensaje.obtenerResumen();
        return String.format("Conversación #%d (%s y %s) | Mensajes: %d | Último: %s",
                idConversacion,
                participanteUno.obtenerNombreUsuario(),
                participanteDos.obtenerNombreUsuario(),
                mensajes.size(),
                detalleUltimo);
    }

    /**
     * Comprueba si un usuario participa en la conversación.
     *
     * @param usuario usuario a comprobar
     * @return true si el usuario es uno de los dos participantes
     */
    public boolean contieneParticipante(Usuario usuario) {
        if (usuario == null) {
            return false;
        }
        return participanteUno.equals(usuario) || participanteDos.equals(usuario);
    }

    /**
     * Comprueba si la conversación vincula exactamente a los dos usuarios dados, sin importar el orden.
     *
     * @param primero primer usuario
     * @param segundo segundo usuario
     * @return true si ambos coinciden con los participantes de esta conversación
     */
    public boolean tieneMismosParticipantes(Usuario primero, Usuario segundo) {
        if (primero == null || segundo == null || primero.equals(segundo)) {
            return false;
        }
        return contieneParticipante(primero) && contieneParticipante(segundo);
    }

    /**
     * Devuelve una vista inmutable del historial de mensajes en memoria.
     *
     * @return lista inmutable de mensajes en orden cronológico
     */
    public List<Mensaje> obtenerMensajes() {
        return Collections.unmodifiableList(mensajes);
    }

    /**
     * Busca mensajes en memoria cuyo contenido incluya el texto indicado (sin distinguir mayúsculas).
     *
     * @param textoBuscado texto a buscar
     * @return lista de mensajes coincidentes
     */
    public List<Mensaje> buscarMensajesPorTexto(String textoBuscado) {
        if (textoBuscado == null || textoBuscado.isBlank()) {
            return List.of();
        }
        String criterio = textoBuscado.trim().toLowerCase(Locale.ROOT);
        List<Mensaje> resultados = new ArrayList<>();
        for (Mensaje mensaje : mensajes) {
            if (mensaje.obtenerContenido().toLowerCase(Locale.ROOT).contains(criterio)) {
                resultados.add(mensaje);
            }
        }
        return Collections.unmodifiableList(resultados);
    }

    /**
     * Filtra los mensajes enviados por un remitente específico.
     *
     * @param remitente usuario remitente
     * @return lista de mensajes enviados por ese usuario
     */
    public List<Mensaje> buscarMensajesPorRemitente(Usuario remitente) {
        if (remitente == null) {
            return List.of();
        }
        List<Mensaje> resultados = new ArrayList<>();
        for (Mensaje mensaje : mensajes) {
            if (remitente.equals(mensaje.obtenerRemitente())) {
                resultados.add(mensaje);
            }
        }
        return Collections.unmodifiableList(resultados);
    }

    /**
     * Elimina de memoria el mensaje con el identificador indicado y recalcula el último mensaje.
     *
     * @param idMensaje identificador del mensaje a eliminar
     * @return true si existía y fue eliminado
     */
    public boolean eliminarMensaje(int idMensaje) {
        if (!idsMensajes.remove(idMensaje)) {
            return false;
        }
        mensajes.removeIf(m -> m.obtenerIdMensaje() == idMensaje);
        ultimoMensaje = mensajes.isEmpty() ? null : mensajes.get(mensajes.size() - 1);
        return true;
    }

    /**
     * Elimina todos los mensajes almacenados en esta conversación.
     *
     * @return cantidad de mensajes eliminados
     */
    public int limpiarMensajes() {
        int cantidadEliminada = mensajes.size();
        mensajes.clear();
        idsMensajes.clear();
        ultimoMensaje = null;
        return cantidadEliminada;
    }

    public int obtenerIdConversacion() {
        return idConversacion;
    }

    public Usuario obtenerParticipanteUno() {
        return participanteUno;
    }

    public Usuario obtenerParticipanteDos() {
        return participanteDos;
    }

    public Mensaje obtenerUltimoMensaje() {
        return ultimoMensaje;
    }

    public int obtenerCantidadMensajes() {
        return mensajes.size();
    }

    private boolean perteneceAConversacion(Mensaje mensaje) {
        if (mensaje instanceof MensajeSistema) {
            return contieneParticipante(mensaje.obtenerDestinatario());
        }
        return contieneParticipante(mensaje.obtenerRemitente())
                && contieneParticipante(mensaje.obtenerDestinatario());
    }
}
