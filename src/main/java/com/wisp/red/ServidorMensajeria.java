package com.wisp.red;

import com.wisp.modelo.Mensaje;
import com.wisp.servicio.SistemaMensajeria;
import com.wisp.modelo.Usuario;
import com.wisp.repositorio.dto.MensajeDTO;
import com.wisp.repositorio.dto.UsuarioDTO;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

/**
 * Servidor WebSocket de Wisp Messenger con soporte de autenticación, presencia,
 * acuses de recibo de entrega (ACK) e historial persistente en SQLite.
 */
public class ServidorMensajeria extends WebSocketServer {

    private static final int PUERTO_MINIMO = 1;
    private static final int PUERTO_MAXIMO = 65535;
    private static final int MAX_LONGITUD_MENSAJE = 1000;
    private static final int MAX_FALLOS_AUTH = 5;

    private final String direccionServidor;
    private final int puerto;
    private final boolean exigirAutenticacion;

    private final SistemaMensajeria servicio = new SistemaMensajeria();

    private final Map<WebSocket, Integer> usuariosPorConexion = new ConcurrentHashMap<>();
    private final Map<Integer, WebSocket> conexionesPorUsuario = new ConcurrentHashMap<>();
    private final Map<Integer, Usuario> usuariosRegistrados = new ConcurrentHashMap<>();
    private final Map<WebSocket, String> tokensPorConexion = new ConcurrentHashMap<>();
    private final Map<WebSocket, AtomicInteger> fallosAuthPorConexion = new ConcurrentHashMap<>();
    private final CountDownLatch inicioLatch = new CountDownLatch(1);
    private volatile String errorInicio;
    private volatile String origenPermitido;

    public void configurarOrigen(String origen) {
        this.origenPermitido = origen;
    }

    @Override
    public org.java_websocket.handshake.ServerHandshakeBuilder onWebsocketHandshakeReceivedAsServer(
            WebSocket conexion, org.java_websocket.drafts.Draft draft, ClientHandshake peticion)
            throws org.java_websocket.exceptions.InvalidDataException {
        String permitido = this.origenPermitido;
        if (permitido != null
                && peticion.hasFieldValue("Origin")
                && !peticion.getFieldValue("Origin").equals(permitido)) {
            throw new org.java_websocket.exceptions.InvalidDataException(1008, "Origen no permitido.");
        }
        return super.onWebsocketHandshakeReceivedAsServer(conexion, draft, peticion);
    }

    @Override
    public void onMessage(WebSocket conexion, ByteBuffer datos) {
        enviarError(conexion, "BAD_REQUEST", "Solo se admite el protocolo de texto.");
    }

    /**
     * Crea un servidor de mensajería determinando automáticamente si se exige autenticación
     * en función de la dirección de enlace y de {@code WISP_REQUIRE_AUTH}.
     *
     * @param direccionServidor host o IP de enlace
     * @param puerto puerto TCP en el rango 1..65535
     */
    public ServidorMensajeria(String direccionServidor, int puerto) {
        this(
                validarYCrearSocketAddress(direccionServidor, puerto),
                direccionServidor,
                puerto,
                calcularExigirAutenticacion(direccionServidor));
    }

    /**
     * Crea un servidor de mensajería especificando explícitamente la política de autenticación.
     *
     * @param direccionServidor host o IP de enlace
     * @param puerto puerto TCP en el rango 1..65535
     * @param exigirAutenticacion true para exigir credenciales verificadas en LOGIN
     */
    public ServidorMensajeria(
            String direccionServidor,
            int puerto,
            boolean exigirAutenticacion) {
        this(
                validarYCrearSocketAddress(direccionServidor, puerto),
                direccionServidor,
                puerto,
                exigirAutenticacion);
    }

    private ServidorMensajeria(
            InetSocketAddress direccionEnlace,
            String direccionServidor,
            int puerto,
            boolean exigirAutenticacion) {
        super(direccionEnlace, 2, List.of(new org.java_websocket.drafts.Draft_6455(List.of(), 8192)));
        this.direccionServidor = direccionServidor;
        this.puerto = puerto;
        this.exigirAutenticacion = true;
        setReuseAddr(true);
    }

