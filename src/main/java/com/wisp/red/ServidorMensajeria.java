package com.wisp.red;

import com.wisp.modelo.Mensaje;
import com.wisp.modelo.Usuario;
import com.wisp.repositorio.ConexionBD;
import com.wisp.repositorio.ConversacionDAO;
import com.wisp.repositorio.MensajeDAO;
import com.wisp.repositorio.UsuarioDAO;
import com.wisp.repositorio.dto.MensajeDTO;
import com.wisp.repositorio.dto.UsuarioDTO;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.java_websocket.WebSocket;
import org.java_websocket.drafts.Draft;
import org.java_websocket.exceptions.InvalidDataException;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.handshake.ServerHandshakeBuilder;
import org.java_websocket.server.WebSocketServer;

/** Servidor del ZIP adaptado al dominio aprobado y limitado a una demo local. */
public final class ServidorMensajeria extends WebSocketServer {
    private final UsuarioDAO usuarios;
    private final ConversacionDAO conversaciones;
    private final MensajeDAO mensajes;
    private final String origen;
    private final Map<WebSocket, Usuario> sesiones = new HashMap<>();
    private final Map<Integer, WebSocket> conexiones = new HashMap<>();
    private final CountDownLatch iniciado = new CountDownLatch(1);

    public ServidorMensajeria(int puerto, ConexionBD bd, String origen) {
        super(new InetSocketAddress("127.0.0.1", puerto), 2);
        this.usuarios = new UsuarioDAO(bd);
        this.conversaciones = new ConversacionDAO(bd);
        this.mensajes = new MensajeDAO(bd);
        this.origen = origen;
    }

    public boolean esperarInicio() throws InterruptedException {
        return iniciado.await(10, TimeUnit.SECONDS);
    }

    @Override
    public ServerHandshakeBuilder onWebsocketHandshakeReceivedAsServer(WebSocket conexion,
            Draft draft, ClientHandshake solicitud) throws InvalidDataException {
        if (!origen.equals(solicitud.getFieldValue("Origin"))) {
            throw new InvalidDataException(CloseFrame.POLICY_VALIDATION, "Origen no permitido");
        }
        return super.onWebsocketHandshakeReceivedAsServer(conexion, draft, solicitud);
    }

    @Override
    public void onOpen(WebSocket conexion, ClientHandshake solicitud) {
        conexion.send("CONNECTED");
    }

    @Override
    public synchronized void onMessage(WebSocket conexion, String solicitud) {
        try {
            if (solicitud.length() > 16000) {
                throw new IllegalArgumentException("Solicitud demasiado grande.");
            }
            String[] p = solicitud.split("\\|", -1);
            switch (p[0]) {
                case "LOGIN" -> {
                    exigirPartes(p, 2);
                    login(conexion, Integer.parseInt(p[1]));
                }
                case "CONTACTS" -> {
                    exigirPartes(p, 1);
                    sesion(conexion);
                    contactos(conexion);
                }
                case "SEND" -> {
                    exigirPartes(p, 3);
                    enviar(conexion, Integer.parseInt(p[1]), decodificar(p[2]));
                }
                case "HISTORY" -> {
                    exigirPartes(p, 2);
                    historial(conexion, Integer.parseInt(p[1]));
                }
                default -> throw new IllegalArgumentException("Comando desconocido.");
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            conexion.send("ERROR|" + codificar("Solicitud inválida o sesión no disponible."));
        } catch (SQLException e) {
            conexion.send("ERROR|" + codificar("No se pudo completar la operación en SQLite."));
        }
    }

    private static void exigirPartes(String[] p, int cantidad) {
        if (p.length != cantidad) {
            throw new IllegalArgumentException("Formato inválido.");
        }
    }

    private Usuario sesion(WebSocket conexion) {
        Usuario usuario = sesiones.get(conexion);
        if (usuario == null) {
            throw new IllegalStateException("Primero identifica al usuario.");
        }
        return usuario;
    }

    private UsuarioDTO buscar(int id) throws SQLException {
        return usuarios.buscarPorId(id).orElseThrow(() -> new IllegalArgumentException("Usuario inexistente."));
    }

    private void login(WebSocket conexion, int id) throws SQLException {
        UsuarioDTO dto = buscar(id);
        WebSocket otra = conexiones.get(id);
        if (otra != null && otra != conexion) {
            throw new IllegalStateException("Usuario ya conectado.");
        }
        usuarios.actualizarUltimoAcceso(id);
        quitarSesion(conexion);
        Usuario usuario = new Usuario(dto.idUsuario(), dto.nombreUsuario());
        usuario.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);
        sesiones.put(conexion, usuario);
        conexiones.put(id, conexion);
        conexion.send("LOGIN_OK|" + id + "|" + codificar(dto.nombreUsuario()));
        difundirContactos();
    }

