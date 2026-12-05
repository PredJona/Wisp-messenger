/*
 * Wisp Messenger
 * Modulo: Gestion de mensajes
 *
 * Administra mensajes locales y reconciliacion con eventos del servidor.
 */

const LONGITUD_MAXIMA_MENSAJE = 1000;

let mensajes = [];
let siguienteId = 1;

/*
 * Crea un mensaje nuevo local (contrato base).
 */
export function crearMensaje(
    remitenteId,
    destinatarioId,
    contenido,
    conversacionId
) {
    if (!contenido || contenido.trim() === "") {
        return null;
    }

    const nuevoMensaje = {
        id: siguienteId++,
        remitenteId: remitenteId,
        destinatarioId: destinatarioId,
        contenido: contenido.trim(),
        conversacionId: conversacionId,
        fechaHora: new Date().toLocaleString(),
        estado: "Pendiente"
    };

    mensajes.push(nuevoMensaje);

    return nuevoMensaje;
}

/*
 * Crea un mensaje asociado a un identificador temporal de red (1..1000 chars).
 */
export function crearMensajeConTempId(
    remitenteId,
    destinatarioId,
    contenido,
    conversacionId,
    clientTempId,
    estadoInicial = "Pendiente"
) {
    if (typeof contenido !== "string") {
        return null;
    }

    const textoLimpio = contenido.trim();
    if (
        textoLimpio.length === 0 ||
        textoLimpio.length > LONGITUD_MAXIMA_MENSAJE
    ) {
        return null;
    }

    const nuevoMensaje = {
        id: siguienteId++,
        servidorId: null,
        clientTempId: String(clientTempId),
        remitenteId,
        destinatarioId,
        contenido: textoLimpio,
        conversacionId,
        fechaHora: new Date().toLocaleString(),
        estado: estadoInicial
    };

    mensajes.push(nuevoMensaje);

    return nuevoMensaje;
}

/*
 * Reconcilia un mensaje optimista con la confirmacion SENT del servidor.
 */
export function confirmarMensajeEnviado({
    clientTempId,
    servidorId,
    estado,
    fechaHora
}) {
    const idRemoto = Number(servidorId);
    const mensaje = clientTempId
        ? mensajes.find(item => item.clientTempId === clientTempId)
        : mensajes.find(
              item =>
                  item.servidorId === null && item.clientTempId !== undefined
          );

    if (!mensaje) {
        return null;
    }

    const duplicado = mensajes.find(item => item !== mensaje && item.servidorId === idRemoto);
    if (duplicado) {
        if (duplicado.estado === "Entregado") {
            mensaje.estado = "Entregado";
        }
        mensajes = mensajes.filter(item => item !== duplicado);
    }
    mensaje.servidorId = idRemoto;
    if (estado && mensaje.estado !== "Entregado") {
        mensaje.estado = estado;
    }
    if (fechaHora) {
        mensaje.fechaHora = fechaHora;
    }

    return mensaje;
}

/*
 * Registra un mensaje proveniente de MESSAGE o HISTORY_ITEM evitando duplicados por servidorId.
 */
export function registrarMensajeRemoto({
    servidorId,
    remitenteId,
    destinatarioId,
    contenido,
    conversacionId,
    fechaHora,
    estado
}) {
    const idRemoto = Number(servidorId);
    if (
        !Number.isInteger(idRemoto) ||
        idRemoto <= 0 ||
        typeof contenido !== "string" ||
        contenido.trim() === ""
    ) {
        return null;
    }

    const existente = mensajes.find(item => item.servidorId === idRemoto);
    if (existente) {
        if (estado) {
            existente.estado = estado;
        }
        if (fechaHora) {
            existente.fechaHora = fechaHora;
        }
        return existente;
    }

    const nuevoMensaje = {
        id: siguienteId++,
        servidorId: idRemoto,
        clientTempId: null,
        remitenteId: Number(remitenteId),
        destinatarioId: Number(destinatarioId),
        contenido: contenido.trim(),
        conversacionId,
        fechaHora: fechaHora || new Date().toLocaleString(),
        estado: estado || "Entregado"
    };

    mensajes.push(nuevoMensaje);

    return nuevoMensaje;
}

/*
 * Actualiza el estado de un mensaje identificado por su ID de servidor.
 */
export function actualizarEstadoPorServidorId(servidorId, nuevoEstado) {
    const idRemoto = Number(servidorId);
    const mensaje = mensajes.find(item => item.servidorId === idRemoto);

    if (!mensaje) {
        return false;
    }

    mensaje.estado = nuevoEstado;
    return true;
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
 */
export function eliminarMensajes(conversacionId) {
    const cantidadAnterior = mensajes.length;

    mensajes = mensajes.filter(
        mensaje => mensaje.conversacionId !== conversacionId
    );

    return cantidadAnterior - mensajes.length;
}

/*
 * Actualiza el estado de un mensaje por su ID local.
 */
export function cambiarEstadoMensaje(id, nuevoEstado) {
    const mensaje = mensajes.find(item => item.id === id);

    if (mensaje === undefined) {
        return false;
    }

    mensaje.estado = nuevoEstado;

    return true;
}

/*
 * Vacia por completo los mensajes y reinicia el contador local.
 */
export function limpiarTodosLosMensajes() {
    mensajes = [];
    siguienteId = 1;
}
