
/*
 * Wisp Messenger
 * Modulo principal: app.js
 *
 * Coordina los modulos de usuarios, mensajes,
 * notificaciones y conexion.
 */

// Importamos las funciones de usuarios.
import {
    obtenerUsuarios,
    buscarUsuario
} from "./users.js";

// Importamos las funciones de mensajes.
import {
    crearMensaje,
    buscarMensajes
} from "./messages.js";

// Importamos las funciones de notificaciones.
import {
    agregarNotificacion,
    obtenerNotificaciones
} from "./notifications.js";

// Importamos las funciones de conexion.
import {
    configurarServidor,
    conectarServidor,
    enviarAlServidor,
    obtenerEstadoConexion,
    desconectarServidor
} from "./connection.js";


// DATOS DE LA SESION

let usuarioActual = null;
let destinatarioActual = null;
let conversacionActiva = null;


/*
 * Inicia la sesion de un usuario.
 */
export function iniciarSesion(idUsuario) {

    const usuario = buscarUsuario(idUsuario);

    if (usuario === undefined) {
        return false;
    }

    usuarioActual = usuario;
    destinatarioActual = null;
    conversacionActiva = null;

    agregarNotificacion(
        "sesion",
        "Bienvenido a Wisp, " + usuario.nombre
    );

    return true;
}


/*
 * Selecciona un contacto para conversar.
 */
export function seleccionarContacto(idUsuario) {

    if (usuarioActual === null) {
        return false;
    }

    const destinatario = buscarUsuario(idUsuario);

    if (
        destinatario === undefined ||
        destinatario.id === usuarioActual.id
    ) {
        return false;
    }

    destinatarioActual = destinatario;

    // Generamos un identificador para la conversacion.
    conversacionActiva =
        idConversacionLocal(usuarioActual.id, destinatario.id);

    return true;
}


/*
 * Envia un mensaje en la conversacion activa.
 */
export function enviarMensajeActual(contenido) {

    if (
        usuarioActual === null ||
        destinatarioActual === null ||
        conversacionActiva === null
    ) {
        return null;
    }

    const mensaje = crearMensaje(
        usuarioActual.id,
        destinatarioActual.id,
        contenido,
        conversacionActiva
    );

    if (mensaje === null) {
        return null;
    }

    agregarNotificacion(
        "mensaje",
        "Mensaje preparado para " + destinatarioActual.nombre
    );

    return mensaje;
}


/*
 * Consulta los mensajes de la conversacion activa.
 */
export function obtenerConversacionActual() {

    if (conversacionActiva === null) {
        return [];
    }

    return buscarMensajes(conversacionActiva);
}


/*
 * Consulta todos los usuarios.
 */
export function consultarContactos() {
    return obtenerUsuarios();
}


/*
 * Consulta las notificaciones.
 */
export function consultarNotificaciones() {
    return obtenerNotificaciones();
}


/*
 * Devuelve la informacion de la sesion actual.
 */
export function obtenerEstadoAplicacion() {

    return {
        usuarioActual: usuarioActual,
        destinatarioActual: destinatarioActual,
        conversacionActiva: conversacionActiva,
        conexion: obtenerEstadoConexion()
    };
}


/*
 * Configura y conecta el servidor.
 */
export function conectarWisp(direccion) {

    const configuracionCorrecta =
        configurarServidor(direccion);

    if (!configuracionCorrecta) {
        return false;
    }

    return conectarServidor();
}


/*
 * Envia datos al servidor.
 */
export function enviarDatos(datos) {
    return enviarAlServidor(datos);
}


/*
 * Cierra la conexion con el servidor.
 */
export function cerrarWisp() {
    desconectarServidor();
}

// Clave sin colisiones; no confundirla con el ID persistido en SQLite.
export function idConversacionLocal(a, b) {
    return Math.min(a, b) + ":" + Math.max(a, b);
}

export function reiniciarSesionLocal() {
    usuarioActual = null;
    destinatarioActual = null;
    conversacionActiva = null;
}
