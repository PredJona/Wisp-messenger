import { expect, it, vi } from "vitest";
import { codificar, decodificar, comandoEnvio, interpretar } from "../../src/main/resources/static/js/protocol.js";

it("codifica UTF-8 y delimitadores sin perder datos", () => {
    const original = "Panamá 🌿 | + /";
    expect(decodificar(codificar(original))).toBe(original);
    expect(comandoEnvio(2, original)).toBe("SEND|2|" + codificar(original));
});

it("interpreta todos los eventos del servidor y rechaza los desconocidos", () => {
    expect(interpretar("CONNECTED")).toEqual({ tipo: "CONNECTED" });
    expect(interpretar("LOGIN_OK|1|QQ")).toEqual({ tipo: "LOGIN_OK", id: 1, nombre: "A" });
    expect(interpretar("CONTACTS|1,QQ,1|2,Qg,0").usuarios).toEqual([
        { id: 1, nombre: "A", estado: "Conectado" },
        { id: 2, nombre: "B", estado: "Desconectado" }
    ]);
    expect(interpretar("CONTACTS").usuarios).toEqual([]);
    for (const tipo of ["SENT", "MESSAGE", "HISTORY_ITEM"]) {
        expect(interpretar(tipo + "|3|1|2|SG9sYQ|2026-12-04|ENVIADO")).toEqual({
            tipo, mensaje: { id: 3, remitenteId: 1, destinatarioId: 2, contenido: "Hola",
                fechaHora: "2026-12-04", estado: "ENVIADO" }
        });
    }
    for (const tipo of ["HISTORY_START", "HISTORY_END"]) {
        expect(interpretar(tipo + "|2")).toEqual({ tipo, contacto: 2 });
    }
    expect(interpretar("ERROR|QQ")).toEqual({ tipo: "ERROR", detalle: "A" });
    expect(() => interpretar("INVALID")).toThrow();
});

it("reemplaza catálogo y reconcilia mensajes por ID sin duplicar", async () => {
    vi.resetModules();
    const users = await import("../../src/main/resources/static/js/users.js");
    const msg = await import("../../src/main/resources/static/js/messages.js");
    const app = await import("../../src/main/resources/static/js/app.js");
    users.sincronizarUsuarios([{ id: 7, nombre: "A", estado: "Conectado" }, { id: 8, nombre: "B", estado: "Conectado" }]);
    expect(app.iniciarSesion(7)).toBe(true);
    expect(app.seleccionarContacto(8)).toBe(true);
    const m = { id: 14, contenido: "Hola", conversacionId: app.idConversacionLocal(7, 8) };
    msg.sincronizarMensaje(m);
    msg.sincronizarMensaje({ ...m, contenido: "Confirmado" });
    expect(app.obtenerConversacionActual()).toEqual([{ ...m, contenido: "Confirmado" }]);
    msg.reiniciarMensajes();
    expect(app.obtenerConversacionActual()).toEqual([]);
    app.reiniciarSesionLocal();
    expect(app.obtenerEstadoAplicacion().usuarioActual).toBeNull();
});

it("expone eventos de conexión y envío del protocolo de texto", async () => {
    vi.resetModules();
    const { instalarWebSocketSimulado } = await import("./socket-simulado.js");
    const sockets = instalarWebSocketSimulado();
    const c = await import("../../src/main/resources/static/js/connection.js");
    const o = { abrir: vi.fn(), mensaje: vi.fn(), cerrar: vi.fn(), error: vi.fn() };
    c.observarConexion(o);
    c.configurarServidor("ws://example.invalid");
    c.conectarServidor();
    sockets[0].abrir();
    sockets[0].onmessage({ data: "CONNECTED" });
    sockets[0].onerror(new Error("prueba"));
    expect(o.abrir).toHaveBeenCalledOnce();
    expect(o.mensaje).toHaveBeenCalledWith("CONNECTED");
    expect(o.error).toHaveBeenCalledOnce();
    expect(c.enviarAlServidor("LOGIN|1")).toBe(true);
    expect(sockets[0].send).toHaveBeenCalledWith("LOGIN|1");
    c.desconectarServidor();
    expect(o.cerrar).toHaveBeenCalledOnce();
    vi.unstubAllGlobals();
});

it("ignora eventos tardíos de un socket sustituido sin cerrar la sesión nueva", async () => {
    vi.resetModules();
    vi.useFakeTimers();
    const { instalarWebSocketSimulado } = await import("./socket-simulado.js");
    const sockets = instalarWebSocketSimulado();
    const c = await import("../../src/main/resources/static/js/connection.js");
    const o = { abrir: vi.fn(), mensaje: vi.fn(), cerrar: vi.fn(), error: vi.fn() };
    try {
        c.observarConexion(o);
        c.configurarServidor("ws://example.invalid");
        c.conectarServidor();
        const antiguo = sockets[0];
        antiguo.abrir();
        antiguo.close();
        expect(o.cerrar).toHaveBeenCalledOnce();
        vi.advanceTimersByTime(3000);
        const actual = sockets[1];
        actual.abrir();
        antiguo.onopen();
        antiguo.onmessage({ data: "CONNECTED" });
        antiguo.onerror(new Error("evento obsoleto"));
        antiguo.onclose();
        expect(c.obtenerEstadoConexion()).toBe("Conectado");
        expect(o.abrir).toHaveBeenCalledTimes(2);
        expect(o.cerrar).toHaveBeenCalledOnce();
        expect(o.mensaje).not.toHaveBeenCalled();
        expect(o.error).not.toHaveBeenCalled();
        expect(c.enviarAlServidor("LOGIN|2")).toBe(true);
        expect(actual.send).toHaveBeenCalledOnce();
        expect(vi.getTimerCount()).toBe(0);
        c.desconectarServidor();
        expect(o.cerrar).toHaveBeenCalledTimes(2);
    } finally {
        vi.clearAllTimers();
        vi.useRealTimers();
        vi.unstubAllGlobals();
    }
});

it("permite cancelar la reconexión desde el observador de cierre", async () => {
    vi.resetModules();
    vi.useFakeTimers();
    const { instalarWebSocketSimulado } = await import("./socket-simulado.js");
    const sockets = instalarWebSocketSimulado();
    const c = await import("../../src/main/resources/static/js/connection.js");
    const o = { abrir: vi.fn(), mensaje: vi.fn(), cerrar: vi.fn(() => {
        if (o.cerrar.mock.calls.length === 1) {
            c.desconectarServidor();
        }
    }), error: vi.fn() };
    try {
        c.observarConexion(o);
        c.configurarServidor("ws://example.invalid");
        c.conectarServidor();
        sockets[0].abrir();
        sockets[0].close();
        expect(c.obtenerEstadoConexion()).toBe("Desconectado");
        vi.advanceTimersByTime(30_000);
        expect(sockets).toHaveLength(1);
        expect(vi.getTimerCount()).toBe(0);
    } finally {
        vi.clearAllTimers();
        vi.useRealTimers();
        vi.unstubAllGlobals();
    }
});
