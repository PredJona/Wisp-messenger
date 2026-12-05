package com.wisp.servicio;

import com.wisp.repositorio.ConversacionDAO;
import com.wisp.repositorio.MensajeDAO;
import com.wisp.repositorio.SesionDAO;
import com.wisp.repositorio.UsuarioDAO;
import com.wisp.repositorio.dto.MensajeDTO;
import com.wisp.repositorio.dto.ResultadoEnvio;
import com.wisp.repositorio.dto.UsuarioDTO;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Lógica de negocio sin usuario global ni conversación activa compartida. */
public final class SistemaMensajeria {
    private final UsuarioDAO usuarios = new UsuarioDAO();
    private final ConversacionDAO conversaciones = new ConversacionDAO();
    private final MensajeDAO mensajes = new MensajeDAO();
    private final SesionDAO sesiones = new SesionDAO();

    public UsuarioDTO registrar(String nombre, char[] clave) throws SQLException {
        if (nombre == null || !nombre.matches("[A-Za-z][A-Za-z0-9_]{2,49}")) {
            throw new IllegalArgumentException("Usa 3–50 letras, números o guion bajo; empieza por una letra.");
        }
        if (clave == null || clave.length < 12 || clave.length > 128) {
            throw new IllegalArgumentException("La contraseña debe tener entre 12 y 128 caracteres.");
        }
        return usuarios.crearConClave(nombre, clave);
    }

    public Optional<UsuarioDTO> buscarPorId(int id) throws SQLException {
        return usuarios.buscarPorId(id);
    }

    public Optional<UsuarioDTO> buscarPorNombre(String nombre) throws SQLException {
        return usuarios.buscarPorNombre(nombre);
    }

    public List<UsuarioDTO> listarUsuarios() throws SQLException {
        return usuarios.listarTodos();
    }

    public boolean verificarCredenciales(int id, char[] clave) throws SQLException {
        return clave != null && clave.length <= 128 && usuarios.verificarCredenciales(id, clave);
    }

    public boolean tieneClaveConfigurada(int id) throws SQLException {
        return usuarios.tieneClaveConfigurada(id);
    }

    public void registrarAcceso(int id) throws SQLException {
        usuarios.actualizarUltimoAcceso(id);
    }

    public String crearSesion(int id) throws SQLException {
        return sesiones.crear(id);
    }

    public Optional<UsuarioDTO> reanudar(String token) throws SQLException {
        var id = sesiones.buscar(token);
        return id.isPresent() ? usuarios.buscarPorId(id.get()) : Optional.empty();
    }

    public void cerrarSesion(String token) throws SQLException {
        sesiones.eliminar(token);
    }

    public ResultadoEnvio enviar(int remitente, int destinatario, String contenido, String solicitud)
            throws SQLException {
        if (remitente == destinatario || usuarios.buscarPorId(remitente).isEmpty()
                || usuarios.buscarPorId(destinatario).isEmpty()) {
            throw new IllegalArgumentException("Participantes inválidos.");
        }
        if (solicitud == null || !solicitud.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new IllegalArgumentException("Identificador de solicitud inválido.");
        }
        return mensajes.guardarIdempotente(remitente, destinatario, contenido, solicitud);
    }

    public List<MensajeDTO> historial(int usuario, int contacto) throws SQLException {
        var conversacion = conversaciones.buscarEntreUsuarios(usuario, contacto);
        return conversacion.isPresent()
                ? mensajes.listarPorConversacion(conversacion.get().idConversacion()) : List.of();
    }

    public Optional<MensajeDTO> buscarMensaje(int id) throws SQLException {
        return mensajes.buscarPorId(id);
    }

    public MensajeDTO confirmarEntrega(int destinatario, int id) throws SQLException {
        var mensaje = mensajes.buscarPorId(id).orElseThrow(
                () -> new IllegalArgumentException("El mensaje no existe."));
        if (mensaje.destinatarioId() != destinatario) {
            throw new IllegalArgumentException("No autorizado para confirmar este mensaje.");
        }
        if ("ENVIADO".equals(mensaje.estadoEnvio()) || "PENDIENTE".equals(mensaje.estadoEnvio())) {
            mensajes.actualizarEstado(id, "ENTREGADO");
        }
        return mensaje;
    }
}
