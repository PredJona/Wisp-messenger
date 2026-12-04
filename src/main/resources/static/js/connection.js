
/*
 * Wisp Messenger
 * Modulo: Conexion y reconexion con el servidor.
 */

import {
    registrarIntento,
    reiniciarIntentos,
    obtenerTiempoEspera,
    puedeReconectar
} from "./reconnection.js";


let conexion = null;
let estadoConexion = "Desconectado";
let direccionServidor = null;

let reconexionProgramada = false;
let cierreManual = false;
let temporizador = null;
const ignorar = () => {};
let observadores = { abrir: ignorar, mensaje: ignorar, cerrar: ignorar, error: ignorar };

export function observarConexion(nuevos) {
    observadores = nuevos;
}


// Configura la direccion del servidor.
export function configurarServidor(direccion) {

    if (
        !direccion ||
        (!direccion.startsWith("ws://") &&
            !direccion.startsWith("wss://"))
    ) {
        return false;
    }

    direccionServidor = direccion;

    return true;
}


// Inicia la conexion.
export function conectarServidor() {

    if (!direccionServidor) {
        console.error("Servidor no configurado.");
        return false;
    }

    if (
        conexion &&
        (conexion.readyState === WebSocket.OPEN ||
            conexion.readyState === WebSocket.CONNECTING)
    ) {
        return false;
    }

    cierreManual = false;
    estadoConexion = "Conectando";

    try {

        const socket = new WebSocket(direccionServidor);
        conexion = socket;

        conexion.onopen = () => {
            if (conexion !== socket) {
                return;
            }

            estadoConexion = "Conectado";

            reiniciarIntentos();

            console.log("Conexion establecida con Wisp.");
            observadores.abrir();
        };


        conexion.onmessage = (evento) => {
            if (conexion !== socket) {
                return;
            }

            observadores.mensaje(evento.data);

        };


        conexion.onerror = (error) => {
            if (conexion !== socket) {
                return;
            }

            console.error("Error en la conexion:", error);
            observadores.error(error);

        };


        conexion.onclose = () => {
            if (conexion !== socket) {
                return;
            }

            estadoConexion = "Desconectado";

            conexion = null;

            console.log("Conexion cerrada.");
            observadores.cerrar();

            if (!cierreManual) {
                programarReconexion();
            }

        };

        return true;

    } catch (error) {

        estadoConexion = "Desconectado";

        console.error(
            "No se pudo conectar:",
            error
        );

        programarReconexion();

        return false;
    }
}


// Programa un nuevo intento automatico.
function programarReconexion() {

    if (reconexionProgramada || cierreManual) {
        return;
    }

    if (!puedeReconectar()) {

        console.log(
            "Se alcanzo el limite de reconexiones."
        );

        return;
    }

    if (!registrarIntento()) {
        return;
    }

    reconexionProgramada = true;

    console.log(
        "Nueva conexion en " +
        obtenerTiempoEspera() / 1000 +
        " segundos."
    );

    temporizador = setTimeout(() => {

        reconexionProgramada = false;
        temporizador = null;

        conectarServidor();

    }, obtenerTiempoEspera());

}


// Envia informacion al servidor.
export function enviarAlServidor(datos) {

    if (
        !conexion ||
        conexion.readyState !== WebSocket.OPEN
    ) {
        console.error("No hay conexion disponible.");
        return false;
    }

    conexion.send(typeof datos === "string" ? datos : JSON.stringify(datos));

    return true;
}


// Consulta el estado de la conexion.
export function obtenerEstadoConexion() {
    return estadoConexion;
}


// Cierra la conexion manualmente.
export function desconectarServidor() {

    cierreManual = true;

    if (temporizador !== null) {
        clearTimeout(temporizador);
        temporizador = null;
    }

    reconexionProgramada = false;

    if (conexion) {
        const socket = conexion;
        conexion = null;
        socket.close();
    }

    estadoConexion = "Desconectado";

    console.log("Conexion cerrada manualmente.");
    observadores.cerrar();
    reiniciarIntentos();
}