    private static InetSocketAddress validarYCrearSocketAddress(String direccion, int puerto) {
        if (direccion == null || direccion.isBlank()) {
            throw new IllegalArgumentException("La dirección del servidor no puede estar vacía.");
        }
        if (puerto < PUERTO_MINIMO || puerto > PUERTO_MAXIMO) {
            throw new IllegalArgumentException(
                    "El puerto debe estar entre " + PUERTO_MINIMO + " y " + PUERTO_MAXIMO + ".");
        }
        if (!"127.0.0.1".equals(direccion.trim()) && !"localhost".equals(direccion.trim())) {
            throw new IllegalArgumentException("WISP solo admite 127.0.0.1.");
        }
        return new InetSocketAddress("127.0.0.1", puerto);
    }

    private static boolean calcularExigirAutenticacion(String direccion) {
        return true;
    }

    /**
     * Determina si una dirección corresponde exclusivamente a la interfaz loopback local.
     *
     * @param direccion host o literal IP
     * @return true si es loopback (localhost, 127.x.x.x, ::1)
     */
    public static boolean esDireccionLoopback(String direccion) {
        if (direccion == null || direccion.isBlank()) {
            return false;
        }
        String limpia = direccion.trim();
        if ("localhost".equalsIgnoreCase(limpia)
                || "127.0.0.1".equals(limpia)
                || "::1".equals(limpia)
                || "[::1]".equals(limpia)
                || limpia.startsWith("127.")) {
            return true;
        }
        if ("0.0.0.0".equals(limpia) || "::".equals(limpia) || "[::]".equals(limpia)) {
            return false;
        }
        try {
            return InetAddress.getByName(limpia).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }

    /**
     * Inicia el hilo selector WebSocket y aguarda brevemente su apertura efectiva.
     */
    public void iniciarServidor() {
        start();
        try {
            if (!inicioLatch.await(10, TimeUnit.SECONDS) || errorInicio != null) {
                detenerServidor();
                throw new IllegalStateException("No se inició WebSocket en "
                        + getAddress() + ": " + errorInicio + ". Comprueba el puerto y el registro.");
            }
        } catch (InterruptedException e) {
            detenerServidor();
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Inicio WebSocket interrumpido.", e);
        }
    }

    /**
     * Detiene ordenadamente el servidor WebSocket cerrando las conexiones activas.
     */
    public void detenerServidor() {
        try {
            stop(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Devuelve el puerto TCP en el que escucha el servidor.
     *
     * @return puerto de escucha
     */
    public int obtenerPuertoEscucha() {
        int puertoActual = getPort();
        return puertoActual > 0 ? puertoActual : puerto;
    }

    /**
     * Indica si el servidor exige autenticación mediante clave.
     *
     * @return true si requiere autenticación
     */
    public boolean exigeAutenticacion() {
        return exigirAutenticacion;
    }

    /**
     * Registra o actualiza un usuario en el mapa de presencia en memoria.
     *
     * @param usuario instancia de dominio del usuario
     */
    public void registrarUsuario(Usuario usuario) {
        if (usuario == null) {
            throw new IllegalArgumentException("El usuario no puede ser nulo.");
        }
        usuariosRegistrados.put(usuario.obtenerIdUsuario(), usuario);
    }

    /**
     * Envía una trama {@code MESSAGE} al destinatario si tiene una sesión WebSocket abierta.
     *
     * @param mensaje mensaje de dominio a transmitir
     */
    public void reenviarMensaje(Mensaje mensaje) {
        if (mensaje == null) {
            throw new IllegalArgumentException("El mensaje no puede ser nulo.");
        }
        int destinatarioId = mensaje.obtenerDestinatario().obtenerIdUsuario();
        WebSocket conexionDest = conexionesPorUsuario.get(destinatarioId);
        if (conexionDest == null || !conexionDest.isOpen()) {
            return;
        }
        try {
            if (exigirSesionActiva(conexionDest) == null) {
                return;
            }
        } catch (SQLException e) {
            System.err.println("No se pudo validar la sesión destinataria: " + e.getMessage());
            return;
        }
        String estadoProtocolo = normalizarEstadoProtocolo(mensaje.obtenerEstadoEnvio());
        enviarSeguro(conexionDest,
                "MESSAGE|"
                        + mensaje.obtenerIdMensaje() + "|"
                        + mensaje.obtenerRemitente().obtenerIdUsuario() + "|"
                        + codificar(mensaje.obtenerRemitente().obtenerNombreUsuario()) + "|"
                        + codificar(mensaje.obtenerContenido()) + "|"
                        + mensaje.obtenerFechaHora() + "|"
                        + estadoProtocolo);
    }

    @Override
    public void onOpen(WebSocket conexion, ClientHandshake handshake) {
        String modo = exigirAutenticacion ? "AUTH_REQUIRED" : "LOCAL_DEV";
        enviarSeguro(conexion, "CONNECTED|" + modo);
    }

    @Override
    public void onMessage(WebSocket conexion, String trama) {
        if (trama == null || trama.isBlank() || trama.length() > 8192) {
            enviarError(conexion, "BAD_REQUEST", "La solicitud no puede estar vacía.");
            return;
        }

        String[] partes = trama.split("\\|", -1);
        try {
            switch (partes[0]) {
                case "REGISTER" -> procesarRegistro(conexion, partes);
                case "LOGIN" -> procesarLogin(conexion, partes);
                case "RESUME" -> procesarResume(conexion, partes);
                case "LOGOUT" -> procesarLogout(conexion, partes);
                case "USERS" -> procesarUsuarios(conexion, partes);
                case "SEND" -> procesarEnvio(conexion, partes);
                case "ACK_DELIVERED" -> procesarAckEntregado(conexion, partes);
                case "HISTORY" -> procesarHistorial(conexion, partes);
                default -> enviarError(conexion, "BAD_REQUEST", "Comando desconocido.");
            }
        } catch (SQLException e) {
            System.err.println("Error de persistencia WebSocket: " + e.getMessage());
            enviarError(conexion, "INTERNAL_ERROR", "Error interno al procesar la solicitud.");
        } catch (RuntimeException e) {
            enviarError(conexion, "BAD_REQUEST", "Solicitud con formato inválido.");
        }
    }

    @Override
    public void onClose(WebSocket conexion, int codigo, String razon, boolean remoto) {
        fallosAuthPorConexion.remove(conexion);
        tokensPorConexion.remove(conexion);
        Integer idUsuario = usuariosPorConexion.remove(conexion);
        if (idUsuario != null && conexionesPorUsuario.remove(idUsuario, conexion)) {
            String nombre = actualizarPresenciaDesconectado(idUsuario);
            if (nombre != null) {
                difundirEstadoUsuario(idUsuario, nombre, "Desconectado", conexion);
            }
        }
    }

    @Override
    public void onError(WebSocket conexion, Exception error) {
        if (conexion == null) {
            errorInicio = String.valueOf(error);
            inicioLatch.countDown();
        }
        System.err.println("Evento de error en WebSocket: "
                + (error == null ? "desconocido" : error.toString()));
    }

    @Override
    public void onStart() {
        inicioLatch.countDown();
    }

    private void procesarRegistro(WebSocket conexion, String[] partes) throws SQLException {
        if (partes.length != 3 || usuariosPorConexion.containsKey(conexion)) {
            enviarError(conexion, "BAD_REQUEST", "Formato o estado de registro incorrecto.");
            return;
        }
        char[] clave = decodificarClaveB64(partes[2]).orElse(null);
        try {
            String nombre = decodificarTextoEstricto(partes[1]).orElse("");
            UsuarioDTO usuario = servicio.registrar(nombre, clave);
            String token = servicio.crearSesion(usuario.idUsuario());
            vincularSesionActiva(conexion, usuario);
            tokensPorConexion.put(conexion, token);
            completarAutenticacionExitosa(conexion, usuario, token);
        } catch (IllegalArgumentException e) {
            enviarError(conexion, "INVALID_REGISTRATION", e.getMessage());
        } catch (SQLException e) {
            if (e.getErrorCode() == 19) {
                enviarError(conexion, "USERNAME_TAKEN", "Ese nombre ya está registrado.");
            } else {
                throw e;
            }
        } finally {
            if (clave != null) {
                Arrays.fill(clave, '\0');
            }
        }
    }

    private void procesarLogin(WebSocket conexion, String[] partes) throws SQLException {
        if (partes.length != 2 && partes.length != 3) {
            enviarError(conexion, "BAD_REQUEST", "Formato LOGIN incorrecto.");
            return;
        }
        AtomicInteger contadorFallos = fallosAuthPorConexion.computeIfAbsent(
                conexion, k -> new AtomicInteger(0));
        if (contadorFallos.get() >= MAX_FALLOS_AUTH) {
            enviarLimiteTasaYCerrar(conexion);
            return;
        }

        Optional<UsuarioDTO> usuarioOpt = resolverUsuarioLogin(partes[1]);
        if (usuarioOpt.isEmpty()) {
            registrarFalloAutenticacion(conexion, contadorFallos, "AUTH_INVALID", "Credenciales inválidas.");
            return;
        }
        UsuarioDTO datos = usuarioOpt.get();
        int idUsuario = datos.idUsuario();

        char[] clave = null;
        try {
            if (partes.length == 3 && !partes[2].isEmpty()) {
                Optional<char[]> claveDecodificada = decodificarClaveB64(partes[2]);
                if (claveDecodificada.isEmpty()) {
                    registrarFalloAutenticacion(
                            conexion, contadorFallos, "AUTH_INVALID", "Credenciales inválidas.");
                    return;
                }
                clave = claveDecodificada.get();
            }

            boolean tieneClave = servicio.tieneClaveConfigurada(idUsuario);
            boolean claveEnviada = clave != null && clave.length > 0;

            if (exigirAutenticacion || tieneClave) {
                if (!claveEnviada) {
                    registrarFalloAutenticacion(
                            conexion,
                            contadorFallos,
                            "AUTH_REQUIRED",
                            "Se requiere clave de acceso.");
                    return;
                }
                if (!servicio.verificarCredenciales(idUsuario, clave)) {
                    registrarFalloAutenticacion(
                            conexion,
                            contadorFallos,
                            "AUTH_INVALID",
                            "Credenciales inválidas.");
                    return;
                }
            }
        } finally {
            if (clave != null) {
                Arrays.fill(clave, '\0');
            }
        }

        fallosAuthPorConexion.remove(conexion);
        String tokenAnterior = tokensPorConexion.remove(conexion);
        if (tokenAnterior != null) {
            servicio.cerrarSesion(tokenAnterior);
        }
        vincularSesionActiva(conexion, datos);
        String tokenSesion = servicio.crearSesion(idUsuario);
        tokensPorConexion.put(conexion, tokenSesion);

        completarAutenticacionExitosa(conexion, datos, tokenSesion);
    }

    private void procesarResume(WebSocket conexion, String[] partes) throws SQLException {
        if (partes.length != 2 || partes[1].isBlank()) {
            enviarError(conexion, "BAD_REQUEST", "Formato RESUME incorrecto.");
            return;
        }
        String token = partes[1].trim();
        Optional<UsuarioDTO> usuarioOpt = servicio.reanudar(token);
        if (usuarioOpt.isEmpty()) {
            enviarError(conexion, "SESSION_EXPIRED", "La sesión expiró. Inicia sesión de nuevo.");
            return;
        }
        UsuarioDTO datos = usuarioOpt.get();
        fallosAuthPorConexion.remove(conexion);
        String tokenAnterior = tokensPorConexion.remove(conexion);
        if (tokenAnterior != null && !tokenAnterior.equals(token)) {
            servicio.cerrarSesion(tokenAnterior);
        }
        vincularSesionActiva(conexion, datos);
        tokensPorConexion.put(conexion, token);
        completarAutenticacionExitosa(conexion, datos, token);
    }

    private void procesarLogout(WebSocket conexion, String[] partes) throws SQLException {
        if (partes.length != 1) {
            enviarError(conexion, "BAD_REQUEST", "Formato LOGOUT incorrecto.");
            return;
        }
        Integer idUsuario = usuariosPorConexion.remove(conexion);
        if (idUsuario != null) {
            String token = tokensPorConexion.remove(conexion);
            if (token != null) {
                servicio.cerrarSesion(token);
            }
            boolean eraActiva = conexionesPorUsuario.remove(idUsuario, conexion);
            String nombre = actualizarPresenciaDesconectado(idUsuario);
            if (nombre == null) {
                nombre = servicio.buscarPorId(idUsuario)
                        .map(UsuarioDTO::nombreUsuario)
                        .orElse(null);
            }
            enviarSeguro(conexion, "LOGOUT_OK");
            if (eraActiva && nombre != null) {
                difundirEstadoUsuario(idUsuario, nombre, "Desconectado", conexion);
            }
        } else {
            enviarSeguro(conexion, "LOGOUT_OK");
        }
    }

    private Integer exigirSesionActiva(WebSocket conexion) throws SQLException {
        Integer idUsuario = usuariosPorConexion.get(conexion);
        if (idUsuario == null) {
            enviarError(conexion, "AUTH_REQUIRED", "Debes iniciar sesión primero.");
            return null;
        }
        String token = tokensPorConexion.get(conexion);
        if (token == null || servicio.reanudar(token).isEmpty()) {
            usuariosPorConexion.remove(conexion);
            tokensPorConexion.remove(conexion);
            if (conexionesPorUsuario.remove(idUsuario, conexion)) {
                String nombre = actualizarPresenciaDesconectado(idUsuario);
                if (nombre != null) {
                    difundirEstadoUsuario(idUsuario, nombre, "Desconectado", conexion);
                }
            }
            enviarError(conexion, "SESSION_EXPIRED", "La sesión expiró. Inicia sesión de nuevo.");
            return null;
        }
        return idUsuario;
    }

    private void procesarUsuarios(WebSocket conexion, String[] partes) throws SQLException {
        if (partes.length != 1) {
            enviarError(conexion, "BAD_REQUEST", "Formato USERS incorrecto.");
            return;
        }
        if (exigirSesionActiva(conexion) == null) {
            return;
        }
        enviarSeguro(conexion, construirTramaUsuarios());
    }

    private void procesarEnvio(WebSocket conexion, String[] partes) throws SQLException {
        Integer remitenteId = exigirSesionActiva(conexion);
        if (remitenteId == null) {
            return;
        }
        if (partes.length != 4) {
            enviarError(conexion, "INVALID_MESSAGE", "Formato SEND incorrecto.");
            return;
        }

        int destinatarioId;
        try {
            destinatarioId = Integer.parseInt(partes[1].trim());
        } catch (NumberFormatException e) {
            enviarError(conexion, "USER_NOT_FOUND", "El usuario indicado no existe.");
            return;
        }
        if (destinatarioId <= 0) {
            enviarError(conexion, "USER_NOT_FOUND", "El usuario indicado no existe.");
            return;
        }
        if (destinatarioId == remitenteId) {
            enviarError(conexion, "SELF_MESSAGE", "No puedes enviarte mensajes a ti mismo.");
            return;
        }

        String clientTempId = partes[3].trim();
        Optional<UsuarioDTO> destinatarioOpt = servicio.buscarPorId(destinatarioId);
        if (destinatarioOpt.isEmpty()) {
            enviarError(conexion, "USER_NOT_FOUND", "El usuario indicado no existe.");
            return;
        }

        Optional<String> contenidoOpt = decodificarTextoEstricto(partes[2]);
        if (contenidoOpt.isEmpty()) {
            enviarError(conexion, "INVALID_MESSAGE", "El contenido del mensaje no es válido.");
            return;
        }
        String contenidoLimpio = contenidoOpt.get().trim();
        if (contenidoLimpio.isEmpty() || contenidoLimpio.length() > MAX_LONGITUD_MENSAJE) {
            enviarError(
                    conexion,
                    "INVALID_MESSAGE",
                    "El mensaje debe contener entre 1 y 1000 caracteres.");
            return;
        }

        Optional<UsuarioDTO> remitenteOpt = servicio.buscarPorId(remitenteId);
        if (remitenteOpt.isEmpty()) {
            enviarError(conexion, "USER_NOT_FOUND", "El usuario emisor no existe.");
            return;
        }

        UsuarioDTO remitenteDTO = remitenteOpt.get();
        UsuarioDTO destinatarioDTO = destinatarioOpt.get();
        // La identidad procede exclusivamente de la conexión autenticada.
        if (clientTempId.isEmpty()) {
            enviarError(conexion, "INVALID_MESSAGE", "SEND requiere identificador de solicitud.");
            return;
        }
        com.wisp.repositorio.dto.ResultadoEnvio resultado;
        try {
            resultado = servicio.enviar(remitenteId, destinatarioId, contenidoLimpio, clientTempId);
        } catch (IllegalArgumentException e) {
            enviarError(conexion, "INVALID_MESSAGE", e.getMessage());
            return;
        }
        MensajeDTO guardado = resultado.mensaje();
        enviarConfirmacionEnvio(conexion, guardado, clientTempId);
        if (!resultado.nuevo()) {
            return;
        }

        Usuario remitente = usuariosRegistrados.computeIfAbsent(
                remitenteId,
                id -> new Usuario(id, remitenteDTO.nombreUsuario()));
        Usuario destinatario = new Usuario(
                destinatarioDTO.idUsuario(),
                destinatarioDTO.nombreUsuario());
        Mensaje mensajeDominio = new Mensaje(
                guardado.idMensaje(),
                remitente,
                destinatario,
                guardado.contenido(),
                guardado.fechaHora());
        mensajeDominio.cambiarEstadoEnvio(Mensaje.ESTADO_ENVIADO);
        reenviarMensaje(mensajeDominio);
    }

    private void procesarAckEntregado(WebSocket conexion, String[] partes) throws SQLException {
        Integer usuarioAutenticadoId = exigirSesionActiva(conexion);
        if (usuarioAutenticadoId == null) {
            return;
        }
        if (partes.length != 2) {
            enviarError(conexion, "BAD_REQUEST", "Formato ACK_DELIVERED incorrecto.");
            return;
        }
        int idMensaje;
        try {
            idMensaje = Integer.parseInt(partes[1].trim());
        } catch (NumberFormatException e) {
            enviarError(conexion, "BAD_REQUEST", "Identificador de mensaje inválido.");
            return;
        }
        Optional<MensajeDTO> mensajeOpt = servicio.buscarMensaje(idMensaje);
        if (mensajeOpt.isEmpty()) {
            enviarError(conexion, "MESSAGE_NOT_FOUND", "El mensaje indicado no existe.");
            return;
        }
        MensajeDTO mensaje = mensajeOpt.get();
        if (mensaje.destinatarioId() != usuarioAutenticadoId) {
            enviarError(conexion, "FORBIDDEN", "No autorizado para confirmar este mensaje.");
            return;
        }

        if ("ENVIADO".equals(mensaje.estadoEnvio()) || "PENDIENTE".equals(mensaje.estadoEnvio())) {
            servicio.confirmarEntrega(usuarioAutenticadoId, idMensaje);
            enviarSeguro(conexion, "MESSAGE_STATUS|" + idMensaje + "|ENTREGADO");
            WebSocket conexionRemitente = conexionesPorUsuario.get(mensaje.remitenteId());
            if (conexionRemitente != null && conexionRemitente.isOpen()) {
                enviarSeguro(conexionRemitente, "MESSAGE_STATUS|" + idMensaje + "|ENTREGADO");
            }
        }
    }

    private void procesarHistorial(WebSocket conexion, String[] partes) throws SQLException {
        Integer usuarioId = exigirSesionActiva(conexion);
        if (usuarioId == null) {
            return;
        }
        if (partes.length != 2) {
            enviarError(conexion, "BAD_REQUEST", "Formato HISTORY incorrecto.");
            return;
        }
        int otroUsuarioId;
        try {
            otroUsuarioId = Integer.parseInt(partes[1].trim());
        } catch (NumberFormatException e) {
            enviarError(conexion, "USER_NOT_FOUND", "El usuario indicado no existe.");
            return;
        }
        if (otroUsuarioId <= 0 || servicio.buscarPorId(otroUsuarioId).isEmpty()) {
            enviarError(conexion, "USER_NOT_FOUND", "El usuario indicado no existe.");
            return;
        }

        List<MensajeDTO> mensajes = servicio.historial(usuarioId, otroUsuarioId);
        int idConv = mensajes.isEmpty() ? 0 : mensajes.getFirst().idConversacion();
        if (mensajes.isEmpty()) {
            enviarSeguro(conexion, "HISTORY_EMPTY|" + otroUsuarioId);
            return;
        }

        enviarSeguro(conexion, "HISTORY_START|" + idConv + "|" + otroUsuarioId);
        for (MensajeDTO m : mensajes) {
            enviarSeguro(conexion,
                    "HISTORY_ITEM|"
                            + m.idMensaje() + "|"
                            + m.remitenteId() + "|"
                            + m.destinatarioId() + "|"
                            + codificar(m.contenido()) + "|"
                            + m.fechaHora() + "|"
                            + m.estadoEnvio());
        }
        enviarSeguro(conexion, "HISTORY_END|" + idConv + "|" + otroUsuarioId);
    }

    private void vincularSesionActiva(WebSocket conexion, UsuarioDTO datos) throws SQLException {
        int idUsuario = datos.idUsuario();
        Integer usuarioPrevioEnSocket = usuariosPorConexion.remove(conexion);
        if (usuarioPrevioEnSocket != null
                && usuarioPrevioEnSocket != idUsuario
                && conexionesPorUsuario.remove(usuarioPrevioEnSocket, conexion)) {
            String nombrePrevio = actualizarPresenciaDesconectado(usuarioPrevioEnSocket);
            if (nombrePrevio != null) {
                difundirEstadoUsuario(usuarioPrevioEnSocket, nombrePrevio, "Desconectado", conexion);
            }
        }

        WebSocket conexionPrevia = conexionesPorUsuario.put(idUsuario, conexion);
        if (conexionPrevia != null && conexionPrevia != conexion) {
            usuariosPorConexion.remove(conexionPrevia);
            tokensPorConexion.remove(conexionPrevia);
            fallosAuthPorConexion.remove(conexionPrevia);
            if (conexionPrevia.isOpen()) {
                conexionPrevia.close(4001, "Sesión iniciada en otra conexión.");
            }
        }
        usuariosPorConexion.put(conexion, idUsuario);

        Usuario usuario = new Usuario(datos.idUsuario(), datos.nombreUsuario());
        usuario.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);
        registrarUsuario(usuario);
        servicio.registrarAcceso(idUsuario);
    }

    private void completarAutenticacionExitosa(
            WebSocket conexion,
            UsuarioDTO datos,
            String tokenSesion) throws SQLException {
        enviarSeguro(conexion,
                "LOGIN_OK|"
                        + datos.idUsuario() + "|"
                        + codificar(datos.nombreUsuario()) + "|"
                        + tokenSesion);
        enviarSeguro(conexion, construirTramaUsuarios());
        difundirEstadoUsuario(datos.idUsuario(), datos.nombreUsuario(), "Conectado", conexion);
        for (UsuarioDTO contacto : servicio.listarUsuarios()) {
            if (contacto.idUsuario() != datos.idUsuario()) {
                procesarHistorial(conexion, new String[]{"HISTORY", String.valueOf(contacto.idUsuario())});
            }
        }
    }

    private String construirTramaUsuarios() throws SQLException {
        List<UsuarioDTO> todos = servicio.listarUsuarios();
        List<String> entradas = new ArrayList<>(todos.size());
        for (UsuarioDTO u : todos) {
            WebSocket activa = conexionesPorUsuario.get(u.idUsuario());
            String estado = activa != null && activa.isOpen() ? "Conectado" : "Desconectado";
            entradas.add(u.idUsuario() + "," + codificar(u.nombreUsuario()) + "," + estado);
        }
        return "USERS_LIST|" + String.join(";", entradas);
    }

    private void difundirEstadoUsuario(
            int idUsuario,
            String nombreUsuario,
            String estado,
            WebSocket excluir) {
        String trama = "USER_STATUS|" + idUsuario + "|" + codificar(nombreUsuario) + "|" + estado;
        for (WebSocket destinatario : usuariosPorConexion.keySet()) {
            if (destinatario != excluir && destinatario.isOpen()) {
                enviarSeguro(destinatario, trama);
            }
        }
    }

    private String actualizarPresenciaDesconectado(int idUsuario) {
        Usuario registrado = usuariosRegistrados.get(idUsuario);
        if (registrado != null) {
            registrado.cambiarEstadoConexion(Usuario.ESTADO_DESCONECTADO);
            return registrado.obtenerNombreUsuario();
        }
        return null;
    }

    private void registrarFalloAutenticacion(
            WebSocket conexion,
            AtomicInteger contadorFallos,
            String codigoError,
            String detalle) {
        int fallos = contadorFallos.incrementAndGet();
        if (fallos >= MAX_FALLOS_AUTH) {
            enviarLimiteTasaYCerrar(conexion);
        } else {
            enviarError(conexion, codigoError, detalle);
        }
    }

    private void enviarLimiteTasaYCerrar(WebSocket conexion) {
        enviarError(conexion, "RATE_LIMIT", "Demasiados intentos fallidos de autenticación.");
        if (conexion != null && conexion.isOpen()) {
            conexion.close(1008, "Límite de intentos excedido.");
        }
    }

    private void enviarConfirmacionEnvio(
            WebSocket conexion,
            MensajeDTO mensaje,
            String clientTempId) {
        enviarSeguro(conexion,
                "SENT|"
                        + mensaje.idMensaje() + "|"
                        + mensaje.estadoEnvio() + "|"
                        + mensaje.fechaHora() + "|"
                        + clientTempId);
    }

    private Optional<UsuarioDTO> resolverUsuarioLogin(String identificadorRaw) throws SQLException {
        if (identificadorRaw == null || identificadorRaw.isBlank()) {
            return Optional.empty();
        }
        String valor = identificadorRaw.trim();
        Optional<Integer> idDirecto = parsearEnteroPositivo(valor);
        if (idDirecto.isPresent()) {
            return servicio.buscarPorId(idDirecto.get());
        }

        Optional<String> decodificadoOpt = decodificarB64Canonica(valor);
        if (decodificadoOpt.isPresent()) {
            String decodificado = decodificadoOpt.get().trim();
            Optional<Integer> idDecodificado = parsearEnteroPositivo(decodificado);
            if (idDecodificado.isPresent()) {
                return servicio.buscarPorId(idDecodificado.get());
            }
            Optional<UsuarioDTO> porNombreB64 = servicio.buscarPorNombre(decodificado);
            if (porNombreB64.isPresent()) {
                return porNombreB64;
            }
        }

        return servicio.buscarPorNombre(valor);
    }

    private Optional<Integer> parsearEnteroPositivo(String texto) {
        if (texto == null || texto.isEmpty()) {
            return Optional.empty();
        }
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (c < '0' || c > '9') {
                return Optional.empty();
            }
        }
        try {
            int numero = Integer.parseInt(texto);
            return numero > 0 ? Optional.of(numero) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private Optional<String> decodificarB64Canonica(String valor) {
        Optional<String> textoOpt = decodificarTextoEstricto(valor);
        if (textoOpt.isEmpty()) {
            return Optional.empty();
        }
        String sinPadding = valor.replace("=", "");
        if (!codificar(textoOpt.get()).equals(sinPadding)) {
            return Optional.empty();
        }
        return textoOpt;
    }

    private Optional<String> decodificarTextoEstricto(String textoB64) {
        if (textoB64 == null) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(textoB64.trim());
            CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            CharBuffer chars = decoder.decode(ByteBuffer.wrap(bytes));
            return Optional.of(chars.toString());
        } catch (IllegalArgumentException | CharacterCodingException e) {
            return Optional.empty();
        }
    }

    private Optional<char[]> decodificarClaveB64(String claveB64) {
        byte[] bytes = null;
        try {
            bytes = Base64.getUrlDecoder().decode(claveB64.trim());
            CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            CharBuffer buffer = decoder.decode(ByteBuffer.wrap(bytes));
            char[] resultado = new char[buffer.remaining()];
            buffer.get(resultado);
            if ( buffer.hasArray() ) {
                Arrays.fill(buffer.array(), '\0');
            }
            return Optional.of(resultado);
        } catch (IllegalArgumentException | CharacterCodingException e) {
            return Optional.empty();
        } finally {
            if (bytes != null) {
                Arrays.fill(bytes, (byte) 0);
            }
        }
    }

    private String normalizarEstadoProtocolo(String estadoDominio) {
        if (estadoDominio == null || estadoDominio.isBlank()) {
            return "ENVIADO";
        }
        String limpio = estadoDominio.trim();
        if (Mensaje.ESTADO_NO_ENTREGADO.equalsIgnoreCase(limpio)) {
            return "NO_ENTREGADO";
        }
        return limpio.toUpperCase(Locale.ROOT);
    }

    private String codificar(String texto) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }

    private void enviarSeguro(WebSocket conexion, String trama) {
        try {
            conexion.send(trama);
        } catch (org.java_websocket.exceptions.WebsocketNotConnectedException e) {
            // El mensaje ya persistido se recuperará al sincronizar o reintentar.
            System.err.println("Conexión cerrada antes de enviar una respuesta WebSocket.");
        }
    }

    private void enviarError(WebSocket conexion, String codigo, String mensaje) {
        if (conexion != null && conexion.isOpen()) {
            enviarSeguro(conexion, "ERROR|" + codigo + "|" + codificar(mensaje));
        }
    }
}
