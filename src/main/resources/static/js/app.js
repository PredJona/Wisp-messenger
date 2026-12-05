/*
 * Wisp Messenger
 * Modulo principal: app.js
 *
 * Coordina los modulos de usuarios, mensajes, notificaciones,
 * protocolo de aplicacion y conexion WebSocket.
 */

import {
    obtenerUsuarios,
    buscarUsuario,
    sincronizarUsuarios,
    actualizarOInsertarUsuario,
    restablecerUsuariosPorDefecto
} from "./users.js";

import {
    crearMensaje,
    crearMensajeConTempId,
    confirmarMensajeEnviado,
    registrarMensajeRemoto,
    actualizarEstadoPorServidorId,
    obtenerMensajes,
    buscarMensajes,
    cambiarEstadoMensaje,
    limpiarTodosLosMensajes
} from "./messages.js";

import {
    agregarNotificacion,
    obtenerNotificaciones,
    obtenerNoLeidas,
    marcarTodasComoLeidas,
    limpiarNotificaciones
} from "./notifications.js";

import {
    configurarServidor,
    conectarServidor,
    enviarAlServidor,
    obtenerEstadoConexion,
    obtenerDireccionServidor,
    establecerObservadoresConexion,
    desconectarServidor
} from "./connection.js";

import {
    obtenerIntentosReconexion,
    reiniciarIntentos
} from "./reconnection.js";

import {
    construirLogin,
    codificarBase64Url,
    construirResume,
    construirLogout,
    construirUsers,
    construirSend,
    construirHistory,
    construirAckDelivered,
    parsearTramaServidor
} from "./protocol.js";

const CLAVE_TOKEN_SESION = "wisp.sessionToken";
const MAX_INTENTOS_RECONEXION = 5;
const PREFIJO_TEMP_ID = globalThis.crypto.getRandomValues(new Uint32Array(4)).join("-");

// DATOS DE LA SESION Y ESTADO DE RED

let usuarioActual = null;
let destinatarioActual = null;
let conversacionActiva = null;

let estadoRed = "Desconectado";
let requiereClave = false;
let autenticado = false;
let sesionSocketLista = false;
let cargandoHistorial = false;
let tokenSesion = "";
let ultimoIdentificadorLogin = "";
let loginPendiente = null;
let ultimoError = null;
let ultimoIntentoDiagnostico = null;
let contadorTempId = 0;
let observadoresInstalados = false;

const oyentesEstado = new Set();
const confirmaciones = new Map();

function limpiarConfirmaciones() {
    for (const timer of confirmaciones.values()) {
        clearTimeout(timer);
    }
    confirmaciones.clear();
}

function esperarConfirmacion(mensaje) {
    clearTimeout(confirmaciones.get(mensaje.clientTempId));
    confirmaciones.set(mensaje.clientTempId, setTimeout(() => {
        confirmaciones.delete(mensaje.clientTempId);
        if (mensaje.servidorId === null) {
            cambiarEstadoMensaje(mensaje.id, "Error");
            ultimoError = "Sin confirmación del servidor. Puedes reintentar sin duplicar el mensaje.";
            notificarCambioEstado();
        }
    }, 15000));
}

function guardarPendientes() {
    if (usuarioActual) {
        globalThis.sessionStorage?.setItem("wisp.pending", JSON.stringify(
            obtenerMensajes().filter(m => m.servidorId === null)));
    }
}

function recuperarPendientes() {
    try {
        const pendientes = JSON.parse(globalThis.sessionStorage?.getItem("wisp.pending") || "[]");
        for (const m of pendientes) {
            if (m.remitenteId === usuarioActual.id && !obtenerMensajes().some(p => p.clientTempId === m.clientTempId)) {
                crearMensajeConTempId(m.remitenteId, m.destinatarioId, m.contenido,
                    m.conversacionId, m.clientTempId, "Error");
            }
        }
    } catch {
        globalThis.sessionStorage?.removeItem("wisp.pending");
    }
    for (const m of obtenerMensajes()) {
        if (m.servidorId === null && m.clientTempId) reintentarMensajeRed(m.id);
    }
}

