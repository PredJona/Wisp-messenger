import { describe, expect, it } from "vitest";
import {
    codificarBase64Url,
    decodificarBase64Url,
    normalizarEstado,
    construirLogin,
    construirResume,
    construirLogout,
    construirUsers,
    construirSend,
    construirHistory,
    construirAckDelivered,
    parsearTramaServidor
} from "../../src/main/resources/static/js/protocol.js";

describe("codificacion Base64URL pura (UTF-8 y Unicode)", () => {
    it.each([
        ["", ""],
        ["a", "YQ"],
        ["ab", "YWI"],
        ["abc", "YWJj"],
        ["abcd", "YWJjZA"],
        ["¡Hola WISP! 🚀💬🔥 ñandú", null],
        ["パイプ|区切り;コンマ,改行\nテスト", null]
    ])("codifica y decodifica de forma reversible %j", (original, esperado) => {
        const codificado = codificarBase64Url(original);
        if (esperado !== null) {
            expect(codificado).toBe(esperado);
        }
        expect(codificado).not.toContain("=");
        expect(codificado).not.toContain("+");
        expect(codificado).not.toContain("/");
        expect(decodificarBase64Url(codificado)).toBe(original);
    });

    it("maneja valores nulos, relleno opcional y rechaza entradas corruptas", () => {
        expect(codificarBase64Url(null)).toBe("");
        expect(codificarBase64Url(undefined)).toBe("");
        expect(decodificarBase64Url("")).toBe("");
        expect(decodificarBase64Url(null)).toBe("");
        expect(decodificarBase64Url("   ===")).toBe("");
        expect(decodificarBase64Url("YWI=")).toBe("ab");
        expect(decodificarBase64Url("YQ==")).toBe("a");
        expect(() => decodificarBase64Url("abcde")).toThrow();
        expect(() => decodificarBase64Url("ab$c")).toThrow();
        expect(() => decodificarBase64Url("abñc")).toThrow();
    });

    it("normaliza todos los estados del protocolo y valores desconocidos", () => {
        expect(normalizarEstado("ENVIADO")).toBe("Enviado");
        expect(normalizarEstado("ENTREGADO")).toBe("Entregado");
        expect(normalizarEstado("PENDIENTE")).toBe("Pendiente");
        expect(normalizarEstado("NO_ENTREGADO")).toBe("Error");
        expect(normalizarEstado("No entregado")).toBe("Error");
        expect(normalizarEstado("")).toBe("Pendiente");
        expect(normalizarEstado("OTRO")).toBe("Pendiente");
    });
});

describe("constructores de tramas Cliente -> Servidor", () => {
    it("construye todos los comandos del protocolo con el formato exacto", () => {
        expect(construirLogin(" Adriana ")).toBe(
            "LOGIN|" + codificarBase64Url("Adriana") + "|"
        );
        expect(construirLogin("Adriana", "clave!123")).toBe(
            "LOGIN|" +
                codificarBase64Url("Adriana") +
                "|" +
                codificarBase64Url("clave!123")
        );
        expect(construirResume("  tok-xyz  ")).toBe("RESUME|tok-xyz");
        expect(construirLogout()).toBe("LOGOUT");
        expect(construirUsers()).toBe("USERS");
        expect(construirSend(2, "Hola 👋", "tmp-7")).toBe(
            "SEND|2|" + codificarBase64Url("Hola 👋") + "|tmp-7"
        );
        expect(construirSend(2, "Hola")).toBe(
            "SEND|2|" + codificarBase64Url("Hola") + "|"
        );
        expect(construirHistory("3")).toBe("HISTORY|3");
        expect(construirAckDelivered("42")).toBe("ACK_DELIVERED|42");
    });
});

