/*
 * Wisp Messenger
 * Punto de entrada de la interfaz web
 */

import * as appModulo from "./app.js";
import { montarVistaWisp } from "./ui/view.js";

const PUERTO_WS_POR_DEFECTO = 8080;

export function construirUrlServidorWs(win, puerto = PUERTO_WS_POR_DEFECTO) {
    const host = win?.location?.hostname || "127.0.0.1";
    const protocolo = win?.location?.protocol === "https:" ? "wss" : "ws";
    return `${protocolo}://${host}:${puerto}`;
}

export async function cargarConfiguracionRemota(fetchFn) {
    if (typeof fetchFn !== "function") {
        return { wsPort: PUERTO_WS_POR_DEFECTO, authRequired: false };
    }

    try {
        const respuesta = await fetchFn("/api/config", {
            headers: { Accept: "application/json" }
        });
        if (!respuesta || !respuesta.ok) {
            return { wsPort: PUERTO_WS_POR_DEFECTO, authRequired: false };
        }
        const datos = await respuesta.json();
        const puerto = Number(datos?.wsPort);
        return {
            wsPort:
                Number.isInteger(puerto) && puerto > 0
                    ? puerto
                    : PUERTO_WS_POR_DEFECTO,
            authRequired: Boolean(datos?.authRequired)
        };
    } catch {
        return { wsPort: PUERTO_WS_POR_DEFECTO, authRequired: false };
    }
}

export async function iniciarWispWeb(entorno = {}) {
    const doc = entorno.doc ?? globalThis.document;
    const win = entorno.win ?? globalThis.window;
    const fetchFn = entorno.fetchFn ?? globalThis.fetch;
    const apiApp = entorno.apiApp ?? appModulo;

    if (!doc || !doc.getElementById("wisp-app-root")) {
        return null;
    }

    const config = await cargarConfiguracionRemota(fetchFn);
    const wsUrl = construirUrlServidorWs(win, config.wsPort);
    const vista = montarVistaWisp(doc, apiApp, {
        urlWsInicial: wsUrl,
        requiereClaveInicial: config.authRequired
    });
    apiApp.inicializarConexionServidor(wsUrl);

    return { wsUrl, config, vista };
}

iniciarWispWeb();
