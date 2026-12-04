package com.wisp.servicio;

import com.wisp.modelo.ArchivoAdjunto;
import com.wisp.modelo.Conversacion;
import com.wisp.modelo.Mensaje;
import com.wisp.modelo.MensajeArchivo;
import com.wisp.modelo.MensajeSistema;
import com.wisp.modelo.Usuario;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Coordina usuarios, conversaciones y envío de mensajes en memoria para Wisp.
 */
public class SistemaMensajeria {

    private final Map<Integer, Usuario> usuariosRegistrados;
    private final Map<Integer, Conversacion> conversaciones;
    private int siguienteIdConversacion;
    private int siguienteIdMensaje;

    private Usuario usuarioActual;
    private Usuario destinatarioActual;
    private Conversacion conversacionActiva;

    /**
     * Crea el coordinador de mensajería con estructuras vacías en memoria.
     */
    public SistemaMensajeria() {
        this.usuariosRegistrados = new LinkedHashMap<>();
        this.conversaciones = new LinkedHashMap<>();
        this.siguienteIdConversacion = 1;
        this.siguienteIdMensaje = 1;
    }

    /**
     * Registra un usuario en memoria siempre que su identificador y nombre no estén duplicados.
     *
     * @param usuario usuario a registrar
     * @return true si el usuario fue registrado; false si ya existe el ID o el nombre
     * @throws IllegalArgumentException si el usuario es nulo
     */
    public boolean registrarUsuario(Usuario usuario) {
        if (usuario == null) {
            throw new IllegalArgumentException("El usuario no puede ser nulo.");
        }
        if (usuariosRegistrados.containsKey(usuario.obtenerIdUsuario())
                || existeNombreEnOtroUsuario(usuario)) {
            return false;
        }
        usuariosRegistrados.put(usuario.obtenerIdUsuario(), usuario);
        return true;
    }

