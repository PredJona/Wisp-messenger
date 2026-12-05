import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { instalarWebSocketSimulado } from "./socket-simulado.js";

let app;
beforeEach(async () => {
    vi.resetModules();
    app = await import("../../src/main/resources/static/js/app.js");
    const { sincronizarUsuarios } = await import("../../src/main/resources/static/js/users.js");
    sincronizarUsuarios([
        { id: 1, nombre: "Adriana", estado: "Conectado" },
        { id: 2, nombre: "Angela", estado: "Conectado" },
        { id: 3, nombre: "Ernesto", estado: "Desconectado" }
    ]);
});
afterEach(() => vi.unstubAllGlobals());

it("exige una sesión y un contacto válido antes de preparar mensajes", () => {
    expect(app.obtenerEstadoAplicacion()).toEqual({
        usuarioActual: null, destinatarioActual: null, conversacionActiva: null, conexion: "Desconectado"
    });
    expect(app.seleccionarContacto(2)).toBe(false);
    expect(app.enviarMensajeActual("Hola")).toBeNull();
    expect(app.obtenerConversacionActual()).toEqual([]);
    expect(app.iniciarSesion(999)).toBe(false);
    expect(app.consultarNotificaciones()).toEqual([]);
    expect(app.iniciarSesion(1)).toBe(true);
    expect(app.seleccionarContacto(1)).toBe(false);
    expect(app.seleccionarContacto(999)).toBe(false);
    expect(app.enviarMensajeActual("Hola")).toBeNull();
    expect(app.obtenerEstadoAplicacion().destinatarioActual).toBeNull();
});

it("coordina contactos, sesión, almacenamiento local y notificaciones", () => {
    const contactos = app.consultarContactos();
    expect(contactos.map(contacto => contacto.id)).toEqual([1, 2, 3]);
    app.iniciarSesion(1);
    expect(app.seleccionarContacto(2)).toBe(true);
    expect(app.obtenerEstadoAplicacion()).toMatchObject({
        usuarioActual: contactos[0], destinatarioActual: contactos[1]
    });
    expect(app.enviarMensajeActual("   ")).toBeNull();
    expect(app.obtenerConversacionActual()).toEqual([]);
    const mensaje = app.enviarMensajeActual(" Hola Angela! ");
    expect(mensaje).toMatchObject({
        remitenteId: 1, destinatarioId: 2, contenido: "Hola Angela!", estado: "Pendiente",
        conversacionId: app.obtenerEstadoAplicacion().conversacionActiva
    });
    expect(app.obtenerConversacionActual()).toEqual([mensaje]);
    expect(app.consultarNotificaciones()).toMatchObject([
        { tipo: "sesion", mensaje: "Bienvenido a Wisp, Adriana" },
        { tipo: "mensaje", mensaje: "Mensaje preparado para Angela" }
    ]);
    app.seleccionarContacto(3);
    expect(app.obtenerConversacionActual()).toEqual([]);
    app.iniciarSesion(2);
    app.seleccionarContacto(1);
    expect(app.obtenerConversacionActual()).toEqual([mensaje]);
});

it("coordina el envío explícito y el cierre de un WebSocket simulado", () => {
    const sockets = instalarWebSocketSimulado();
    expect(app.conectarWisp("http://example.invalid")).toBe(false);
    expect(app.enviarDatos({ tipo: "saludo" })).toBe(false);
    expect(app.conectarWisp("wss://example.invalid")).toBe(true);
    expect(sockets).toHaveLength(1);
    sockets[0].abrir();
    expect(app.obtenerEstadoAplicacion().conexion).toBe("Conectado");
    expect(app.enviarDatos({ tipo: "saludo" })).toBe(true);
    expect(sockets[0].send).toHaveBeenCalledExactlyOnceWith(JSON.stringify({ tipo: "saludo" }));
    app.cerrarWisp();
    expect(app.obtenerEstadoAplicacion().conexion).toBe("Desconectado");
});
