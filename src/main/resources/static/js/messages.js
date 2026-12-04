
/*
 * Wisp Messenger
 * Modulo: Gestion de mensajes
 *
 * Este archivo administra los mensajes de prueba
 * mientras se implementa la conexion con el servidor.
 */

// Lista temporal donde almacenaremos los mensajes.
let mensajes = [];

// Identificador automatico para cada mensaje.
let siguienteId = 1;


/*
 * Crea un mensaje nuevo.
 *
 * Recibe:
 * remitenteId: ID de quien envia.
 * destinatarioId: ID de quien recibe.
 * contenido: texto del mensaje.
 * conversacionId: identificador de la conversacion.
 */
export function crearMensaje(
    remitenteId,
    destinatarioId,
    contenido,
    conversacionId
) {

    // Comprobamos que el mensaje tenga contenido.
    if (!contenido || contenido.trim() === "") {
        return null;
    }

    // Construimos el objeto del mensaje.
    const nuevoMensaje = {
        id: siguienteId++,
        remitenteId: remitenteId,
        destinatarioId: destinatarioId,
        contenido: contenido.trim(),
        conversacionId: conversacionId,
        fechaHora: new Date().toLocaleString(),
        estado: "Pendiente"
    };

    // Guardamos el mensaje en nuestra lista.
    mensajes.push(nuevoMensaje);

    // Devolvemos el mensaje creado.
    return nuevoMensaje;
}


/*
 * Devuelve todos los mensajes almacenados.
 */
export function obtenerMensajes() {
    return [...mensajes];
}


/*
 * Busca los mensajes de una conversacion especifica.
 */
export function buscarMensajes(conversacionId) {

    return mensajes.filter(
        mensaje => mensaje.conversacionId === conversacionId
    );

}


/*
 * Elimina todos los mensajes de una conversacion.
 *
 * Devuelve la cantidad de mensajes eliminados.
 */
export function eliminarMensajes(conversacionId) {

    const cantidadAnterior = mensajes.length;

    mensajes = mensajes.filter(
        mensaje => mensaje.conversacionId !== conversacionId
    );

    return cantidadAnterior - mensajes.length;
}


/*
 * Actualiza el estado de un mensaje.
 */
export function cambiarEstadoMensaje(id, nuevoEstado) {

    const mensaje = mensajes.find(
        mensaje => mensaje.id === id
    );

    if (mensaje === undefined) {
        return false;
    }

    mensaje.estado = nuevoEstado;

    return true;
}

// Los ID persistidos son la autoridad en el modo conectado.
export function sincronizarMensaje(mensaje) {
    const indice = mensajes.findIndex(item => item.id === mensaje.id);
    if (indice < 0) {
        mensajes.push(mensaje);
    } else {
        mensajes[indice] = mensaje;
    }
}

export function reiniciarMensajes() {
    mensajes = [];
    siguienteId = 1;
}
