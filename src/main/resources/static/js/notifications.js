/*
 * Wisp Messenger
 * Modulo: Gestion de notificaciones
 *
 * Administra las notificaciones que recibe el usuario.
 */

let notificaciones = [];
let siguienteId = 1;

/*
 * Agrega una nueva notificacion.
 */
export function agregarNotificacion(tipo, mensaje) {
    if (!mensaje || mensaje.trim() === "") {
        return null;
    }

    const nuevaNotificacion = {
        id: siguienteId++,
        tipo: tipo,
        mensaje: mensaje.trim(),
        fecha: new Date().toLocaleString(),
        leida: false
    };

    notificaciones.push(nuevaNotificacion);

    return nuevaNotificacion;
}

/*
 * Devuelve todas las notificaciones.
 */
export function obtenerNotificaciones() {
    return [...notificaciones];
}

/*
 * Devuelve solamente las notificaciones no leidas.
 */
export function obtenerNoLeidas() {
    return notificaciones.filter(notificacion => !notificacion.leida);
}

/*
 * Marca una notificacion como leida.
 */
export function marcarComoLeida(id) {
    const notificacion = notificaciones.find(elemento => elemento.id === id);

    if (notificacion === undefined) {
        return false;
    }

    notificacion.leida = true;

    return true;
}

/*
 * Marca todas las notificaciones pendientes como leidas y devuelve cuantas cambiaron.
 */
export function marcarTodasComoLeidas() {
    let marcadas = 0;

    for (const notificacion of notificaciones) {
        if (!notificacion.leida) {
            notificacion.leida = true;
            marcadas++;
        }
    }

    return marcadas;
}

/*
 * Elimina una notificacion especifica.
 */
export function eliminarNotificacion(id) {
    const cantidadAnterior = notificaciones.length;

    notificaciones = notificaciones.filter(
        notificacion => notificacion.id !== id
    );

    return notificaciones.length < cantidadAnterior;
}

/*
 * Elimina todas las notificaciones.
 */
export function limpiarNotificaciones() {
    notificaciones = [];
    siguienteId = 1;
}
