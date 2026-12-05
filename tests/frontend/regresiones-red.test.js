import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { instalarWebSocketSimulado } from "./socket-simulado.js";
import { codificarBase64Url as b64 } from "../../src/main/resources/static/js/protocol.js";

let app;
let sockets;
function recibir(trama, socket = sockets.at(-1)) {
    socket.onmessage({ data: trama });
}
function iniciar() {
    app.inicializarConexionServidor("ws://localhost:8081");
    sockets.at(-1).abrir();
    app.autenticarEnServidor("Adriana");
    recibir(`LOGIN_OK|1|${b64("Adriana")}|token`);
    recibir(`USERS_LIST|1,${b64("Adriana")},Conectado;2,${b64("Angela")},Conectado`);
    app.abrirConversacionRed(2);
}
beforeEach(async () => {
    vi.resetModules();
    vi.useFakeTimers();
    sockets = instalarWebSocketSimulado();
    vi.stubGlobal("sessionStorage", undefined);
    app = await import("../../src/main/resources/static/js/app.js");
});
afterEach(() => {
    app.reiniciarEstadoAplicacion();
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
});

it("no ofrece contactos ficticios antes de recibir el catálogo del servidor", () => {
    expect(app.obtenerSnapshotRed().contactos).toEqual([]);
});

it("una sesión expirada no filtra mensajes ni reintenta pendientes de otra cuenta", () => {
    iniciar();
    app.enviarMensajeRed("Privado de A");
    recibir(`ERROR|SESSION_EXPIRED|${b64("Expirada")}`);
    recibir(`LOGIN_OK|3|${b64("Persona_C")}|token-c`);
    expect(app.obtenerSnapshotRed().mensajesActivos).toEqual([]);
    expect(app.obtenerSnapshotRed().destinatarioActual).toBeNull();
    expect(sockets[0].send.mock.calls.flat().filter(t => t.startsWith("SEND|"))).toHaveLength(1);
});

it("ignora un SENT sin identificador y conserva el mensaje pendiente", () => {
    iniciar();
    app.enviarMensajeRed("No confirmado");
    recibir("SENT|12|ENVIADO");
    expect(app.obtenerSnapshotRed().mensajesActivos[0].servidorId).toBeNull();
});

it("registra cuentas por el protocolo real y limita la espera de confirmación", () => {
    app.inicializarConexionServidor("ws://localhost:8081");
    sockets[0].abrir();
    expect(app.registrarEnServidor("Persona_A", "Clave segura 123")).toBe(true);
    expect(sockets[0].send).toHaveBeenCalledWith(`REGISTER|${b64("Persona_A")}|${b64("Clave segura 123")}`);
    recibir(`LOGIN_OK|1|${b64("Persona_A")}|token`);
    recibir(`USERS_LIST|2,${b64("Persona_B")},Conectado`);
    app.abrirConversacionRed(2);
    const pendiente = app.enviarMensajeRed("Confirmación perdida");
    vi.advanceTimersByTime(15000);
    expect(app.obtenerSnapshotRed().mensajesActivos[0].estado).toBe("Error");
    sockets[0].close();
    vi.advanceTimersByTime(3000);
    sockets[1].abrir();
    recibir(`LOGIN_OK|1|${b64("Persona_A")}|token`);
    expect(sockets[1].send).toHaveBeenCalledWith(`SEND|2|${b64("Confirmación perdida")}|${pendiente.clientTempId}`);
});

it("genera IDs temporales distintos incluso después de recargar el módulo", async () => {
    iniciar();
    const primero = app.enviarMensajeRed("Antes").clientTempId;
    app.cerrarSesionRed();
    vi.resetModules();
    app = await import("../../src/main/resources/static/js/app.js");
    iniciar();
    expect(app.enviarMensajeRed("Después").clientTempId).not.toBe(primero);
});

it("espera LOGIN_OK de RESUME antes de enviar o reintentar", () => {
    iniciar();
    sockets[0].close();
    vi.advanceTimersByTime(3000);
    sockets[1].abrir();
    const mensaje = app.enviarMensajeRed("Durante RESUME");
    expect(mensaje.estado).toBe("Error");
    expect(app.reintentarMensajeRed(mensaje.id)).toBe(false);
    expect(sockets[1].send.mock.calls.flat().filter(t => t.startsWith("SEND|"))).toEqual([]);
    recibir(`LOGIN_OK|1|${b64("Adriana")}|token-2`);
    expect(app.reintentarMensajeRed(mensaje.id)).toBe(true);
});

it("elimina mensajes y avisos de la cuenta anterior al cerrar sesión", async () => {
    iniciar();
    app.enviarMensajeRed("Privado de A");
    app.cerrarSesionRed();
    const mensajes = await import("../../src/main/resources/static/js/messages.js");
    expect(mensajes.obtenerMensajes()).toEqual([]);
    expect(app.obtenerSnapshotRed().notificaciones).toEqual([]);
    expect(app.obtenerSnapshotRed().contactos).toEqual([]);
});

it("fusiona un SENT tardío con el historial recuperado sin duplicar ni degradar entrega", () => {
    iniciar();
    const local = app.enviarMensajeRed("Persistido antes del corte");
    recibir(`HISTORY_ITEM|99|1|2|${b64(local.contenido)}|2026-12-04 10:00:00|ENTREGADO`);
    recibir(`SENT|99|ENVIADO|2026-12-04 10:00:00|${local.clientTempId}`);
    expect(app.obtenerSnapshotRed().mensajesActivos).toHaveLength(1);
    expect(app.obtenerSnapshotRed().mensajesActivos[0].estado).toBe("Entregado");
});

it("ignora eventos tardíos del socket reemplazado", async () => {
    const connection = await import("../../src/main/resources/static/js/connection.js");
    iniciar();
    const viejo = sockets[0];
    viejo.close = vi.fn(); // En el navegador close se completa asincrónicamente.
    app.inicializarConexionServidor("ws://localhost:9090");
    sockets[1].abrir();
    viejo.onclose();
    viejo.onopen();
    viejo.onmessage({ data: "LOGOUT_OK" });
    viejo.onerror(new Error("Error tardío"));
    expect(connection.obtenerEstadoConexion()).toBe("Conectado");
    expect(connection.enviarAlServidor("USERS")).toBe(true);
    expect(sockets[1].send).toHaveBeenLastCalledWith("USERS");
    expect(vi.getTimerCount()).toBe(0);
});
