import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { instalarWebSocketSimulado } from "./socket-simulado.js";

let conexion;
let reintentos;
let sockets;
beforeEach(async () => {
    vi.resetModules();
    vi.useFakeTimers();
    sockets = instalarWebSocketSimulado();
    conexion = await import("../../src/main/resources/static/js/connection.js");
    reintentos = await import("../../src/main/resources/static/js/reconnection.js");
});
afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
});

it("exige configurar una dirección WebSocket para conectar o enviar", () => {
    expect(conexion.obtenerEstadoConexion()).toBe("Desconectado");
    expect(conexion.configurarServidor(null)).toBe(false);
    expect(conexion.configurarServidor("https://example.invalid")).toBe(false);
    expect(conexion.conectarServidor()).toBe(false);
    expect(conexion.enviarAlServidor({ tipo: "mensaje" })).toBe(false);
    expect(sockets).toHaveLength(0);
});

it("impide conexiones duplicadas y envía JSON únicamente cuando el socket está abierto", () => {
    expect(conexion.configurarServidor("wss://example.invalid")).toBe(true);
    expect(conexion.conectarServidor()).toBe(true);
    expect(sockets[0].url).toBe("wss://example.invalid");
    expect(conexion.obtenerEstadoConexion()).toBe("Conectando");
    expect(conexion.conectarServidor()).toBe(false);
    const datos = { contenido: "Hola" };
    expect(conexion.enviarAlServidor(datos)).toBe(false);
    sockets[0].abrir();
    expect(conexion.obtenerEstadoConexion()).toBe("Conectado");
    expect(conexion.conectarServidor()).toBe(false);
    expect(conexion.enviarAlServidor(datos)).toBe(true);
    expect(sockets[0].send).toHaveBeenCalledExactlyOnceWith(JSON.stringify(datos));
    conexion.desconectarServidor();
    expect(conexion.obtenerEstadoConexion()).toBe("Desconectado");
    expect(vi.getTimerCount()).toBe(0);
});

it("reintenta a los tres segundos y reinicia el contador tras una apertura", () => {
    conexion.configurarServidor("ws://example.invalid");
    conexion.conectarServidor();
    sockets[0].close();
    expect(reintentos.obtenerIntentosReconexion()).toBe(1);
    expect(reintentos.obtenerTiempoEspera()).toBe(3000);
    vi.advanceTimersByTime(2999);
    expect(sockets).toHaveLength(1);
    vi.advanceTimersByTime(1);
    expect(sockets).toHaveLength(2);
    sockets[1].abrir();
    expect(reintentos.obtenerIntentosReconexion()).toBe(0);
});

it("detiene la reconexión al agotar cinco intentos consecutivos", () => {
    conexion.configurarServidor("ws://example.invalid");
    conexion.conectarServidor();
    for (let intento = 1; intento <= 5; intento++) {
        sockets.at(-1).close();
        expect(reintentos.obtenerIntentosReconexion()).toBe(intento);
        vi.advanceTimersByTime(3000);
        expect(sockets).toHaveLength(intento + 1);
    }
    sockets.at(-1).close();
    expect(reintentos.puedeReconectar()).toBe(false);
    expect(reintentos.registrarIntento()).toBe(false);
    expect(reintentos.obtenerIntentosReconexion()).toBe(5);
    expect(vi.getTimerCount()).toBe(0);
    vi.advanceTimersByTime(30_000);
    expect(sockets).toHaveLength(6);
});

it("cancela el reintento pendiente si el usuario se desconecta", () => {
    conexion.configurarServidor("ws://example.invalid");
    conexion.conectarServidor();
    sockets[0].close();
    expect(vi.getTimerCount()).toBe(1);
    conexion.desconectarServidor();
    vi.advanceTimersByTime(3000);
    expect(vi.getTimerCount()).toBe(0);
    expect(sockets).toHaveLength(1);
});

it("programa un único reintento si falla el constructor de WebSocket", () => {
    vi.stubGlobal("WebSocket", class {
        constructor() { throw new Error("Error de conexión simulado"); }
    });
    conexion.configurarServidor("wss://example.invalid");
    expect(conexion.conectarServidor()).toBe(false);
    expect(conexion.obtenerEstadoConexion()).toBe("Desconectado");
    expect(conexion.conectarServidor()).toBe(false);
    expect(vi.getTimerCount()).toBe(1);
    expect(reintentos.obtenerIntentosReconexion()).toBe(1);
});
