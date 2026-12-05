import { beforeEach, describe, expect, it, vi } from "vitest";

// Cada importación posterior al reinicio obtiene listas e identificadores nuevos.
beforeEach(async () => {
    vi.resetModules();
    const { sincronizarUsuarios } = await import("../../src/main/resources/static/js/users.js");
    sincronizarUsuarios([
        { id: 1, nombre: "Adriana", estado: "Conectado" },
        { id: 2, nombre: "Angela", estado: "Conectado" },
        { id: 3, nombre: "Ernesto", estado: "Desconectado" }
    ]);
});

describe("usuarios", () => {
    it("consulta los usuarios de prueba y busca por identificador numérico", async () => {
        const { obtenerUsuarios, buscarUsuario } = await import("../../src/main/resources/static/js/users.js");
        expect(obtenerUsuarios().map(usuario => usuario.nombre)).toEqual(["Adriana", "Angela", "Ernesto"]);
        expect(buscarUsuario(2)).toMatchObject({ nombre: "Angela", estado: "Conectado" });
        expect(buscarUsuario("2")).toBeUndefined();
        expect(buscarUsuario(99)).toBeUndefined();
    });

    it("actualiza el estado del usuario seleccionado y rechaza uno desconocido", async () => {
        const { cambiarEstadoUsuario, buscarUsuario } = await import("../../src/main/resources/static/js/users.js");
        expect(buscarUsuario(3).estado).toBe("Desconectado");
        expect(cambiarEstadoUsuario(3, "Conectado")).toBe(true);
        expect(buscarUsuario(3).estado).toBe("Conectado");
        expect(cambiarEstadoUsuario(999, "Conectado")).toBe(false);
    });
});

describe("mensajes", () => {
    let mensajes;
    beforeEach(async () => {
        mensajes = await import("../../src/main/resources/static/js/messages.js");
    });

    it("crea un mensaje pendiente con el contenido limpio, fecha y participantes", () => {
        const mensaje = mensajes.crearMensaje(1, 2, " Hola Angela! ", 100);
        expect(mensaje).toEqual({
            id: 1, remitenteId: 1, destinatarioId: 2, contenido: "Hola Angela!",
            conversacionId: 100, fechaHora: expect.any(String), estado: "Pendiente"
        });
        expect(mensajes.obtenerMensajes()).toEqual([mensaje]);
    });

    it.each([null, undefined, "", "   ", "\n\t"])("rechaza contenido vacío (%j) sin consumir un ID", contenido => {
        expect(mensajes.crearMensaje(1, 2, contenido, 100)).toBeNull();
        expect(mensajes.obtenerMensajes()).toEqual([]);
        expect(mensajes.crearMensaje(1, 2, "válido", 100).id).toBe(1);
    });

    it("consulta y elimina solo los mensajes de la conversación indicada", () => {
        const primero = mensajes.crearMensaje(1, 2, "hola", 100);
        const externo = mensajes.crearMensaje(3, 1, "otra conversación", 200);
        const respuesta = mensajes.crearMensaje(2, 1, "recibido", 100);
        expect(mensajes.buscarMensajes(100)).toEqual([primero, respuesta]);
        expect(mensajes.buscarMensajes(300)).toEqual([]);
        expect(mensajes.eliminarMensajes(100)).toBe(2);
        expect(mensajes.eliminarMensajes(100)).toBe(0);
        expect(mensajes.obtenerMensajes()).toEqual([externo]);
    });

    it("refleja un cambio de estado en la conversación y rechaza IDs desconocidos", () => {
        const mensaje = mensajes.crearMensaje(1, 2, "hola", 100);
        expect(mensajes.cambiarEstadoMensaje(999, "Enviado")).toBe(false);
        expect(mensajes.cambiarEstadoMensaje(mensaje.id, "Enviado")).toBe(true);
        expect(mensajes.buscarMensajes(100)[0].estado).toBe("Enviado");
    });
});

describe("notificaciones", () => {
    let notificaciones;
    beforeEach(async () => {
        notificaciones = await import("../../src/main/resources/static/js/notifications.js");
    });

    it("descarta texto vacío, conserva el tipo y limpia los espacios", () => {
        expect(notificaciones.agregarNotificacion("mensaje", null)).toBeNull();
        expect(notificaciones.agregarNotificacion("mensaje", " \t ")).toBeNull();
        const aviso = notificaciones.agregarNotificacion("mensaje", " Hola ");
        expect(aviso).toEqual({ id: 1, tipo: "mensaje", mensaje: "Hola", fecha: expect.any(String), leida: false });
        expect(notificaciones.obtenerNotificaciones()).toEqual([aviso]);
    });

    it("mantiene el historial completo al marcar una notificación como leída", () => {
        const leida = notificaciones.agregarNotificacion("sesion", "Bienvenido");
        const pendiente = notificaciones.agregarNotificacion("mensaje", "Nuevo mensaje");
        expect(notificaciones.obtenerNoLeidas()).toEqual([leida, pendiente]);
        expect(notificaciones.marcarComoLeida(999)).toBe(false);
        expect(notificaciones.marcarComoLeida(leida.id)).toBe(true);
        expect(notificaciones.obtenerNoLeidas()).toEqual([pendiente]);
        expect(notificaciones.obtenerNotificaciones().map(aviso => aviso.leida)).toEqual([true, false]);
    });

    it("elimina un aviso por ID y permite vaciar el resto", () => {
        const primero = notificaciones.agregarNotificacion("sesion", "Bienvenido");
        const segundo = notificaciones.agregarNotificacion("mensaje", "Hola");
        expect(notificaciones.eliminarNotificacion(primero.id)).toBe(true);
        expect(notificaciones.eliminarNotificacion(primero.id)).toBe(false);
        expect(notificaciones.obtenerNotificaciones()).toEqual([segundo]);
        notificaciones.limpiarNotificaciones();
        expect(notificaciones.obtenerNotificaciones()).toEqual([]);
        expect(notificaciones.obtenerNoLeidas()).toEqual([]);
    });
});