describe("parsearTramaServidor Servidor -> Cliente", () => {
    it("parsea CONNECTED, LOGIN_OK y LOGOUT_OK", () => {
        expect(parsearTramaServidor("CONNECTED|LOCAL_DEV")).toEqual({
            tipo: "CONNECTED",
            modoAuth: "LOCAL_DEV",
            requiereClave: false
        });
        expect(parsearTramaServidor("CONNECTED|AUTH_REQUIRED")).toEqual({
            tipo: "CONNECTED",
            modoAuth: "AUTH_REQUIRED",
            requiereClave: true
        });
        expect(parsearTramaServidor("CONNECTED")).toEqual({
            tipo: "CONNECTED",
            modoAuth: "LOCAL_DEV",
            requiereClave: false
        });

        const nombreB64 = codificarBase64Url("Ángela 🌟");
        expect(
            parsearTramaServidor(`LOGIN_OK|2|${nombreB64}|tok-99`)
        ).toEqual({
            tipo: "LOGIN_OK",
            idUsuario: 2,
            nombre: "Ángela 🌟",
            tokenSesion: "tok-99"
        });
        expect(parsearTramaServidor(`LOGIN_OK|2|${nombreB64}`)).toEqual({
            tipo: "LOGIN_OK",
            idUsuario: 2,
            nombre: "Ángela 🌟",
            tokenSesion: ""
        });
        expect(parsearTramaServidor("LOGOUT_OK")).toEqual({
            tipo: "LOGOUT_OK"
        });
    });

    it("parsea USERS_LIST y USER_STATUS con distintos formatos de presencia", () => {
        const u1 = codificarBase64Url("Adriana");
        const u2 = codificarBase64Url("Ernesto");
        expect(
            parsearTramaServidor(
                `USERS_LIST|1,${u1},CONECTADO;3,${u2},;4,${u2},Personalizado;`
            )
        ).toEqual({
            tipo: "USERS_LIST",
            usuarios: [
                { id: 1, nombre: "Adriana", estado: "Conectado" },
                { id: 3, nombre: "Ernesto", estado: "Desconectado" },
                { id: 4, nombre: "Ernesto", estado: "Personalizado" }
            ]
        });
        expect(parsearTramaServidor("USERS_LIST|")).toEqual({
            tipo: "USERS_LIST",
            usuarios: []
        });
        expect(
            parsearTramaServidor(`USER_STATUS|1|${u1}|Conectado`)
        ).toEqual({
            tipo: "USER_STATUS",
            usuario: { id: 1, nombre: "Adriana", estado: "Conectado" }
        });
    });

    it("parsea SENT, MESSAGE y MESSAGE_STATUS preservando emojis y estados", () => {
        expect(
            parsearTramaServidor("SENT|15|ENVIADO|2026-12-04 12:00:00|tmp-1")
        ).toEqual({
            tipo: "SENT",
            idMensaje: 15,
            estado: "Enviado",
            fechaHora: "2026-12-04 12:00:00",
            clientTempId: "tmp-1"
        });
        expect(parsearTramaServidor("SENT|16|NO_ENTREGADO")).toEqual({
            tipo: "SENT",
            idMensaje: 16,
            estado: "Error",
            fechaHora: "",
            clientTempId: ""
        });

        const remB64 = codificarBase64Url("Adriana");
        const txtB64 = codificarBase64Url("¡Qué tal! 🎉");
        expect(
            parsearTramaServidor(
                `MESSAGE|20|1|${remB64}|${txtB64}|2026-12-04 12:05:00|ENVIADO`
            )
        ).toEqual({
            tipo: "MESSAGE",
            idMensaje: 20,
            remitenteId: 1,
            nombreRemitente: "Adriana",
            contenido: "¡Qué tal! 🎉",
            fechaHora: "2026-12-04 12:05:00",
            estado: "Enviado"
        });

        expect(parsearTramaServidor("MESSAGE_STATUS|20|ENTREGADO")).toEqual({
            tipo: "MESSAGE_STATUS",
            idMensaje: 20,
            estado: "Entregado"
        });
    });

    it("parsea la familia completa de tramas HISTORY y ERROR (2 y 3 partes)", () => {
        const cuerpoB64 = codificarBase64Url("Historial previo");
        expect(parsearTramaServidor("HISTORY_START|100002|2")).toEqual({
            tipo: "HISTORY_START",
            idConversacion: 100002,
            otroUsuarioId: 2
        });
        expect(parsearTramaServidor("HISTORY_START|100002")).toEqual({
            tipo: "HISTORY_START",
            idConversacion: 100002,
            otroUsuarioId: null
        });
        expect(
            parsearTramaServidor(
                `HISTORY_ITEM|8|1|2|${cuerpoB64}|2026-12-04 09:00:00|ENTREGADO`
            )
        ).toEqual({
            tipo: "HISTORY_ITEM",
            idMensaje: 8,
            remitenteId: 1,
            destinatarioId: 2,
            contenido: "Historial previo",
            fechaHora: "2026-12-04 09:00:00",
            estado: "Entregado"
        });
        expect(parsearTramaServidor("HISTORY_END|100002|2")).toEqual({
            tipo: "HISTORY_END",
            idConversacion: 100002,
            otroUsuarioId: 2
        });
        expect(parsearTramaServidor("HISTORY_END")).toEqual({
            tipo: "HISTORY_END",
            idConversacion: null,
            otroUsuarioId: null
        });
        expect(parsearTramaServidor("HISTORY_EMPTY|2")).toEqual({
            tipo: "HISTORY_EMPTY",
            otroUsuarioId: 2
        });
        expect(parsearTramaServidor("HISTORY_EMPTY")).toEqual({
            tipo: "HISTORY_EMPTY",
            otroUsuarioId: null
        });

        const errB64 = codificarBase64Url("Credenciales inválidas");
        expect(
            parsearTramaServidor(`ERROR|AUTH_FAILED|${errB64}`)
        ).toEqual({
            tipo: "ERROR",
            codigo: "AUTH_FAILED",
            mensaje: "Credenciales inválidas"
        });
        expect(parsearTramaServidor(`ERROR|${errB64}`)).toEqual({
            tipo: "ERROR",
            codigo: "",
            mensaje: "Credenciales inválidas"
        });
    });

    it("degrada de forma segura tramas desconocidas o malformadas a UNKNOWN", () => {
        expect(parsearTramaServidor(null)).toEqual({
            tipo: "UNKNOWN",
            raw: ""
        });
        expect(parsearTramaServidor("   ")).toEqual({
            tipo: "UNKNOWN",
            raw: ""
        });
        expect(parsearTramaServidor("PING|1")).toEqual({
            tipo: "UNKNOWN",
            raw: "PING|1"
        });
        expect(parsearTramaServidor("LOGIN_OK|abc")).toEqual({
            tipo: "UNKNOWN",
            raw: "LOGIN_OK|abc"
        });
        expect(parsearTramaServidor("LOGIN_OK|1|abcde|tok")).toEqual({
            tipo: "UNKNOWN",
            raw: "LOGIN_OK|1|abcde|tok"
        });
        expect(parsearTramaServidor("USERS_LIST|invalido")).toEqual({
            tipo: "UNKNOWN",
            raw: "USERS_LIST|invalido"
        });
        expect(parsearTramaServidor("USER_STATUS|0|YQ|Conectado")).toEqual({
            tipo: "UNKNOWN",
            raw: "USER_STATUS|0|YQ|Conectado"
        });
        expect(parsearTramaServidor("SENT|0|ENVIADO")).toEqual({
            tipo: "UNKNOWN",
            raw: "SENT|0|ENVIADO"
        });
        expect(parsearTramaServidor("MESSAGE|1|0|YQ")).toEqual({
            tipo: "UNKNOWN",
            raw: "MESSAGE|1|0|YQ"
        });
        expect(parsearTramaServidor("MESSAGE_STATUS|x|ENTREGADO")).toEqual({
            tipo: "UNKNOWN",
            raw: "MESSAGE_STATUS|x|ENTREGADO"
        });
        expect(parsearTramaServidor("HISTORY_START|0")).toEqual({
            tipo: "UNKNOWN",
            raw: "HISTORY_START|0"
        });
        expect(parsearTramaServidor("HISTORY_ITEM|1|2|0|YQ|f|ENVIADO")).toEqual(
            {
                tipo: "UNKNOWN",
                raw: "HISTORY_ITEM|1|2|0|YQ|f|ENVIADO"
            }
        );
        expect(parsearTramaServidor("ERROR")).toEqual({
            tipo: "UNKNOWN",
            raw: "ERROR"
        });
    });
});
