/*
 * Wisp Messenger
 * Modulo UI: Sincronizacion reactiva de vistas y eventos DOM
 */

import {
    crearElemento,
    limpiarContenedor,
    obtenerInicialAvatar,
    describirEstadoRed,
    construirItemContacto,
    construirBurbujaMensaje,
    construirItemNotificacion
} from "./dom.js";

const CLAVE_CONTACTO_ACTIVO = "wisp.activeContactId";

function filtrarContactosVista(contactos, termino) {
    const limpio = termino.trim().toLowerCase();
    if (!limpio) {
        return contactos;
    }
    return contactos.filter(
        contacto =>
            contacto.nombre.toLowerCase().includes(limpio) ||
            String(contacto.id).includes(limpio)
    );
}

function resolverSubvistaActiva(vistaActiva, tieneDestinatario) {
    if (vistaActiva === "new-chat") {
        return "new-chat-view";
    }
    if (vistaActiva === "notices") {
        return "notices-view";
    }
    if (vistaActiva === "profile") {
        return "profile-view";
    }
    if (vistaActiva === "settings") {
        return "settings-view";
    }
    if (vistaActiva === "contact-info" && tieneDestinatario) {
        return "contact-info-view";
    }
    return tieneDestinatario ? "chat-view" : "empty-view";
}