function leerTokenAlmacenado() {
    const almacenamiento = globalThis.sessionStorage;
    if (!almacenamiento) {
        return "";
    }
    return almacenamiento.getItem(CLAVE_TOKEN_SESION) || "";
}

function guardarTokenAlmacenado(token) {
    const almacenamiento = globalThis.sessionStorage;
    if (!almacenamiento) {
        return;
    }
    almacenamiento.setItem(CLAVE_TOKEN_SESION, token);
}

function eliminarTokenAlmacenado() {
    const almacenamiento = globalThis.sessionStorage;
    if (!almacenamiento) {
        return;
    }
    almacenamiento.removeItem(CLAVE_TOKEN_SESION);
}

function notificarCambioEstado() {
    guardarPendientes();
    const snapshot = obtenerSnapshotRed();
    for (const oyente of oyentesEstado) {
        oyente(snapshot);
    }
}

/*
 * Calcula el ID determinista de conversacion entre dos usuarios.
 */
export function calcularIdConversacionPar(idUno, idDos) {
    const a = Number(idUno);
    const b = Number(idDos);
    return Math.min(a, b) * 100000 + Math.max(a, b);
}

/*
 * Registra un suscriptor reactivo al estado de red y sesion.
 */
export function suscribirEstado(listener) {
    if (typeof listener === "function") {
        oyentesEstado.add(listener);
    }
    return () => {
        oyentesEstado.delete(listener);
    };
}

function construirContactosSnapshot() {
    const lista = obtenerUsuarios();
    const resultado = [];

    for (const usuario of lista) {
        if (usuarioActual !== null && usuario.id === usuarioActual.id) {
            continue;
        }

        let ultimoMensaje = "";
        let ultimaHora = "";

        if (usuarioActual !== null) {
            const idConv = calcularIdConversacionPar(
                usuarioActual.id,
                usuario.id
            );
            const mensajesPar = buscarMensajes(idConv);
            if (mensajesPar.length > 0) {
                const ultimo = mensajesPar[mensajesPar.length - 1];
                ultimoMensaje = ultimo.contenido;
                ultimaHora = ultimo.fechaHora;
            }
        }

        resultado.push({
            id: usuario.id,
            nombre: usuario.nombre,
            estado: usuario.estado,
            ultimoMensaje,
            ultimaHora,
            tieneConversacion: Boolean(ultimoMensaje) || destinatarioActual?.id === usuario.id
        });
    }

    return resultado;
}

/*
 * Devuelve una fotografia inmutable del estado reactivo para la UI.
 */
export function obtenerSnapshotRed() {
    return {
        estadoRed,
        intentosReconexion: obtenerIntentosReconexion(),
        maxIntentosReconexion: MAX_INTENTOS_RECONEXION,
        direccionWs: obtenerDireccionServidor(),
        requiereClave,
        autenticado,
        usuarioActual: usuarioActual ? { ...usuarioActual } : null,
        destinatarioActual: destinatarioActual
            ? { ...destinatarioActual }
            : null,
        conversacionActiva,
        contactos: construirContactosSnapshot(),
        mensajesActivos:
            conversacionActiva !== null
                ? buscarMensajes(conversacionActiva).map(m => ({ ...m }))
                : [],
        cargandoHistorial,
        notificaciones: obtenerNotificaciones().map(n => ({ ...n })),
        noLeidas: obtenerNoLeidas().length,
        ultimoError,
        ultimoIntentoDiagnostico
    };
}

function marcarPendientesRedComoError() {
    for (const mensaje of obtenerMensajes()) {
        if (
            mensaje.servidorId === null &&
            mensaje.clientTempId !== undefined &&
            mensaje.clientTempId !== null &&
            mensaje.estado === "Pendiente"
        ) {
            cambiarEstadoMensaje(mensaje.id, "Error");
        }
    }
}