    private void contactos(WebSocket conexion) throws SQLException {
        StringBuilder respuesta = new StringBuilder("CONTACTS");
        for (UsuarioDTO dto : usuarios.listarTodos()) {
            respuesta.append('|').append(dto.idUsuario()).append(',')
                    .append(codificar(dto.nombreUsuario())).append(',')
                    .append(conexiones.containsKey(dto.idUsuario()) ? "1" : "0");
        }
        conexion.send(respuesta.toString());
    }

    private void difundirContactos() throws SQLException {
        for (WebSocket conexion : sesiones.keySet()) {
            if (conexion.isOpen()) {
                contactos(conexion);
            }
        }
    }

    private void enviar(WebSocket conexion, int id, String contenido) throws SQLException {
        Usuario remitente = sesion(conexion);
        UsuarioDTO dto = buscar(id);
        Usuario destinatario = new Usuario(dto.idUsuario(), dto.nombreUsuario());
        Mensaje mensaje = new Mensaje(1, remitente, destinatario, contenido, null);
        if (!mensaje.validarContenido()) {
            throw new IllegalArgumentException("Contenido inválido.");
        }
        var conversacion = conversaciones.obtenerOCrear(remitente.obtenerIdUsuario(), id);
        MensajeDTO guardado = mensajes.guardar(conversacion.idConversacion(), mensaje);
        conexion.send(trama("SENT", guardado));
        WebSocket receptor = conexiones.get(id);
        if (receptor != null && receptor.isOpen()) {
            receptor.send(trama("MESSAGE", guardado));
        }
    }

    private void historial(WebSocket conexion, int otro) throws SQLException {
        int id = sesion(conexion).obtenerIdUsuario();
        buscar(otro);
        var conversacion = conversaciones.buscarEntre(id, otro);
        conexion.send("HISTORY_START|" + otro);
        if (conversacion.isPresent()) {
            for (MensajeDTO mensaje : mensajes.listarPorConversacion(conversacion.get().idConversacion())) {
                conexion.send(trama("HISTORY_ITEM", mensaje));
            }
        }
        conexion.send("HISTORY_END|" + otro);
    }

    private static String trama(String tipo, MensajeDTO m) {
        return tipo + "|" + m.idMensaje() + "|" + m.remitenteId() + "|" + m.destinatarioId()
                + "|" + codificar(m.contenido()) + "|" + m.fechaHora() + "|" + m.estadoEnvio();
    }

    private void quitarSesion(WebSocket conexion) {
        Usuario anterior = sesiones.remove(conexion);
        if (anterior != null) {
            conexiones.remove(anterior.obtenerIdUsuario(), conexion);
            anterior.cambiarEstadoConexion(Usuario.ESTADO_DESCONECTADO);
        }
    }

    @Override
    public synchronized void onClose(WebSocket conexion, int codigo, String razon, boolean remoto) {
        quitarSesion(conexion);
        try {
            difundirContactos();
        } catch (SQLException e) {
            System.err.println("No se pudo actualizar la presencia.");
        }
    }

    @Override
    public void onError(WebSocket conexion, Exception error) {
        System.err.println("Error de WebSocket: " + error.getClass().getSimpleName());
    }

    @Override
    public void onStart() {
        iniciado.countDown();
    }

    private static String codificar(String texto) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }

    private static String decodificar(String texto) {
        return new String(Base64.getUrlDecoder().decode(texto), StandardCharsets.UTF_8);
    }
}
