// UI adapter: the original HTML is rendered using server-confirmed state.
import { conectarWisp, enviarDatos, cerrarWisp, iniciarSesion, seleccionarContacto,
    obtenerConversacionActual, idConversacionLocal, reiniciarSesionLocal } from "../js/app.js";
import { observarConexion, obtenerEstadoConexion } from "../js/connection.js";
import { sincronizarUsuarios, obtenerUsuarios, buscarUsuario } from "../js/users.js";
import { sincronizarMensaje, reiniciarMensajes, obtenerMensajes } from "../js/messages.js";
import { agregarNotificacion, obtenerNoLeidas, obtenerNotificaciones,
    marcarComoLeida, limpiarNotificaciones } from "../js/notifications.js";
import { interpretar, comandoEnvio } from "../js/protocol.js";

const $ = id => document.getElementById(id);
let user = null, desired = null, peer = null, ready = false, pending = false, loading = false;
let url = "";
const create = (tag, text, cls) => {
    const el = document.createElement(tag);
    el.textContent = text;
    if (cls) { el.className = cls; }
    return el;
};
const status = (s) => {
    $("status").textContent = s;
    $("loginError").textContent = s;
};
function refreshComposer() {
    $("composer").hidden = peer === null;
    $("draft").disabled = !ready || loading || pending;
    $("send").disabled = !ready || loading || pending;
}
function reset() {
    ready = false;
    pending = false;
    loading = false;
    user = null;
    peer = null;
    reiniciarSesionLocal();
    reiniciarMensajes();
    sincronizarUsuarios([]);
    limpiarNotificaciones();
    $("app").classList.remove("chat-open");
    $("app").hidden = true;
    $("login").hidden = false;
    $("login-submit").disabled = false;
    $("search").value = "";
    $("draft").value = "";
    $("sendStatus").textContent = "";
    $("network").hidden = true;
    $("headerAvatar").hidden = true;
    $("info").hidden = true;
    $("contact").textContent = "Conversaciones";
    $("presence").textContent = "";
    renderMessages();
    refreshComposer();
}
function renderContacts(target = $("people"), query = $("search").value) {
    target.replaceChildren();
    const needle = query.trim().toLocaleLowerCase();
    const contacts = obtenerUsuarios().filter(u => u.id !== user &&
        (u.nombre.toLocaleLowerCase().includes(needle) || String(u.id).includes(needle)));
    for (const u of contacts) {
        const button = create("button", "", "person");
        button.dataset.user = String(u.id);
        button.setAttribute("aria-current", String(u.id === peer));
        const avatar = create("span", u.nombre.slice(0, 1), "avatar");
        const detail = create("span", u.nombre);
        const recent = obtenerMensajes().filter(m => m.conversacionId === idConversacionLocal(user, u.id))
            .sort((a, b) => b.id - a.id)[0];
        detail.append(create("small", u.estado + (recent ? " · " + recent.contenido.slice(0, 35) : "")));
        button.append(avatar, detail);
        button.addEventListener("click", () => { select(u.id); if ($("modal").open) { $("modal").close(); } });
        target.append(button);
    }
    if (!contacts.length) { target.append(create("p", "No se encontraron usuarios.")); }
}
function renderMessages() {
    $("messages").replaceChildren();
    if (peer === null || loading) {
        $("messages").append(create("p", loading ? "Cargando historial…" : "Selecciona una conversación.", "empty"));
        return;
    }
    const all = obtenerConversacionActual().sort((a, b) => a.id - b.id);
    if (!all.length) { $("messages").append(create("p", "Aún no hay mensajes. Envía el primero.", "empty")); }
    for (const m of all) {
        const bubble = create("article", m.contenido, m.remitenteId === user ? "bubble mine" : "bubble");
        bubble.dataset.messageId = String(m.id);
        const date = new Date(m.fechaHora);
        bubble.append(create("small", date.toLocaleTimeString([], {hour:"2-digit", minute:"2-digit"})
            + (m.remitenteId === user ? " · Enviado" : "")));
        $("messages").append(bubble);
    }
    $("messages").scrollTop = $("messages").scrollHeight;
}
function select(id) {
    if (!ready || !seleccionarContacto(id)) { return; }
    peer = id;
    loading = true;
    $("contact").textContent = buscarUsuario(id).nombre;
    $("presence").textContent = buscarUsuario(id).estado;
    $("headerAvatar").textContent = buscarUsuario(id).nombre.slice(0, 1);
    $("headerAvatar").hidden = false;
    $("info").hidden = false;
    $("app").classList.add("chat-open");
    renderContacts();
    renderMessages();
    refreshComposer();
    enviarDatos("HISTORY|" + id);
}
function badge() { $("unread").textContent = String(obtenerNoLeidas().length || ""); }
function onFrame(data) {
    const e = interpretar(data);
    switch (e.tipo) {
        case "CONNECTED": enviarDatos("LOGIN|" + desired); break;
        case "LOGIN_OK":
            user = e.id;
            sincronizarUsuarios([{id:user, nombre:e.nombre, estado:"Conectado"}]);
            iniciarSesion(user);
            ready = true;
            $("greeting").textContent = e.nombre;
            $("my-avatar").textContent = e.nombre.slice(0, 1);
            $("login").hidden = true;
            $("app").hidden = false;
            $("network").hidden = true;
            status("Conectado");
            enviarDatos("CONTACTS");
            break;
        case "CONTACTS": {
            sincronizarUsuarios(e.usuarios);
            if (peer !== null && buscarUsuario(peer)) {
                $("presence").textContent = buscarUsuario(peer).estado;
                seleccionarContacto(peer);
                if (loading) { enviarDatos("HISTORY|" + peer); }
            }
            renderContacts();
            refreshComposer();
            break;
        }
        case "MESSAGE":
        case "SENT":
        case "HISTORY_ITEM": {
            const m = e.mensaje;
            const known = obtenerMensajes().some(item => item.id === m.id);
            sincronizarMensaje({ ...m, conversacionId: idConversacionLocal(m.remitenteId, m.destinatarioId) });
            if (e.tipo === "SENT") {
                pending = false;
                $("draft").value = "";
                $("sendStatus").textContent = "Mensaje guardado por el servidor.";
            }
            if (e.tipo === "MESSAGE" && !known) {
                agregarNotificacion("mensaje", "Nuevo mensaje de " + (buscarUsuario(m.remitenteId)?.nombre || m.remitenteId));
                badge();
            }
            renderContacts();
            renderMessages();
            refreshComposer();
            break;
        }
        case "HISTORY_START": break;
        case "HISTORY_END":
            if (e.contacto === peer) { loading = false; renderMessages(); refreshComposer(); }
            break;
        case "ERROR":
            if (!ready) {
                desired = null;
                cerrarWisp();
                reset();
                status(e.detalle);
            } else {
                pending = false;
                loading = false;
                $("sendStatus").textContent = e.detalle;
                refreshComposer();
                renderMessages();
            }
            break;
    }
}
observarConexion({
    abrir: () => status("Identificando usuario…"),
    mensaje: data => {
        try { onFrame(data); }
        catch { $("network").textContent = "Respuesta de servidor inválida."; $("network").hidden = false; }
    },
    cerrar: () => {
        ready = false;
        if (pending) {
            $("sendStatus").textContent = "Envío sin confirmar. Revisa el historial antes de reenviar.";
            $("draft").value = "";
        }
        pending = false;
        loading = peer !== null;
        if (desired !== null) {
            status("Sin conexión · reintentando");
            $("network").textContent = "Reconectando. Los mensajes confirmados siguen disponibles.";
            $("network").hidden = false;
        }
        refreshComposer();
    },
    error: () => status("Error de conexión")
});
$("connect").addEventListener("submit", async event => {
    event.preventDefault();
    desired = Number($("username").value);
    $("login-submit").disabled = true;
    try {
        if (!url) {
            const response = await fetch("/config.json");
            if (!response.ok) { throw new Error("Configuración no disponible"); }
            url = (await response.json()).websocket;
        }
        status("Conectando…");
        conectarWisp(url);
    } catch {
        desired = null;
        $("login-submit").disabled = false;
        status("No se pudo obtener la configuración.");
    }
});
$("composer").addEventListener("submit", event => {
    event.preventDefault();
    const text = $("draft").value.trim();
    if (!ready || peer === null || pending || loading || !text) { return; }
    pending = true;
    $("sendStatus").textContent = "Pendiente de confirmación…";
    if (!enviarDatos(comandoEnvio(peer, text))) {
        pending = false;
        $("sendStatus").textContent = "No enviado. Comprueba la conexión.";
    }
    refreshComposer();
});
$("search").addEventListener("input", () => renderContacts());
$("back").addEventListener("click", () => $("app").classList.remove("chat-open"));
function dialog(title, children) {
    $("modalTitle").textContent = title;
    $("modalBody").replaceChildren(...children);
    if (!$("modal").open) { $("modal").showModal(); }
}
function action(label, run) {
    const b = create("button", label);
    b.addEventListener("click", run);
    return b;
}
$("closeModal").addEventListener("click", () => $("modal").close());
$("nav-chats").addEventListener("click", () => { $("search").value = ""; renderContacts(); });
$("new-chat").addEventListener("click", () => {
    const search = create("input", "");
    search.placeholder = "Nombre o ID";
    search.setAttribute("aria-label", "Buscar contacto");
    const list = create("div", "");
    search.addEventListener("input", () => renderContacts(list, search.value));
    renderContacts(list, "");
    dialog("Nueva conversación", [search, list]);
});
$("nav-notices").addEventListener("click", () => {
    const list = obtenerNotificaciones().map(n => create("p", (n.leida ? "" : "Nuevo · ") + n.mensaje));
    dialog("Notificaciones", [...list, action("Marcar todo como leído", () => {
        for (const n of obtenerNotificaciones()) { marcarComoLeida(n.id); }
        badge();
        $("modal").close();
    })]);
});
$("nav-profile").addEventListener("click", () => dialog("Mi perfil", [
    create("h3", buscarUsuario(user)?.nombre || "Usuario"),
    create("p", "ID de usuario: " + user), create("p", "Sesión local de prueba. Perfil de solo lectura.")
]));
$("info").addEventListener("click", () => dialog("Información del contacto", [
    create("h3", buscarUsuario(peer)?.nombre || "Usuario"),
    create("p", "ID: " + peer), create("p", $("presence").textContent),
    action("Consultar historial", () => { $("modal").close(); select(peer); })
]));
function settings() {
    dialog("Configuración", [
        create("p", "Tema claro · Conexión: " + obtenerEstadoConexion()),
        create("p", url || "Dirección determinada por el servidor local."),
        action("Cerrar sesión", () => dialog("¿Cerrar sesión?", [
            create("p", "El historial confirmado seguirá guardado en SQLite."),
            action("Cancelar", () => $("modal").close()),
            action("Confirmar cierre", () => {
                desired = null;
                cerrarWisp();
                reset();
                $("modal").close();
                status("Sesión cerrada.");
            })
        ]))
    ]);
}
$("nav-settings").addEventListener("click", settings);
$("advanced").addEventListener("click", () => dialog("Servidor local", [
    create("p", "La dirección del WebSocket se obtiene de /config.json. Este MVP solo acepta loopback."),
    action("Cancelar conexión / reintentar", () => {
        desired = null; cerrarWisp(); reset(); $("modal").close(); status("Conexión cancelada.");
    })
]));
sincronizarUsuarios([]);