function manejarTramaServidor(datosCrudos) {
    const trama = parsearTramaServidor(datosCrudos);

    switch (trama.tipo) {
        case "CONNECTED": {
            requiereClave = trama.requiereClave;
            ultimoIntentoDiagnostico =
                "Servidor listo (" + trama.modoAuth + ").";
            notificarCambioEstado();
            break;
        }

        case "LOGIN_OK": {
            const cambioCuenta =
                usuarioActual !== null && usuarioActual.id !== trama.idUsuario;
            if (cambioCuenta) {
                limpiarConfirmaciones();
                limpiarTodosLosMensajes();
                limpiarNotificaciones();
                globalThis.sessionStorage?.removeItem("wisp.pending");
                globalThis.sessionStorage?.removeItem("wisp.activeContactId");
                destinatarioActual = null;
                conversacionActiva = null;
                cargandoHistorial = false;
            }
            const estabaAutenticado = autenticado && !cambioCuenta;
            const usuario = actualizarOInsertarUsuario({
                id: trama.idUsuario,
                nombre: trama.nombre,
                estado: "Conectado"
            });
            usuarioActual = usuario;
            autenticado = true;
            sesionSocketLista = true;
            ultimoError = null;
            ultimoIdentificadorLogin =
                ultimoIdentificadorLogin || trama.nombre;

            if (trama.tokenSesion) {
                tokenSesion = trama.tokenSesion;
                guardarTokenAlmacenado(tokenSesion);
            }

            recuperarPendientes();

            if (!estabaAutenticado) {
                agregarNotificacion(
                    "sesion",
                    "Bienvenido a Wisp, " + trama.nombre
                );
            }

            if (destinatarioActual !== null) {
                cargandoHistorial = true;
                enviarAlServidor(construirHistory(destinatarioActual.id));
            }

            notificarCambioEstado();
            break;
        }

        case "LOGOUT_OK": {
            limpiarConfirmaciones();
            autenticado = false;
            sesionSocketLista = false;
            limpiarTodosLosMensajes();
            limpiarNotificaciones();
            restablecerUsuariosPorDefecto();
            usuarioActual = null;
            destinatarioActual = null;
            conversacionActiva = null;
            cargandoHistorial = false;
            tokenSesion = "";
            loginPendiente = null;
            eliminarTokenAlmacenado();
            globalThis.sessionStorage?.removeItem("wisp.pending");
            globalThis.sessionStorage?.removeItem("wisp.activeContactId");
            notificarCambioEstado();
            break;
        }

        case "USERS_LIST": {
            sincronizarUsuarios(trama.usuarios);
            if (destinatarioActual) destinatarioActual = buscarUsuario(destinatarioActual.id) || destinatarioActual;
            notificarCambioEstado();
            break;
        }

        case "USER_STATUS": {
            actualizarOInsertarUsuario(trama.usuario);
            if (destinatarioActual?.id === trama.usuario.id) destinatarioActual = buscarUsuario(trama.usuario.id);
            notificarCambioEstado();
            break;
        }

        case "SENT": {
            if (!trama.clientTempId) {
                ultimoIntentoDiagnostico =
                    "Confirmacion SENT sin clientTempId ignorada.";
                notificarCambioEstado();
                break;
            }
            clearTimeout(confirmaciones.get(trama.clientTempId));
            confirmaciones.delete(trama.clientTempId);
            confirmarMensajeEnviado({
                clientTempId: trama.clientTempId,
                servidorId: trama.idMensaje,
                estado: trama.estado,
                fechaHora: trama.fechaHora
            });
            notificarCambioEstado();
            break;
        }

        case "MESSAGE": {
            if (usuarioActual === null) {
                break;
            }

            actualizarOInsertarUsuario({
                id: trama.remitenteId,
                nombre: trama.nombreRemitente,
                estado: "Conectado"
            });

            const yaRegistrado = obtenerMensajes().some(
                item => item.servidorId === trama.idMensaje
            );
            const idConv = calcularIdConversacionPar(
                usuarioActual.id,
                trama.remitenteId
            );

            registrarMensajeRemoto({
                servidorId: trama.idMensaje,
                remitenteId: trama.remitenteId,
                destinatarioId: usuarioActual.id,
                contenido: trama.contenido,
                conversacionId: idConv,
                fechaHora: trama.fechaHora,
                estado: trama.estado
            });

            enviarAlServidor(construirAckDelivered(trama.idMensaje));

            if (!yaRegistrado) {
                agregarNotificacion(
                    "mensaje",
                    "Nuevo mensaje de " +
                        trama.nombreRemitente +
                        ": " +
                        trama.contenido
                );
            }

            notificarCambioEstado();
            break;
        }

        case "MESSAGE_STATUS": {
            actualizarEstadoPorServidorId(trama.idMensaje, trama.estado);
            notificarCambioEstado();
            break;
        }

        case "HISTORY_START": {
            cargandoHistorial = true;
            notificarCambioEstado();
            break;
        }

        case "HISTORY_ITEM": {
            const idConv = calcularIdConversacionPar(
                trama.remitenteId,
                trama.destinatarioId
            );

            registrarMensajeRemoto({
                servidorId: trama.idMensaje,
                remitenteId: trama.remitenteId,
                destinatarioId: trama.destinatarioId,
                contenido: trama.contenido,
                conversacionId: idConv,
                fechaHora: trama.fechaHora,
                estado: trama.estado
            });

            if (
                usuarioActual !== null &&
                trama.destinatarioId === usuarioActual.id &&
                trama.estado === "Enviado"
            ) {
                enviarAlServidor(construirAckDelivered(trama.idMensaje));
            }

            notificarCambioEstado();
            break;
        }

        case "HISTORY_END":
        case "HISTORY_EMPTY": {
            cargandoHistorial = false;
            notificarCambioEstado();
            break;
        }

        case "ERROR": {
            cargandoHistorial = false;

            if (trama.codigo === "SESSION_EXPIRED") {
                limpiarConfirmaciones();
                tokenSesion = "";
                eliminarTokenAlmacenado();

                if (!requiereClave && ultimoIdentificadorLogin) {
                    ultimoIntentoDiagnostico =
                        "Sesion expirada; reautenticando automaticamente.";
                    enviarAlServidor(
                        construirLogin(ultimoIdentificadorLogin, "")
                    );
                    notificarCambioEstado();
                    break;
                }

                if (usuarioActual === null) {
                    globalThis.sessionStorage?.removeItem("wisp.pending");
                    globalThis.sessionStorage?.removeItem("wisp.activeContactId");
                }
                autenticado = false;
                sesionSocketLista = false;
            }

            ultimoError = trama.mensaje || "Error reportado por el servidor.";
            agregarNotificacion("error", ultimoError);
            notificarCambioEstado();
            break;
        }

        default: {
            ultimoIntentoDiagnostico = "Trama desconocida ignorada.";
            notificarCambioEstado();
            break;
        }
    }
}