    /**
     * Inicia una sesión local para un usuario, reutilizando su instancia registrada si ya existe,
     * desconectando al usuario activo anterior y marcando al nuevo como Conectado.
     *
     * @param usuario usuario que inicia sesión
     * @throws IllegalArgumentException si el usuario es nulo, su ID tiene otro nombre registrado
     *                                  o su nombre ya pertenece a otro ID
     */
    public void iniciarSesion(Usuario usuario) {
        if (usuario == null) {
            throw new IllegalArgumentException("El usuario para iniciar sesión es obligatorio.");
        }
        Usuario usuarioCanonico = resolverUsuarioRegistrado(usuario);
        // Al cambiar de sesión activa se desconecta al usuario anterior para mantener coherencia.
        if (this.usuarioActual != null && !this.usuarioActual.equals(usuarioCanonico)) {
            this.usuarioActual.cambiarEstadoConexion(Usuario.ESTADO_DESCONECTADO);
        }
        usuarioCanonico.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);
        this.usuarioActual = usuarioCanonico;
        this.destinatarioActual = null;
        this.conversacionActiva = null;
    }

    /**
     * Cierra la sesión del usuario actual de forma segura y actualiza su estado a Desconectado.
     */
    public void cerrarSesion() {
        if (usuarioActual != null) {
            usuarioActual.cambiarEstadoConexion(Usuario.ESTADO_DESCONECTADO);
        }
        this.usuarioActual = null;
        this.destinatarioActual = null;
        this.conversacionActiva = null;
    }

    /**
     * Selecciona un destinatario para la conversación usando su instancia registrada como referencia.
     *
     * @param usuario usuario seleccionado como destinatario
     * @throws IllegalStateException si no hay sesión iniciada
     * @throws IllegalArgumentException si el destinatario es nulo, coincide con el usuario actual,
     *                                  su ID tiene otro nombre registrado o su nombre ya pertenece a otro ID
     */
    public void seleccionarDestinatario(Usuario usuario) {
        if (usuarioActual == null) {
            throw new IllegalStateException(
                    "Debe iniciar sesión antes de seleccionar un destinatario.");
        }
        if (usuario == null) {
            throw new IllegalArgumentException("El destinatario es obligatorio.");
        }
        if (usuario.equals(usuarioActual)) {
            throw new IllegalArgumentException(
                    "El destinatario debe ser diferente al usuario actual.");
        }

        Usuario destinatarioCanonico = resolverUsuarioRegistrado(usuario);
        this.destinatarioActual = destinatarioCanonico;
        if (conversacionActiva != null
                && !conversacionActiva.tieneMismosParticipantes(usuarioActual, destinatarioActual)) {
            this.conversacionActiva = null;
        }
    }

    /**
     * Crea o reutiliza en memoria la conversación activa entre el usuario actual y el destinatario.
     *
     * @throws IllegalStateException si falta iniciar sesión o seleccionar un destinatario
     */
    public void crearConversacion() {
        if (usuarioActual == null || destinatarioActual == null) {
            throw new IllegalStateException(
                    "Se requiere un usuario actual y un destinatario para crear una conversación.");
        }

        Conversacion existente = buscarConversacionEntre(usuarioActual, destinatarioActual);
        if (existente != null) {
            this.conversacionActiva = existente;
            return;
        }

        Conversacion nueva = new Conversacion(
                siguienteIdConversacion++, usuarioActual, destinatarioActual);
        conversaciones.put(nueva.obtenerIdConversacion(), nueva);
        this.conversacionActiva = nueva;
    }

    /**
     * Envía un mensaje de texto dentro de la conversación activa validando contenido y disponibilidad.
     *
     * @param contenido texto del mensaje
     * @return true si el mensaje se validó y registró en memoria
     */
    public boolean enviarMensaje(String contenido) {
        if (!puedeEnviarEntreParticipantes()) {
            return false;
        }

        Mensaje mensaje = new Mensaje(
                siguienteIdMensaje++, usuarioActual, destinatarioActual, contenido, null);
        return conversacionActiva.registrarUltimoMensaje(mensaje);
    }

    /**
     * Envía un mensaje con archivo adjunto dentro de la conversación activa.
     *
     * @param contenido descripción opcional del archivo
     * @param archivoAdjunto archivo adjunto validable
     * @return true si el mensaje con archivo fue válido y quedó registrado
     */
    public boolean enviarMensajeArchivo(String contenido, ArchivoAdjunto archivoAdjunto) {
        if (!puedeEnviarEntreParticipantes() || archivoAdjunto == null) {
            return false;
        }
        if (!usuarioActual.equals(archivoAdjunto.obtenerRemitente())
                || !destinatarioActual.equals(archivoAdjunto.obtenerDestinatario())) {
            return false;
        }

        MensajeArchivo mensajeArchivo = new MensajeArchivo(
                siguienteIdMensaje++, usuarioActual, destinatarioActual,
                contenido, null, archivoAdjunto);
        return conversacionActiva.registrarUltimoMensaje(mensajeArchivo);
    }

    /**
     * Registra un aviso del sistema en la conversación activa dirigido al destinatario actual.
     *
     * @param contenido texto del aviso
     * @return true si el aviso se registró correctamente
     */
    public boolean enviarAvisoSistema(String contenido) {
        if (conversacionActiva == null || destinatarioActual == null) {
            return false;
        }

        MensajeSistema aviso = new MensajeSistema(
                siguienteIdMensaje++, destinatarioActual, contenido, null);
        return conversacionActiva.registrarUltimoMensaje(aviso);
    }

    /**
     * Busca un usuario registrado por su identificador.
     *
     * @param idUsuario identificador a buscar
     * @return usuario encontrado o null si no existe
     */
    public Usuario buscarUsuarioPorId(int idUsuario) {
        return usuariosRegistrados.get(idUsuario);
    }

    /**
     * Devuelve todos los usuarios registrados en memoria.
     *
     * @return lista inmutable de usuarios
     */
    public List<Usuario> obtenerUsuariosRegistrados() {
        return Collections.unmodifiableList(new ArrayList<>(usuariosRegistrados.values()));
    }

    /**
     * Devuelve los usuarios registrados cuyo estado actual es Conectado.
     *
     * @return lista inmutable de usuarios conectados
     */
    public List<Usuario> obtenerUsuariosConectados() {
        List<Usuario> conectados = new ArrayList<>();
        for (Usuario usuario : usuariosRegistrados.values()) {
            if (usuario.estaConectado()) {
                conectados.add(usuario);
            }
        }
        return Collections.unmodifiableList(conectados);
    }

    /**
     * Busca una conversación existente entre dos usuarios sin importar el orden.
     *
     * @param primero primer usuario
     * @param segundo segundo usuario
     * @return conversación encontrada o null si aún no existe
     */
    public Conversacion buscarConversacionEntre(Usuario primero, Usuario segundo) {
        for (Conversacion conversacion : conversaciones.values()) {
            if (conversacion.tieneMismosParticipantes(primero, segundo)) {
                return conversacion;
            }
        }
        return null;
    }

    /**
     * Devuelve todas las conversaciones creadas en memoria.
     *
     * @return lista inmutable de conversaciones
     */
    public List<Conversacion> obtenerConversaciones() {
        return Collections.unmodifiableList(new ArrayList<>(conversaciones.values()));
    }

    /**
     * Devuelve el historial completo de mensajes de la conversación activa.
     *
     * @return lista inmutable de mensajes o lista vacía si no hay conversación activa
     */
    public List<Mensaje> obtenerMensajesConversacionActiva() {
        if (conversacionActiva == null) {
            return List.of();
        }
        return conversacionActiva.obtenerMensajes();
    }

    /**
     * Busca mensajes por texto dentro de la conversación activa.
     *
     * @param textoBuscado texto a buscar
     * @return lista inmutable de coincidencias
     */
    public List<Mensaje> buscarMensajesEnConversacionActiva(String textoBuscado) {
        if (conversacionActiva == null) {
            return List.of();
        }
        return conversacionActiva.buscarMensajesPorTexto(textoBuscado);
    }

    /**
     * Elimina un mensaje por identificador en la conversación activa.
     *
     * @param idMensaje identificador del mensaje
     * @return true si el mensaje existía y se eliminó
     */
    public boolean eliminarMensajeDeConversacionActiva(int idMensaje) {
        if (conversacionActiva == null) {
            return false;
        }
        return conversacionActiva.eliminarMensaje(idMensaje);
    }

    /**
     * Limpia todos los mensajes de la conversación activa.
     *
     * @return cantidad de mensajes eliminados
     */
    public int limpiarMensajesConversacionActiva() {
        if (conversacionActiva == null) {
            return 0;
        }
        return conversacionActiva.limpiarMensajes();
    }

    public Usuario obtenerUsuarioActual() {
        return usuarioActual;
    }

    public Usuario obtenerDestinatarioActual() {
        return destinatarioActual;
    }

    public Conversacion obtenerConversacionActiva() {
        return conversacionActiva;
    }

    private boolean puedeEnviarEntreParticipantes() {
        if (usuarioActual == null || destinatarioActual == null || conversacionActiva == null) {
            return false;
        }
        // Ambos usuarios deben estar conectados para garantizar entrega inmediata en memoria.
        return usuarioActual.estaConectado() && destinatarioActual.estaConectado();
    }

    private Usuario resolverUsuarioRegistrado(Usuario candidato) {
        Usuario existente = usuariosRegistrados.get(candidato.obtenerIdUsuario());
        if (existente != null) {
            // Se impide reutilizar un ID registrado con un nombre distinto para evitar identidades duplicadas.
            if (!existente.obtenerNombreUsuario().equalsIgnoreCase(candidato.obtenerNombreUsuario())) {
                throw new IllegalArgumentException(
                        "El identificador " + candidato.obtenerIdUsuario()
                                + " ya pertenece al usuario '" + existente.obtenerNombreUsuario() + "'.");
            }
            return existente;
        }
        if (existeNombreEnOtroUsuario(candidato)) {
            throw new IllegalArgumentException(
                    "El nombre de usuario '" + candidato.obtenerNombreUsuario()
                            + "' ya está siendo utilizado por otro usuario.");
        }
        usuariosRegistrados.put(candidato.obtenerIdUsuario(), candidato);
        return candidato;
    }

    private boolean existeNombreEnOtroUsuario(Usuario candidato) {
        for (Usuario existente : usuariosRegistrados.values()) {
            if (existente.obtenerIdUsuario() != candidato.obtenerIdUsuario()
                    && existente.obtenerNombreUsuario()
                            .equalsIgnoreCase(candidato.obtenerNombreUsuario())) {
                return true;
            }
        }
        return false;
    }
}
