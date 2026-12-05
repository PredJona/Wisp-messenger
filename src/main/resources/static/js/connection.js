/*
 * Wisp Messenger
 * Modulo: Conexion y reconexion con el servidor.
 */

import {
    registrarIntento,
    reiniciarIntentos,
    obtenerIntentosReconexion,
    obtenerTiempoEspera,
    puedeReconectar
} from "./reconnection.js";

let conexion = null;
let estadoConexion = "Desconectado";
let direccionServidor = null;

let reconexionProgramada = false;
let cierreManual = false;
let temporizador = null;

let observadores = {
    alAbrir: null,
    alMensaje: null,
    alCerrar: null,
    alError: null,
    alReintentar: null,
    alAgotarReintentos: null
};

// Registra observadores para eventos del ciclo de vida del socket.
export function establecerObservadoresConexion(nuevosObservadores = {}) {
    observadores = {
        alAbrir: nuevosObservadores?.alAbrir || null,
        alMensaje: nuevosObservadores?.alMensaje || null,
        alCerrar: nuevosObservadores?.alCerrar || null,
        alError: nuevosObservadores?.alError || null,
        alReintentar: nuevosObservadores?.alReintentar || null,
        alAgotarReintentos: nuevosObservadores?.alAgotarReintentos || null
    };
}

// Consulta la direccion WebSocket configurada actualmente.
export function obtenerDireccionServidor() {
    return direccionServidor;
}

// Configura la direccion del servidor.
export function configurarServidor(direccion) {
    if (
        !direccion ||
        (!direccion.startsWith("ws://") && !direccion.startsWith("wss://"))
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
        conexion = new WebSocket(direccionServidor);
        const socketActual = conexion;

        if (temporizador !== null) {
            clearTimeout(temporizador);
            temporizador = null;
            reconexionProgramada = false;
        }

        conexion.onopen = () => {
            if (conexion !== socketActual) return;
            estadoConexion = "Conectado";

            reiniciarIntentos();

            console.log("Conexion establecida con Wisp.");
            observadores.alAbrir?.();
        };

        conexion.onmessage = evento => {
            if (conexion !== socketActual) return;
            observadores.alMensaje?.(evento.data, evento);
        };

        conexion.onerror = error => {
            if (conexion !== socketActual) return;
            console.error("Error en la conexion:", error);
            observadores.alError?.(error);
        };

        conexion.onclose = evento => {
            if (conexion !== socketActual) return;
            const reemplazada = evento?.code === 4001;
            const fueManual = cierreManual || reemplazada;
            estadoConexion = "Desconectado";

            conexion = null;

            console.log("Conexion cerrada.");
            observadores.alCerrar?.({ manual: fueManual, reemplazada });

            if (!fueManual) {
                programarReconexion();
            }
        };

        return true;
    } catch (error) {
        estadoConexion = "Desconectado";

        console.error("No se pudo conectar:", error);
        observadores.alError?.(error);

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
        console.log("Se alcanzo el limite de reconexiones.");
        observadores.alAgotarReintentos?.();
        return;
    }

    registrarIntento();

    const esperaMs = obtenerTiempoEspera();
    const intentoActual = obtenerIntentosReconexion();
    reconexionProgramada = true;

    console.log("Nueva conexion en " + esperaMs / 1000 + " segundos.");
    observadores.alReintentar?.({
        intento: intentoActual,
        esperaMs
    });

    temporizador = setTimeout(() => {
        reconexionProgramada = false;
        temporizador = null;

        conectarServidor();
    }, esperaMs);
}

// Envia informacion al servidor (trama de texto directa o JSON serializado).
export function enviarAlServidor(datos) {
    if (!conexion || conexion.readyState !== WebSocket.OPEN) {
        console.error("No hay conexion disponible.");
        return false;
    }

    const carga = typeof datos === "string" ? datos : JSON.stringify(datos);
    try {
        conexion.send(carga);
        return true;
    } catch (error) {
        observadores.alError?.(error);
        return false;
    }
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
        const socketActual = conexion;
        conexion = null;
        socketActual.close();
    }

    estadoConexion = "Desconectado";
    observadores.alCerrar?.({ manual: true });

    console.log("Conexion cerrada manualmente.");
}