function asegurarObservadoresConexion() {
    if (observadoresInstalados) {
        return;
    }

    establecerObservadoresConexion({
        alAbrir: () => {
            estadoRed = "Conectado";
            ultimoIntentoDiagnostico =
                "Conectado a " + obtenerDireccionServidor();

            if (loginPendiente !== null) {
                const { identificador, clave } = loginPendiente;
                loginPendiente = null;
                enviarAlServidor(construirLogin(identificador, clave));
            } else if (tokenSesion) {
                enviarAlServidor(construirResume(tokenSesion));
            }

            notificarCambioEstado();
        },
        alMensaje: datosCrudos => {
            manejarTramaServidor(datosCrudos);
        },
        alError: () => {
            cargandoHistorial = false;
            ultimoIntentoDiagnostico = "Error de transporte en WebSocket.";
            notificarCambioEstado();
        },
        alCerrar: ({ manual, reemplazada }) => {
            cargandoHistorial = false;
            sesionSocketLista = false;
            estadoRed = "Desconectado";

            if (reemplazada) {
                limpiarConfirmaciones();
                autenticado = false;
                tokenSesion = "";
                eliminarTokenAlmacenado();
                ultimoError = "Tu cuenta se abrió en otra pestaña. Inicia sesión para volver aquí.";
            }

            if (manual) {
                ultimoIntentoDiagnostico = "Conexion cerrada manualmente.";
            } else {
                marcarPendientesRedComoError();
                ultimoIntentoDiagnostico = "Conexion interrumpida.";
            }

            notificarCambioEstado();
        },
        alReintentar: ({ intento, esperaMs }) => {
            estadoRed = "Reconectando";
            ultimoIntentoDiagnostico =
                "Reintentando conexion (" +
                intento +
                "/" +
                MAX_INTENTOS_RECONEXION +
                ") en " +
                esperaMs / 1000 +
                "s.";
            notificarCambioEstado();
        },
        alAgotarReintentos: () => {
            estadoRed = "SinConexion";
            ultimoError = "No fue posible reconectar con el servidor.";
            ultimoIntentoDiagnostico =
                "Se agotaron los intentos de reconexion.";
            notificarCambioEstado();
        }
    });

    observadoresInstalados = true;
}

