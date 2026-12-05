import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { instalarWebSocketSimulado } from "./socket-simulado.js";
import { codificarBase64Url } from "../../src/main/resources/static/js/protocol.js";

function crearSessionStorageSimulado() {
    const datos = new Map();
    return {
        getItem: clave => (datos.has(clave) ? datos.get(clave) : null),
        setItem: (clave, valor) => datos.set(clave, String(valor)),
        removeItem: clave => datos.delete(clave)
    };
}

describe("extensiones de almacenes en memoria (users, messages, notifications, connection)", () => {
    beforeEach(() => {
        vi.resetModules();
    });

    afterEach(() => {
        vi.unstubAllGlobals();
    });

    it("sincroniza, inserta, filtra y restablece usuarios de forma consistente", async () => {
        const users = await import(
            "../../src/main/resources/static/js/users.js"
        );

        expect(users.sincronizarUsuarios(null)).toHaveLength(0);
        users.actualizarOInsertarUsuario({ id: 1, nombre: "Adriana" });
        users.sincronizarUsuarios([
            null,
            { id: 1, nombre: "Adriana Mod", estado: "Conectado" },
            { id: 4, nombre: "Carlos" },
            { id: -1, nombre: "Invalido" },
            { id: 5, nombre: "   " }
        ]);
        expect(users.obtenerUsuarios()).toEqual([
            { id: 1, nombre: "Adriana Mod", estado: "Conectado" },
            { id: 4, nombre: "Carlos", estado: "Desconectado" }
        ]);

        expect(users.actualizarOInsertarUsuario(null)).toBeNull();
        expect(users.actualizarOInsertarUsuario({ id: 0, nombre: "X" })).toBeNull();
        expect(
            users.actualizarOInsertarUsuario({
                id: 4,
                nombre: "Carlos Ruiz",
                estado: "Conectado"
            })
        ).toEqual({ id: 4, nombre: "Carlos Ruiz", estado: "Conectado" });
        expect(
            users.actualizarOInsertarUsuario({ id: 6, nombre: "Lucia" })
        ).toEqual({ id: 6, nombre: "Lucia", estado: "Desconectado" });

        expect(users.filtrarUsuarios("ruiz")).toEqual([
            { id: 4, nombre: "Carlos Ruiz", estado: "Conectado" }
        ]);
        expect(users.filtrarUsuarios("", 1).map(u => u.id)).toEqual([4, 6]);

        expect(users.restablecerUsuariosPorDefecto()).toHaveLength(0);
    });

    it("valida longitud 1..1000, reconcilia tempId y deduplica por servidorId en messages", async () => {
        const messages = await import(
            "../../src/main/resources/static/js/messages.js"
        );

        expect(
            messages.crearMensajeConTempId(1, 2, null, 100002, "tmp-0")
        ).toBeNull();
        expect(
            messages.crearMensajeConTempId(1, 2, "   ", 100002, "tmp-0")
        ).toBeNull();
        expect(
            messages.crearMensajeConTempId(
                1,
                2,
                "x".repeat(1001),
                100002,
                "tmp-0"
            )
        ).toBeNull();

        const m1 = messages.crearMensajeConTempId(
            1,
            2,
            "Hola",
            100002,
            "tmp-1"
        );
        const m2 = messages.crearMensajeConTempId(
            1,
            2,
            "Segundo",
            100002,
            "tmp-2"
        );
        expect(m1.estado).toBe("Pendiente");

        expect(
            messages.confirmarMensajeEnviado({
                clientTempId: "inexistente",
                servidorId: 99,
                estado: "Enviado"
            })
        ).toBeNull();

        expect(
            messages.confirmarMensajeEnviado({
                clientTempId: "tmp-1",
                servidorId: 101,
                estado: "Enviado",
                fechaHora: "2026-12-04 10:00:00"
            })
        ).toMatchObject({
            id: m1.id,
            servidorId: 101,
            estado: "Enviado",
            fechaHora: "2026-12-04 10:00:00"
        });

        // Confirmacion sin clientTempId hace fallback al pendiente sin servidorId
        expect(
            messages.confirmarMensajeEnviado({
                clientTempId: "",
                servidorId: 102,
                estado: "",
                fechaHora: ""
            })
        ).toMatchObject({ id: m2.id, servidorId: 102 });

        expect(
            messages.registrarMensajeRemoto({
                servidorId: 0,
                remitenteId: 2,
                destinatarioId: 1,
                contenido: "x",
                conversacionId: 100002
            })
        ).toBeNull();
        expect(
            messages.registrarMensajeRemoto({
                servidorId: 200,
                remitenteId: 2,
                destinatarioId: 1,
                contenido: "   ",
                conversacionId: 100002
            })
        ).toBeNull();

        const remoto = messages.registrarMensajeRemoto({
            servidorId: 205,
            remitenteId: 2,
            destinatarioId: 1,
            contenido: " Remoto ",
            conversacionId: 100002
        });
        expect(remoto).toMatchObject({
            servidorId: 205,
            contenido: "Remoto",
            estado: "Entregado"
        });

        // Deduplicacion estricta por servidorId
        const duplicado = messages.registrarMensajeRemoto({
            servidorId: 205,
            remitenteId: 2,
            destinatarioId: 1,
            contenido: "Remoto",
            conversacionId: 100002,
            fechaHora: "2026-12-04 10:02:00",
            estado: "Entregado"
        });
        expect(duplicado.id).toBe(remoto.id);
        expect(messages.obtenerMensajes()).toHaveLength(3);

        // Duplicado sin estado/fecha conserva valores previos
        messages.registrarMensajeRemoto({
            servidorId: 205,
            remitenteId: 2,
            destinatarioId: 1,
            contenido: "Remoto",
            conversacionId: 100002
        });

        expect(messages.actualizarEstadoPorServidorId(999, "Entregado")).toBe(
            false
        );
        expect(messages.actualizarEstadoPorServidorId(101, "Entregado")).toBe(
            true
        );

        messages.limpiarTodosLosMensajes();
        expect(messages.obtenerMensajes()).toEqual([]);
    });

    it("marca todas las notificaciones como leidas y expone direccion/tramas en connection", async () => {
        const notifications = await import(
            "../../src/main/resources/static/js/notifications.js"
        );
        notifications.agregarNotificacion("info", "Uno");
        notifications.agregarNotificacion("info", "Dos");
        expect(notifications.marcarTodasComoLeidas()).toBe(2);
        expect(notifications.marcarTodasComoLeidas()).toBe(0);
        expect(notifications.obtenerNoLeidas()).toEqual([]);

        const sockets = instalarWebSocketSimulado();
        const connection = await import(
            "../../src/main/resources/static/js/connection.js"
        );
        expect(connection.obtenerDireccionServidor()).toBeNull();
        connection.establecerObservadoresConexion();
        connection.establecerObservadoresConexion(null);
        connection.configurarServidor("ws://localhost:8080/ws");
        expect(connection.obtenerDireccionServidor()).toBe(
            "ws://localhost:8080/ws"
        );
        connection.conectarServidor();
        sockets[0].abrir();
        expect(connection.enviarAlServidor("USERS")).toBe(true);
        expect(sockets[0].send).toHaveBeenCalledWith("USERS");
    });
});