export function montarVistaWisp(doc, apiApp, opciones = {}) {
    const urlWsInicial = opciones.urlWsInicial || "";
    const requiereClaveInicial = Boolean(opciones.requiereClaveInicial);

    const el = id => doc.getElementById(id);

    const nodos = {
        loginScreen: el("login-screen"),
        loginConnectionPill: el("login-connection-pill"),
        loginConnectionText: el("login-connection-text"),
        loginError: el("login-error"),
        loginForm: el("login-form"),
        registerSubmit: el("register-submit"),
        loginUser: el("login-user"),
        loginPasswordGroup: el("login-password-group"),
        loginPassword: el("login-password"),
        loginModeHint: el("login-mode-hint"),
        toggleAdvancedBtn: el("toggle-advanced-btn"),
        loginAdvanced: el("login-advanced"),
        wsUrlInput: el("ws-url-input"),
        saveWsBtn: el("save-ws-btn"),

        appScreen: el("app-screen"),
        currentUserAvatar: el("current-user-avatar"),
        currentUserName: el("current-user-name"),
        sidebarStatusPill: el("sidebar-status-pill"),
        sidebarStatusText: el("sidebar-status-text"),
        contactSearch: el("contact-search"),
        newChatBtn: el("new-chat-btn"),
        contactList: el("contact-list"),
        unreadBadge: el("unread-badge"),
        logoutOpenBtn: el("logout-open-btn"),
        navButtons: Array.from(doc.querySelectorAll("button[data-nav]")),
        subviewBackButtons: Array.from(
            doc.querySelectorAll("[data-subview-back]")
        ),

        appErrorBanner: el("app-error-banner"),
        appErrorText: el("app-error-text"),
        dismissErrorBtn: el("dismiss-error-btn"),

        emptyView: el("empty-view"),
        emptyNewChatBtn: el("empty-new-chat-btn"),

        newChatView: el("new-chat-view"),
        directorySearch: el("directory-search"),
        directoryResults: el("directory-results"),

        chatView: el("chat-view"),
        mobileBackBtn: el("mobile-back-btn"),
        openContactInfoBtn: el("open-contact-info-btn"),
        chatContactAvatar: el("chat-contact-avatar"),
        chatContactName: el("chat-contact-name"),
        chatContactSubtitle: el("chat-contact-subtitle"),
        chatContactPill: el("chat-contact-pill"),
        chatContactPillText: el("chat-contact-pill-text"),
        chatNetworkBanner: el("chat-network-banner"),
        chatNetworkBannerText: el("chat-network-banner-text"),
        reconnectManualBtn: el("reconnect-manual-btn"),
        recipientOfflineBanner: el("recipient-offline-banner"),
        messageList: el("message-list"),
        composerForm: el("composer-form"),
        messageInput: el("message-input"),
        sendBtn: el("send-btn"),

        contactInfoView: el("contact-info-view"),
        infoContactAvatar: el("info-contact-avatar"),
        infoContactName: el("info-contact-name"),
        infoContactId: el("info-contact-id"),
        infoContactStatus: el("info-contact-status"),
        infoContactStatusText: el("info-contact-status-text"),
        backToChatBtn: el("back-to-chat-btn"),

        noticesView: el("notices-view"),
        markAllReadBtn: el("mark-all-read-btn"),
        noticesList: el("notices-list"),

        profileView: el("profile-view"),
        profileAvatar: el("profile-avatar"),
        profileName: el("profile-name"),
        profileId: el("profile-id"),
        profileStatus: el("profile-status"),

        settingsView: el("settings-view"),
        settingsWsInput: el("settings-ws-input"),
        settingsSaveWsBtn: el("settings-save-ws-btn"),
        diagNetworkState: el("diag-network-state"),
        diagReconnectCount: el("diag-reconnect-count"),
        diagAuthMode: el("diag-auth-mode"),
        diagLastEvent: el("diag-last-event"),

        logoutDialog: el("logout-dialog"),
        cancelLogoutBtn: el("cancel-logout-btn"),
        confirmLogoutBtn: el("confirm-logout-btn")
    };

    const mapaSubvistas = {
        "empty-view": nodos.emptyView,
        "new-chat-view": nodos.newChatView,
        "chat-view": nodos.chatView,
        "contact-info-view": nodos.contactInfoView,
        "notices-view": nodos.noticesView,
        "profile-view": nodos.profileView,
        "settings-view": nodos.settingsView
    };

    let vistaActiva = "chats";
    let detalleMovilAbierto = false;
    let conversacionRestaurada = false;
    let filtroContactos = "";
    let filtroDirectorio = "";

    function seleccionarContacto(idContacto) {
        vistaActiva = "chats";
        detalleMovilAbierto = true;
        const abierto = apiApp.abrirConversacionRed(Number(idContacto));
        if (abierto !== false) {
            globalThis.sessionStorage?.setItem(
                CLAVE_CONTACTO_ACTIVO,
                String(idContacto)
            );
        }
        renderizar(apiApp.obtenerSnapshotRed());
    }

    function renderizarListaContactos(contenedor, lista, idActivo) {
        limpiarContenedor(contenedor);
        if (lista.length === 0) {
            contenedor.appendChild(
                crearElemento(doc, "p", {
                    clase: "empty-list-message",
                    texto: "No se encontraron contactos disponibles."
                })
            );
            return;
        }
        for (const contacto of lista) {
            contenedor.appendChild(
                construirItemContacto(
                    doc,
                    contacto,
                    contacto.id === idActivo,
                    seleccionarContacto
                )
            );
        }
    }

    function renderizarMensajes(snapshot) {
        limpiarContenedor(nodos.messageList);
        if (snapshot.mensajesActivos.length === 0) {
            nodos.messageList.appendChild(
                crearElemento(doc, "p", {
                    clase: "empty-list-message",
                    texto: snapshot.cargandoHistorial
                        ? "Cargando historial…"
                        : "Aún no hay mensajes. ¡Envía el primero!"
                })
            );
            return;
        }

        const idPropio = snapshot.usuarioActual
            ? snapshot.usuarioActual.id
            : -1;
        for (const mensaje of snapshot.mensajesActivos) {
            nodos.messageList.appendChild(
                construirBurbujaMensaje(doc, mensaje, idPropio, idLocal => {
                    apiApp.reintentarMensajeRed(idLocal);
                })
            );
        }
        nodos.messageList.scrollTop = nodos.messageList.scrollHeight;
    }

    function renderizarNotificaciones(notificaciones) {
        limpiarContenedor(nodos.noticesList);
        if (notificaciones.length === 0) {
            nodos.noticesList.appendChild(
                crearElemento(doc, "p", {
                    clase: "empty-list-message",
                    texto: "No tienes notificaciones registradas."
                })
            );
            return;
        }
        for (const notificacion of notificaciones) {
            nodos.noticesList.appendChild(
                construirItemNotificacion(doc, notificacion)
            );
        }
    }

    function renderizar(snapshotEntrada) {
        let snapshot = snapshotEntrada;

        if (!snapshot.autenticado) {
            conversacionRestaurada = false;
        } else if (
            !conversacionRestaurada &&
            snapshot.destinatarioActual === null
        ) {
            const guardado =
                globalThis.sessionStorage?.getItem(CLAVE_CONTACTO_ACTIVO) || "";
            const idGuardado = Number(guardado);
            if (
                idGuardado > 0 &&
                snapshot.contactos.some(contacto => contacto.id === idGuardado)
            ) {
                conversacionRestaurada = true;
                vistaActiva = "chats";
                detalleMovilAbierto = true;
                apiApp.abrirConversacionRed(idGuardado);
                snapshot = apiApp.obtenerSnapshotRed();
            }
        }

        const infoRed = describirEstadoRed(snapshot);
        const urlEfectiva = snapshot.direccionWs || urlWsInicial;
        const mostrarClave = Boolean(
            snapshot.requiereClave || requiereClaveInicial
        );

        nodos.loginScreen.hidden = snapshot.autenticado;
        nodos.appScreen.hidden = !snapshot.autenticado;

        nodos.loginConnectionPill.setAttribute("data-tone", infoRed.tono);
        nodos.loginConnectionText.textContent = infoRed.etiqueta;
        nodos.loginPasswordGroup.hidden = !mostrarClave;
        nodos.loginModeHint.textContent = mostrarClave
            ? "Autenticación con clave activa en el servidor."
            : "Modo aula abierto · sin clave requerida.";

        if (!nodos.wsUrlInput.value && urlEfectiva) {
            nodos.wsUrlInput.value = urlEfectiva;
        }

        if (!snapshot.autenticado) {
            nodos.logoutDialog.hidden = true;
            if (snapshot.ultimoError) {
                nodos.loginError.hidden = false;
                nodos.loginError.textContent = snapshot.ultimoError;
            } else {
                nodos.loginError.hidden = true;
                nodos.loginError.textContent = "";
            }
            return;
        }

        nodos.loginError.hidden = true;
        nodos.appScreen.setAttribute(
            "data-mobile-view",
            detalleMovilAbierto ? "detail" : "list"
        );

        if (snapshot.ultimoError) {
            nodos.appErrorBanner.hidden = false;
            nodos.appErrorText.textContent = snapshot.ultimoError;
        } else {
            nodos.appErrorBanner.hidden = true;
            nodos.appErrorText.textContent = "";
        }

        const usuario = snapshot.usuarioActual;
        if (usuario) {
            const inicialUsuario = obtenerInicialAvatar(usuario.nombre);
            nodos.currentUserAvatar.textContent = inicialUsuario;
            nodos.currentUserName.textContent = "Hola, " + usuario.nombre;
            nodos.profileAvatar.textContent = inicialUsuario;
            nodos.profileName.textContent = usuario.nombre;
            nodos.profileId.textContent = "ID #" + usuario.id;
            nodos.profileStatus.textContent = usuario.estado;
        }

        nodos.sidebarStatusPill.setAttribute("data-tone", infoRed.tono);
        nodos.sidebarStatusText.textContent = infoRed.etiqueta;

        if (snapshot.noLeidas > 0) {
            nodos.unreadBadge.hidden = false;
            nodos.unreadBadge.textContent = String(snapshot.noLeidas);
        } else {
            nodos.unreadBadge.hidden = true;
            nodos.unreadBadge.textContent = "0";
        }

        const destinatario = snapshot.destinatarioActual;
        const idContactoActivo = destinatario ? destinatario.id : null;

        renderizarListaContactos(
            nodos.contactList,
            filtrarContactosVista(snapshot.contactos.filter(c => c.tieneConversacion !== false), filtroContactos),
            idContactoActivo
        );
        renderizarListaContactos(
            nodos.directoryResults,
            filtrarContactosVista(snapshot.contactos, filtroDirectorio),
            idContactoActivo
        );

        const seccionNav =
            vistaActiva === "notices" ||
            vistaActiva === "profile" ||
            vistaActiva === "settings"
                ? vistaActiva
                : "chats";
        for (const boton of nodos.navButtons) {
            const esActiva = boton.getAttribute("data-nav") === seccionNav;
            boton.className = esActiva ? "nav-btn is-active" : "nav-btn";
        }

        const idSubvista = resolverSubvistaActiva(
            vistaActiva,
            destinatario !== null
        );
        for (const [clave, seccion] of Object.entries(mapaSubvistas)) {
            seccion.hidden = clave !== idSubvista;
        }

        if (destinatario) {
            const contactoConectado = destinatario.estado === "Conectado";
            const inicialContacto = obtenerInicialAvatar(destinatario.nombre);

            nodos.chatContactAvatar.textContent = inicialContacto;
            nodos.chatContactName.textContent = destinatario.nombre;
            nodos.chatContactSubtitle.textContent = snapshot.cargandoHistorial
                ? "Sincronizando historial…"
                : "Conversación directa";
            nodos.chatContactPill.setAttribute(
                "data-tone",
                contactoConectado ? "online" : "offline"
            );
            nodos.chatContactPillText.textContent = destinatario.estado;
            nodos.recipientOfflineBanner.hidden = contactoConectado;

            nodos.infoContactAvatar.textContent = inicialContacto;
            nodos.infoContactName.textContent = destinatario.nombre;
            nodos.infoContactId.textContent = "ID #" + destinatario.id;
            nodos.infoContactStatus.setAttribute(
                "data-tone",
                contactoConectado ? "online" : "offline"
            );
            nodos.infoContactStatusText.textContent = destinatario.estado;
        } else {
            nodos.recipientOfflineBanner.hidden = true;
        }

        const redConectada = snapshot.estadoRed === "Conectado";
        nodos.chatNetworkBanner.hidden = redConectada;
        if (!redConectada) {
            nodos.chatNetworkBannerText.textContent = infoRed.textoBanner;
        }

        nodos.messageInput.disabled = !redConectada;
        nodos.sendBtn.disabled = !redConectada;

        renderizarMensajes(snapshot);
        renderizarNotificaciones(snapshot.notificaciones);

        if (!nodos.settingsWsInput.value && urlEfectiva) {
            nodos.settingsWsInput.value = urlEfectiva;
        }
        nodos.diagNetworkState.textContent = infoRed.etiqueta;
        nodos.diagReconnectCount.textContent =
            snapshot.intentosReconexion + " / " + snapshot.maxIntentosReconexion;
        nodos.diagAuthMode.textContent = mostrarClave
            ? "Clave requerida"
            : "Abierto";
        nodos.diagLastEvent.textContent =
            snapshot.ultimoIntentoDiagnostico || "Sin eventos registrados";
    }

    function abrirNuevaConversacion() {
        vistaActiva = "new-chat";
        detalleMovilAbierto = true;
        apiApp.solicitarContactosRed();
        renderizar(apiApp.obtenerSnapshotRed());
    }

    nodos.loginForm.addEventListener("submit", evento => {
        evento.preventDefault();
        apiApp.autenticarEnServidor(
            nodos.loginUser.value,
            nodos.loginPassword.value
        );
    });

    nodos.registerSubmit.addEventListener("click", () => {
        apiApp.registrarEnServidor(nodos.loginUser.value.trim(), nodos.loginPassword.value);
    });

    nodos.toggleAdvancedBtn.addEventListener("click", () => {
        nodos.loginAdvanced.hidden = !nodos.loginAdvanced.hidden;
        nodos.toggleAdvancedBtn.textContent = nodos.loginAdvanced.hidden
            ? "Configuración avanzada ›"
            : "Configuración avanzada ⌄";
    });

    nodos.saveWsBtn.addEventListener("click", () => {
        apiApp.inicializarConexionServidor(nodos.wsUrlInput.value.trim());
    });

    nodos.contactSearch.addEventListener("input", () => {
        filtroContactos = nodos.contactSearch.value;
        renderizar(apiApp.obtenerSnapshotRed());
    });

    nodos.directorySearch.addEventListener("input", () => {
        filtroDirectorio = nodos.directorySearch.value;
        renderizar(apiApp.obtenerSnapshotRed());
    });

    nodos.newChatBtn.addEventListener("click", abrirNuevaConversacion);
    nodos.emptyNewChatBtn.addEventListener("click", abrirNuevaConversacion);

    for (const boton of nodos.navButtons) {
        boton.addEventListener("click", () => {
            const destino = boton.getAttribute("data-nav");
            vistaActiva = destino;
            detalleMovilAbierto = destino !== "chats";
            renderizar(apiApp.obtenerSnapshotRed());
        });
    }

    const volverAListaMovil = () => {
        vistaActiva = "chats";
        detalleMovilAbierto = false;
        renderizar(apiApp.obtenerSnapshotRed());
    };

    nodos.mobileBackBtn.addEventListener("click", volverAListaMovil);
    for (const botonVolver of nodos.subviewBackButtons) {
        botonVolver.addEventListener("click", volverAListaMovil);
    }

    nodos.openContactInfoBtn.addEventListener("click", () => {
        vistaActiva = "contact-info";
        detalleMovilAbierto = true;
        renderizar(apiApp.obtenerSnapshotRed());
    });

    nodos.backToChatBtn.addEventListener("click", () => {
        vistaActiva = "chats";
        renderizar(apiApp.obtenerSnapshotRed());
    });

    nodos.reconnectManualBtn.addEventListener("click", () => {
        const actual = apiApp.obtenerSnapshotRed();
        apiApp.inicializarConexionServidor(actual.direccionWs || urlWsInicial);
    });

    nodos.composerForm.addEventListener("submit", evento => {
        evento.preventDefault();
        const enviado = apiApp.enviarMensajeRed(nodos.messageInput.value);
        if (enviado) {
            nodos.messageInput.value = "";
        }
    });

    nodos.markAllReadBtn.addEventListener("click", () => {
        apiApp.marcarTodasNotificacionesLeidas();
    });

    nodos.settingsSaveWsBtn.addEventListener("click", () => {
        apiApp.inicializarConexionServidor(nodos.settingsWsInput.value.trim());
    });

    nodos.dismissErrorBtn.addEventListener("click", () => {
        apiApp.limpiarUltimoError();
    });

    nodos.logoutOpenBtn.addEventListener("click", () => {
        nodos.logoutDialog.hidden = false;
    });

    nodos.cancelLogoutBtn.addEventListener("click", () => {
        nodos.logoutDialog.hidden = true;
    });

    nodos.confirmLogoutBtn.addEventListener("click", () => {
        nodos.logoutDialog.hidden = true;
        globalThis.sessionStorage?.removeItem(CLAVE_CONTACTO_ACTIVO);
        conversacionRestaurada = false;
        vistaActiva = "chats";
        detalleMovilAbierto = false;
        apiApp.cerrarSesionRed();
    });

    const cancelarSuscripcion = apiApp.suscribirEstado(nuevoSnapshot => {
        renderizar(nuevoSnapshot);
    });

    renderizar(apiApp.obtenerSnapshotRed());

    return {
        renderizar,
        desmontar: cancelarSuscripcion
    };
}