/*
 * Inicializa observadores de red, configura el endpoint WS y abre la conexion.
 */
export function inicializarConexionServidor(direccionWs) {
    asegurarObservadoresConexion();

    if (!tokenSesion) {
        tokenSesion = leerTokenAlmacenado();
    }

    const direccionPrevia = obtenerDireccionServidor();
    if (
        direccionPrevia &&
        direccionPrevia !== direccionWs &&
        obtenerEstadoConexion() !== "Desconectado"
    ) {
        desconectarServidor();
    }

    if (!configurarServidor(direccionWs)) {
        ultimoError = "Direccion WebSocket invalida.";
        ultimoIntentoDiagnostico = "URL WebSocket rechazada.";
        notificarCambioEstado();
        return false;
    }

    if (obtenerEstadoConexion() === "Conectado") {
        estadoRed = "Conectado";
        notificarCambioEstado();
        return true;
    }

    estadoRed = "Conectando";
    ultimoIntentoDiagnostico = "Conectando a " + direccionWs;
    const iniciado = conectarServidor();
    notificarCambioEstado();
    return iniciado;
}

/*
 * Autentica al usuario en el servidor o encola el LOGIN hasta que abra el socket.
 */
export function autenticarEnServidor(identificadorUsuario, clave = "") {
    const identificadorLimpio = String(identificadorUsuario || "").trim();
    if (!identificadorLimpio) {
        ultimoError = "El identificador de usuario es obligatorio.";
        notificarCambioEstado();
        return false;
    }

    asegurarObservadoresConexion();
    ultimoError = null;
    ultimoIdentificadorLogin = identificadorLimpio;

    if (obtenerEstadoConexion() === "Conectado") {
        estadoRed = "Conectado";
        loginPendiente = null;
        enviarAlServidor(construirLogin(identificadorLimpio, clave));
        notificarCambioEstado();
        return true;
    }

    loginPendiente = {
        identificador: identificadorLimpio,
        clave: String(clave)
    };

    if (
        obtenerEstadoConexion() === "Desconectado" &&
        obtenerDireccionServidor()
    ) {
        reiniciarIntentos();
        estadoRed = "Conectando";
        conectarServidor();
    }

    notificarCambioEstado();
    return true;
}