describe("integracion completa de red y protocolo en app.js", () => {
    let app;
    let sockets;
    let storage;

    beforeEach(async () => {
        vi.resetModules();
        vi.useFakeTimers();
        sockets = instalarWebSocketSimulado();
        storage = crearSessionStorageSimulado();
        vi.stubGlobal("sessionStorage", storage);
        app = await import("../../src/main/resources/static/js/app.js");
        const { sincronizarUsuarios } = await import("../../src/main/resources/static/js/users.js");
        sincronizarUsuarios([
            { id: 1, nombre: "Adriana", estado: "Conectado" },
            { id: 2, nombre: "Angela", estado: "Conectado" }
        ]);
    });

    afterEach(() => {
        app.reiniciarEstadoAplicacion();
        vi.clearAllTimers();
        vi.useRealTimers();
        vi.unstubAllGlobals();
    });

    it("gestiona conexion inicial, login encolado/inmediato, USERS_LIST, envio con emojis y ACK real", () => {
        const snapshots = [];
        const desuscribir = app.suscribirEstado(s => snapshots.push(s));
        const noopUnsub = app.suscribirEstado("no-es-funcion");
        noopUnsub();

        expect(app.inicializarConexionServidor("http://invalida")).toBe(false);
        expect(app.obtenerSnapshotRed().ultimoError).toBeTruthy();
        app.limpiarUltimoError();
        expect(app.obtenerSnapshotRed().ultimoError).toBeNull();

        expect(app.autenticarEnServidor("   ")).toBe(false);
        expect(app.obtenerSnapshotRed().ultimoError).toBeTruthy();

        // Conectar y encolar login antes de que el socket abra
        expect(app.inicializarConexionServidor("ws://localhost:8080/ws")).toBe(
            true
        );
        expect(app.obtenerSnapshotRed().estadoRed).toBe("Conectando");
        expect(app.autenticarEnServidor("Adriana")).toBe(true);

        sockets[0].abrir();
        expect(sockets[0].send).toHaveBeenCalledWith(
            `LOGIN|${codificarBase64Url("Adriana")}|`
        );

        // El servidor informa modo de autenticacion y confirma login con token
        sockets[0].onmessage({ data: "CONNECTED|LOCAL_DEV" });
        sockets[0].onmessage({
            data: `LOGIN_OK|1|${codificarBase64Url("Adriana")}|tok-sesion-1`
        });

        expect(storage.getItem("wisp.sessionToken")).toBe("tok-sesion-1");
        expect(app.obtenerSnapshotRed()).toMatchObject({
            estadoRed: "Conectado",
            autenticado: true,
            requiereClave: false,
            usuarioActual: { id: 1, nombre: "Adriana", estado: "Conectado" }
        });

        // Solicitar contactos y procesar USERS_LIST + USER_STATUS
        expect(app.solicitarContactosRed()).toBe(true);
        expect(sockets[0].send).toHaveBeenCalledWith("USERS");

        sockets[0].onmessage({
            data: `USERS_LIST|1,${codificarBase64Url("Adriana")},Conectado;2,${codificarBase64Url("Ángela")},Desconectado`
        });
        sockets[0].onmessage({
            data: `USER_STATUS|2|${codificarBase64Url("Ángela")}|Conectado`
        });
        sockets[0].onmessage({
            data: `USER_STATUS|1|${codificarBase64Url("Adriana")}|Conectado`
        });

        expect(app.obtenerSnapshotRed().contactos).toEqual([
            {
                id: 2,
                nombre: "Ángela",
                estado: "Conectado",
                ultimoMensaje: "",
                ultimaHora: "", tieneConversacion: false
            }
        ]);

        // Abrir conversacion con Ángela y recibir HISTORY_EMPTY
        expect(app.abrirConversacionRed(1)).toBe(false);
        expect(app.abrirConversacionRed(999)).toBe(false);
        expect(app.abrirConversacionRed(2)).toBe(true);
        expect(app.obtenerSnapshotRed().cargandoHistorial).toBe(true);
        expect(sockets[0].send).toHaveBeenCalledWith("HISTORY|2");
        sockets[0].onmessage({ data: "HISTORY_EMPTY|2" });
        expect(app.obtenerSnapshotRed().cargandoHistorial).toBe(false);

        // Enviar mensaje con Unicode/emojis -> Pendiente -> SENT(Enviado) -> MESSAGE_STATUS(Entregado)
        expect(app.enviarMensajeRed("   ")).toBeNull();
        const enviado = app.enviarMensajeRed("¡Hola Ángela! 🚀✨");
        expect(enviado).toMatchObject({
            estado: "Pendiente",
            contenido: "¡Hola Ángela! 🚀✨"
        });
        expect(sockets[0].send).toHaveBeenCalledWith(
            `SEND|2|${codificarBase64Url("¡Hola Ángela! 🚀✨")}|${enviado.clientTempId}`
        );

        sockets[0].onmessage({
            data: `SENT|500|ENVIADO|2026-12-04 11:00:00|${enviado.clientTempId}`
        });
        expect(app.obtenerSnapshotRed().mensajesActivos[0]).toMatchObject({
            servidorId: 500,
            estado: "Enviado"
        });

        sockets[0].onmessage({ data: "MESSAGE_STATUS|500|ENTREGADO" });
        expect(app.obtenerSnapshotRed().mensajesActivos[0].estado).toBe(
            "Entregado"
        );
        expect(app.obtenerSnapshotRed().contactos[0].ultimoMensaje).toBe(
            "¡Hola Ángela! 🚀✨"
        );

        // Recepcion de MESSAGE entrante -> emite ACK_DELIVERED y deduplica si llega repetido
        const tramaEntrante = `MESSAGE|501|2|${codificarBase64Url("Ángela")}|${codificarBase64Url("Recibido 💬")}|2026-12-04 11:01:00|ENVIADO`;
        sockets[0].onmessage({ data: tramaEntrante });
        expect(sockets[0].send).toHaveBeenCalledWith("ACK_DELIVERED|501");
        const noLeidasAntes = app.obtenerSnapshotRed().noLeidas;
        sockets[0].onmessage({ data: tramaEntrante });
        expect(app.obtenerSnapshotRed().noLeidas).toBe(noLeidasAntes);
        expect(app.obtenerSnapshotRed().mensajesActivos).toHaveLength(2);

        expect(app.marcarTodasNotificacionesLeidas()).toBeGreaterThan(0);
        expect(app.obtenerSnapshotRed().noLeidas).toBe(0);

        // Login inmediato cuando el socket ya esta abierto y cierre de sesion
        expect(app.autenticarEnServidor("Adriana", "clave")).toBe(true);
        sockets[0].onmessage({ data: "TRAMA_DESCONOCIDA|123" });
        app.cerrarSesionRed();
        expect(sockets[0].send).toHaveBeenCalledWith("LOGOUT");
        expect(storage.getItem("wisp.sessionToken")).toBeNull();
        expect(snapshots.length).toBeGreaterThan(5);
        desuscribir();
    });

    it("maneja envio sin conexion en estado Error, reintento con el mismo clientTempId, RESUME e historial con ACK", () => {
        // Sin sesion ni contacto
        expect(app.abrirConversacionRed(2)).toBe(false);
        expect(app.enviarMensajeRed("Hola")).toBeNull();
        expect(app.solicitarContactosRed()).toBe(false);

        app.inicializarConexionServidor("ws://localhost:8080/ws");
        sockets[0].abrir();
        app.autenticarEnServidor("Adriana");
        sockets[0].onmessage({
            data: `LOGIN_OK|1|${codificarBase64Url("Adriana")}|tok-resume-7`
        });
        app.abrirConversacionRed(2);
        sockets[0].onmessage({ data: "HISTORY_START|100002|2" });
        sockets[0].onmessage({
            data: `HISTORY_ITEM|70|2|1|${codificarBase64Url("Pendiente de entrega")}|2026-12-04 08:00:00|ENVIADO`
        });
        sockets[0].onmessage({
            data: `HISTORY_ITEM|71|1|2|${codificarBase64Url("Mio previo")}|2026-12-04 08:05:00|ENVIADO`
        });
        sockets[0].onmessage({ data: "HISTORY_END|100002|2" });

        // Solo envia ACK_DELIVERED para el mensaje 70 dirigido a usuarioActual (id 1) en estado Enviado
        expect(sockets[0].send).toHaveBeenCalledWith("ACK_DELIVERED|70");
        expect(sockets[0].send).not.toHaveBeenCalledWith("ACK_DELIVERED|71");
        expect(
            app
                .obtenerSnapshotRed()
                .mensajesActivos.find(m => m.servidorId === 70).estado
        ).toBe("Enviado");

        // Mensaje enviado justo antes de caida abrupta pasa a Error al cerrarse el socket
        const enVuelo = app.enviarMensajeRed("En vuelo");
        expect(enVuelo.estado).toBe("Pendiente");

        sockets[0].onerror(new Error("caida"));
        sockets[0].close();
        expect(app.obtenerSnapshotRed().estadoRed).toBe("Reconectando");
        expect(
            app
                .obtenerSnapshotRed()
                .mensajesActivos.find(m => m.id === enVuelo.id).estado
        ).toBe("Error");

        // Enviar mientras esta desconectado crea mensaje en Error (nunca Enviado)
        const fallidoOffline = app.enviarMensajeRed("Escrito sin red");
        expect(fallidoOffline.estado).toBe("Error");
        expect(app.reintentarMensajeRed(fallidoOffline.id)).toBe(false);
        expect(app.reintentarMensajeRed(99999)).toBe(false);

        // Reconexion automatica a los 3s -> envia RESUME -> al recibir LOGIN_OK pide HISTORY(2) sin duplicar
        vi.advanceTimersByTime(3000);
        expect(sockets).toHaveLength(2);
        sockets[1].abrir();
        expect(sockets[1].send).toHaveBeenCalledWith("RESUME|tok-resume-7");

        sockets[1].onmessage({
            data: `LOGIN_OK|1|${codificarBase64Url("Adriana")}|tok-resume-8`
        });
        expect(sockets[1].send).toHaveBeenCalledWith("HISTORY|2");

        // Reconciliacion del historial sin duplicar mensajes 70 y 71
        sockets[1].onmessage({
            data: `HISTORY_ITEM|70|2|1|${codificarBase64Url("Pendiente de entrega")}|2026-12-04 08:00:00|ENTREGADO`
        });
        sockets[1].onmessage({ data: "HISTORY_END|100002|2" });
        expect(
            app
                .obtenerSnapshotRed()
                .mensajesActivos.filter(m => m.servidorId === 70)
        ).toHaveLength(1);

        // Reintento exitoso reutilizando el mismo clientTempId
        const tempIdOriginal = fallidoOffline.clientTempId;
        expect(app.reintentarMensajeRed(fallidoOffline.id)).toBe(true);
        expect(sockets[1].send).toHaveBeenCalledWith(
            `SEND|2|${codificarBase64Url("Escrito sin red")}|${tempIdOriginal}`
        );
        sockets[1].onmessage({
            data: `SENT|72|ENVIADO|2026-12-04 11:10:00|${tempIdOriginal}`
        });
        expect(app.reintentarMensajeRed(fallidoOffline.id)).toBe(false);
    });

    it("recupera SESSION_EXPIRED en LOCAL_DEV, exige clave en AUTH_REQUIRED, agota reintentos y funciona sin sessionStorage", () => {
        // Sin sessionStorage disponible (entorno Node puro)
        vi.stubGlobal("sessionStorage", undefined);

        app.inicializarConexionServidor("ws://localhost:8080/ws");
        sockets[0].abrir();
        // Llamar inicializar de nuevo sobre el mismo servidor ya conectado y luego cambiando de URL
        expect(app.inicializarConexionServidor("ws://localhost:8080/ws")).toBe(
            true
        );
        expect(app.inicializarConexionServidor("ws://localhost:9090/ws")).toBe(
            true
        );
        sockets[1].abrir();

        app.autenticarEnServidor("Adriana");
        sockets[1].onmessage({ data: "CONNECTED|LOCAL_DEV" });
        sockets[1].onmessage({
            data: `LOGIN_OK|1|${codificarBase64Url("Adriana")}|tok-exp`
        });

        // SESSION_EXPIRED en modo !requiereClave reenvia LOGIN automaticamente
        sockets[1].onmessage({
            data: `ERROR|SESSION_EXPIRED|${codificarBase64Url("Expirada")}`
        });
        expect(sockets[1].send).toHaveBeenLastCalledWith(
            `LOGIN|${codificarBase64Url("Adriana")}|`
        );

        // En modo AUTH_REQUIRED, SESSION_EXPIRED desautentica y registra error
        sockets[1].onmessage({ data: "CONNECTED|AUTH_REQUIRED" });
        sockets[1].onmessage({
            data: `ERROR|SESSION_EXPIRED|${codificarBase64Url("Requiere clave")}`
        });
        expect(app.obtenerSnapshotRed().autenticado).toBe(false);
        expect(app.obtenerSnapshotRed().ultimoError).toBe("Requiere clave");

        // Error generico (con y sin mensaje) y MESSAGE sin sesion activa
        sockets[1].onmessage({ data: "ERROR|SIN_DETALLE|" });
        sockets[1].onmessage({ data: `ERROR|RATE_LIMIT|YQ` });
        sockets[1].onmessage({ data: "LOGOUT_OK" });
        sockets[1].onmessage({
            data: `MESSAGE|999|2|${codificarBase64Url("Ángela")}|YQ|2026-12-04 12:00:00|ENVIADO`
        });

        // Reintento manual antes de que venza el temporizador limpia el timer previo
        sockets[1].close();
        expect(app.autenticarEnServidor("Adriana")).toBe(true);
        expect(sockets).toHaveLength(3);

        // Agotar los 5 reintentos lleva estadoRed a SinConexion
        for (let i = 1; i <= 5; i++) {
            sockets.at(-1).close();
            vi.advanceTimersByTime(3000);
        }
        sockets.at(-1).close();
        expect(app.obtenerSnapshotRed().estadoRed).toBe("SinConexion");
        app.cerrarSesionRed();
    });

    it("reanuda con token preexistente en sessionStorage y soporta abrirConversacionRed sin conexion", () => {
        storage.setItem("wisp.sessionToken", "tok-guardado");
        app.inicializarConexionServidor("ws://localhost:8080/ws");
        sockets[0].abrir();
        expect(sockets[0].send).toHaveBeenCalledWith("RESUME|tok-guardado");

        sockets[0].onmessage({
            data: `LOGIN_OK|1|${codificarBase64Url("Adriana")}|`
        });
        sockets[0].close();
        expect(app.abrirConversacionRed(2)).toBe(true);
        expect(app.obtenerSnapshotRed().cargandoHistorial).toBe(false);
    });
});