export function registrarEnServidor(nombre, clave) {
    if (!/^[A-Za-z][A-Za-z0-9_]{2,49}$/.test(nombre) || clave.length < 12 || clave.length > 128) {
        ultimoError = "Usuario: 3–50 letras, números o guion bajo. Contraseña: 12–128 caracteres.";
        notificarCambioEstado();
        return false;
    }
    if (obtenerEstadoConexion() !== "Conectado") {
        ultimoError = "Conecta con el servidor antes de registrarte.";
        notificarCambioEstado();
        return false;
    }
    ultimoError = null;
    return enviarAlServidor(`REGISTER|${codificarBase64Url(nombre)}|${codificarBase64Url(clave)}`);
}

/*
 * Selecciona un contacto y solicita el historial de conversacion al servidor.
 */
export function abrirConversacionRed(idContacto) {
    if (usuarioActual === null) {
        ultimoError = "Inicia sesion antes de seleccionar un contacto.";
        notificarCambioEstado();
        return false;
    }

    const contacto = buscarUsuario(Number(idContacto));
    if (!contacto || contacto.id === usuarioActual.id) {
        ultimoError = "El contacto seleccionado no es valido.";
        notificarCambioEstado();
        return false;
    }

    destinatarioActual = contacto;
    conversacionActiva = calcularIdConversacionPar(
        usuarioActual.id,
        contacto.id
    );
    ultimoError = null;

    if (
        sesionSocketLista && estadoRed === "Conectado" &&
        obtenerEstadoConexion() === "Conectado"
    ) {
        cargandoHistorial = true;
        enviarAlServidor(construirHistory(contacto.id));
    } else {
        cargandoHistorial = false;
    }

    notificarCambioEstado();
    return true;
}

/*
 * Envia un mensaje por la red o lo registra en estado Error si no hay conexion activa.
 */
export function enviarMensajeRed(contenido) {
    if (
        usuarioActual === null ||
        destinatarioActual === null ||
        conversacionActiva === null
    ) {
        ultimoError = "Selecciona un contacto antes de enviar mensajes.";
        notificarCambioEstado();
        return null;
    }

    const clientTempId = "wisp-" + PREFIJO_TEMP_ID + "-" + ++contadorTempId;
    const conectado =
        sesionSocketLista && estadoRed === "Conectado" && obtenerEstadoConexion() === "Conectado";
    const estadoInicial = conectado ? "Pendiente" : "Error";

    const mensaje = crearMensajeConTempId(
        usuarioActual.id,
        destinatarioActual.id,
        contenido,
        conversacionActiva,
        clientTempId,
        estadoInicial
    );

    if (mensaje === null) {
        ultimoError = "El mensaje debe contener entre 1 y 1000 caracteres.";
        notificarCambioEstado();
        return null;
    }

    if (conectado) {
        esperarConfirmacion(mensaje);
        enviarAlServidor(
            construirSend(
                destinatarioActual.id,
                mensaje.contenido,
                clientTempId
            )
        );
    } else {
        ultimoError =
            "No hay conexion activa. Puedes reintentar el mensaje al reconectar.";
    }

    notificarCambioEstado();
    return mensaje;
}

/*
 * Reintenta el envio de un mensaje fallido reutilizando exactamente su clientTempId.
 */
export function reintentarMensajeRed(idLocal) {
    const mensaje = obtenerMensajes().find(
        item => item.id === Number(idLocal)
    );
    if (!mensaje || mensaje.servidorId !== null) {
        return false;
    }

    if (
        !sesionSocketLista || estadoRed !== "Conectado" ||
        obtenerEstadoConexion() !== "Conectado"
    ) {
        cambiarEstadoMensaje(mensaje.id, "Error");
        ultimoError = "No hay conexion activa para reintentar el mensaje.";
        notificarCambioEstado();
        return false;
    }

    cambiarEstadoMensaje(mensaje.id, "Pendiente");
    esperarConfirmacion(mensaje);
    ultimoError = null;
    enviarAlServidor(
        construirSend(
            mensaje.destinatarioId,
            mensaje.contenido,
            mensaje.clientTempId
        )
    );
    notificarCambioEstado();
    return true;
}

/*
 * Solicita la lista actualizada de contactos al servidor.
 */
export function solicitarContactosRed() {
    if (
        !sesionSocketLista || estadoRed !== "Conectado" ||
        obtenerEstadoConexion() !== "Conectado"
    ) {
        return false;
    }
    return enviarAlServidor(construirUsers());
}

/*
 * Marca todas las notificaciones pendientes como leidas.
 */
export function marcarTodasNotificacionesLeidas() {
    const marcadas = marcarTodasComoLeidas();
    notificarCambioEstado();
    return marcadas;
}

/*
 * Limpia el ultimo error registrado en la sesion.
 */
export function limpiarUltimoError() {
    ultimoError = null;
    notificarCambioEstado();
}

/*
 * Envia LOGOUT si aplica, cierra el socket y limpia las credenciales de sesion.
 */
export function cerrarSesionRed() {
    limpiarConfirmaciones();
    globalThis.sessionStorage?.removeItem("wisp.pending");
    globalThis.sessionStorage?.removeItem("wisp.activeContactId");
    if (obtenerEstadoConexion() === "Conectado") {
        enviarAlServidor(construirLogout());
    }

    desconectarServidor();
    reiniciarIntentos();
    eliminarTokenAlmacenado();

    autenticado = false;
    sesionSocketLista = false;
    limpiarTodosLosMensajes();
    limpiarNotificaciones();
    restablecerUsuariosPorDefecto();
    usuarioActual = null;
    destinatarioActual = null;
    conversacionActiva = null;
    cargandoHistorial = false;
    tokenSesion = "";
    ultimoIdentificadorLogin = "";
    loginPendiente = null;
    ultimoError = null;
    estadoRed = "Desconectado";
    ultimoIntentoDiagnostico = "Sesion cerrada.";
    globalThis.sessionStorage?.removeItem("wisp.pending");

    notificarCambioEstado();
}

/*
 * Restaura por completo el estado en memoria de la aplicacion y sus almacenes.
 */
export function reiniciarEstadoAplicacion() {
    limpiarConfirmaciones();
    globalThis.sessionStorage?.removeItem("wisp.pending");
    globalThis.sessionStorage?.removeItem("wisp.activeContactId");
    desconectarServidor();
    reiniciarIntentos();
    restablecerUsuariosPorDefecto();
    limpiarTodosLosMensajes();
    limpiarNotificaciones();
    eliminarTokenAlmacenado();

    usuarioActual = null;
    destinatarioActual = null;
    conversacionActiva = null;
    estadoRed = "Desconectado";
    requiereClave = false;
    autenticado = false;
    sesionSocketLista = false;
    cargandoHistorial = false;
    tokenSesion = "";
    ultimoIdentificadorLogin = "";
    loginPendiente = null;
    ultimoError = null;
    ultimoIntentoDiagnostico = null;
    contadorTempId = 0;

    notificarCambioEstado();
}

// =========================================================================
// CONTRATO BASE COMPATIBLE (app.test.js)
// =========================================================================

/*
 * Inicia la sesion local de un usuario.
 */
export function iniciarSesion(idUsuario) {
    const usuario = buscarUsuario(idUsuario);

    if (usuario === undefined) {
        return false;
    }

    usuarioActual = usuario;

    agregarNotificacion("sesion", "Bienvenido a Wisp, " + usuario.nombre);

    return true;
}

/*
 * Selecciona un contacto local para conversar.
 */
export function seleccionarContacto(idUsuario) {
    if (usuarioActual === null) {
        return false;
    }

    const destinatario = buscarUsuario(idUsuario);

    if (destinatario === undefined || destinatario.id === usuarioActual.id) {
        return false;
    }

    destinatarioActual = destinatario;
    conversacionActiva = calcularIdConversacionPar(
        usuarioActual.id,
        destinatario.id
    );

    return true;
}

/*
 * Envia un mensaje local en la conversacion activa.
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
 * Devuelve la informacion basica de la sesion actual.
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
    const configuracionCorrecta = configurarServidor(direccion);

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
