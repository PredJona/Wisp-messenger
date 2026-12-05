import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { afterEach, describe, expect, it, vi } from "vitest";

import {
    crearElemento,
    limpiarContenedor,
    obtenerInicialAvatar,
    formatearHoraBreve,
    describirEstadoRed,
    construirItemContacto,
    construirBurbujaMensaje,
    construirItemNotificacion
} from "../../src/main/resources/static/js/ui/dom.js";
import { montarVistaWisp } from "../../src/main/resources/static/js/ui/view.js";
import {
    construirUrlServidorWs,
    cargarConfiguracionRemota,
    iniciarWispWeb
} from "../../src/main/resources/static/js/main.js";

const ETIQUETAS_VACIAS = new Set([
    "area",
    "base",
    "br",
    "col",
    "embed",
    "hr",
    "img",
    "input",
    "link",
    "meta",
    "param",
    "source",
    "track",
    "wbr"
]);

class NodoTextoPrueba {
    constructor(texto) {
        this._texto = String(texto);
        this.parentNode = null;
    }

    get textContent() {
        return this._texto;
    }

    set textContent(valor) {
        this._texto = String(valor);
    }
}

function coincideSelectorSimple(elemento, selector) {
    if (!(elemento instanceof ElementoPrueba)) {
        return false;
    }

    let resto = selector.trim();

    if (resto.startsWith("#")) {
        return elemento.id === resto.slice(1);
    }

    const coincidenciaEtiqueta = /^[a-zA-Z0-9-]+/.exec(resto);
    if (coincidenciaEtiqueta) {
        if (elemento.tagName.toLowerCase() !== coincidenciaEtiqueta[0].toLowerCase()) {
            return false;
        }
        resto = resto.slice(coincidenciaEtiqueta[0].length);
    }

    const regexAtributo = /^\[([a-zA-Z0-9_-]+)(?:="([^"]*)")?\]/;
    let attrMatch;
    while ((attrMatch = regexAtributo.exec(resto)) !== null) {
        const [completo, clave, valorEsperado] = attrMatch;
        if (!elemento.hasAttribute(clave)) {
            return false;
        }
        if (valorEsperado !== undefined && elemento.getAttribute(clave) !== valorEsperado) {
            return false;
        }
        resto = resto.slice(completo.length);
    }

    if (resto.startsWith(".")) {
        const clasesRequeridas = resto.split(".").filter(Boolean);
        const clasesElemento = elemento.className.split(/\s+/).filter(Boolean);
        return clasesRequeridas.every(clase => clasesElemento.includes(clase));
    }

    return resto === "";
}

class ElementoPrueba {
    constructor(etiqueta) {
        this.tagName = etiqueta.toUpperCase();
        this.id = "";
        this.className = "";
        this.hidden = false;
        this.disabled = false;
        this.value = "";
        this.scrollTop = 0;
        this.scrollHeight = 120;
        this.parentNode = null;
        this.childNodes = [];
        this.atributos = new Map();
        this.oyentes = new Map();
    }

    get firstChild() {
        return this.childNodes[0] || null;
    }

    get children() {
        return this.childNodes.filter(hijo => hijo instanceof ElementoPrueba);
    }

    get textContent() {
        return this.childNodes.map(hijo => hijo.textContent).join("");
    }

    set textContent(valor) {
        this.childNodes = [];
        const texto = String(valor);
        if (texto.length > 0) {
            const nodo = new NodoTextoPrueba(texto);
            nodo.parentNode = this;
            this.childNodes.push(nodo);
        }
    }

    setAttribute(clave, valor) {
        const texto = String(valor);
        this.atributos.set(clave, texto);
        if (clave === "id") {
            this.id = texto;
        } else if (clave === "class") {
            this.className = texto;
        } else if (clave === "hidden") {
            this.hidden = true;
        } else if (clave === "value") {
            this.value = texto;
        }
    }

    getAttribute(clave) {
        if (clave === "id") {
            return this.id || null;
        }
        if (clave === "class") {
            return this.className || null;
        }
        return this.atributos.has(clave) ? this.atributos.get(clave) : null;
    }

    hasAttribute(clave) {
        if (clave === "id") {
            return Boolean(this.id);
        }
        if (clave === "class") {
            return Boolean(this.className);
        }
        if (clave === "hidden") {
            return this.hidden;
        }
        return this.atributos.has(clave);
    }

    appendChild(nodo) {
        if (nodo.parentNode) {
            nodo.parentNode.removeChild(nodo);
        }
        nodo.parentNode = this;
        this.childNodes.push(nodo);
        return nodo;
    }

    removeChild(nodo) {
        const indice = this.childNodes.indexOf(nodo);
        if (indice >= 0) {
            this.childNodes.splice(indice, 1);
            nodo.parentNode = null;
        }
        return nodo;
    }

    addEventListener(tipo, oyente) {
        if (!this.oyentes.has(tipo)) {
            this.oyentes.set(tipo, []);
        }
        this.oyentes.get(tipo).push(oyente);
    }

    dispatchEvent(evento = {}) {
        const objetoEvento = {
            preventDefault: vi.fn(),
            target: this,
            ...evento
        };
        const lista = this.oyentes.get(objetoEvento.type) || [];
        for (const oyente of lista) {
            oyente(objetoEvento);
        }
        return objetoEvento;
    }

    click() {
        return this.dispatchEvent({ type: "click" });
    }

    submit() {
        return this.dispatchEvent({ type: "submit" });
    }

    querySelectorAll(selector) {
        const resultados = [];
        const recorrer = actual => {
            for (const hijo of actual.children) {
                if (coincideSelectorSimple(hijo, selector)) {
                    resultados.push(hijo);
                }
                recorrer(hijo);
            }
        };
        recorrer(this);
        return resultados;
    }

    querySelector(selector) {
        return this.querySelectorAll(selector)[0] || null;
    }
}

class DocumentoPrueba {
    constructor() {
        this.raiz = new ElementoPrueba("document");
    }

    createElement(etiqueta) {
        return new ElementoPrueba(etiqueta);
    }

    getElementById(id) {
        return this.raiz.querySelector("#" + id);
    }

    querySelectorAll(selector) {
        return this.raiz.querySelectorAll(selector);
    }

    querySelector(selector) {
        return this.raiz.querySelector(selector);
    }
}

function parsearAtributos(fragmento, elemento) {
    const regex = /([a-zA-Z0-9_:-]+)(?:\s*=\s*"([^"]*)")?/g;
    let coincidencia;
    while ((coincidencia = regex.exec(fragmento)) !== null) {
        const [, clave, valor] = coincidencia;
        elemento.setAttribute(clave, valor ?? "");
    }
}

function agregarTextoNormalizado(contenedor, fragmento) {
    const limpio = String(fragmento).trim().split(/\s+/).join(" ");
    if (limpio.length > 0) {
        contenedor.appendChild(new NodoTextoPrueba(limpio));
    }
}

function encontrarCierreEtiqueta(html, desde) {
    let comilla = null;
    for (let i = desde; i < html.length; i += 1) {
        const ch = html[i];
        if (comilla !== null) {
            if (ch === comilla) {
                comilla = null;
            }
        } else if (ch === '"' || ch === "'") {
            comilla = ch;
        } else if (ch === ">") {
            return i;
        }
    }
    return -1;
}

function esLetraAscii(ch) {
    return Boolean(ch) && ((ch >= "a" && ch <= "z") || (ch >= "A" && ch <= "Z"));
}

function esCaracterNombreEtiqueta(ch) {
    return (
        esLetraAscii(ch) ||
        (Boolean(ch) && ((ch >= "0" && ch <= "9") || ch === "-"))
    );
}

function parsearHtmlEnDocumentoPrueba(html) {
    const doc = new DocumentoPrueba();
    const pila = [doc.raiz];
    let cursor = 0;

    while (cursor < html.length) {
        const posMenor = html.indexOf("<", cursor);
        if (posMenor === -1) {
            agregarTextoNormalizado(pila[pila.length - 1], html.slice(cursor));
            break;
        }
        if (posMenor > cursor) {
            agregarTextoNormalizado(
                pila[pila.length - 1],
                html.slice(cursor, posMenor)
            );
            cursor = posMenor;
        }

        if (html.startsWith("<!--", cursor)) {
            const finComentario = html.indexOf("-->", cursor + 4);
            if (finComentario === -1) {
                break;
            }
            cursor = finComentario + 3;
            continue;
        }

        if (html.startsWith("<!", cursor) || html.startsWith("<?", cursor)) {
            const finDeclaracion = encontrarCierreEtiqueta(html, cursor + 2);
            if (finDeclaracion === -1) {
                break;
            }
            cursor = finDeclaracion + 1;
            continue;
        }

        if (html.startsWith("</", cursor)) {
            const finCierre = html.indexOf(">", cursor + 2);
            if (finCierre === -1) {
                break;
            }
            const nombreCierre = html
                .slice(cursor + 2, finCierre)
                .trim()
                .toLowerCase();
            if (/^[a-z0-9-]+$/.test(nombreCierre) && pila.length > 1) {
                pila.pop();
            }
            cursor = finCierre + 1;
            continue;
        }

        if (!esLetraAscii(html[cursor + 1])) {
            agregarTextoNormalizado(pila[pila.length - 1], "<");
            cursor += 1;
            continue;
        }

        let finNombre = cursor + 2;
        while (
            finNombre < html.length &&
            esCaracterNombreEtiqueta(html[finNombre])
        ) {
            finNombre += 1;
        }

        const delimitador = html[finNombre];
        if (
            delimitador !== undefined &&
            delimitador !== ">" &&
            delimitador !== "/" &&
            !/\s/.test(delimitador)
        ) {
            agregarTextoNormalizado(
                pila[pila.length - 1],
                html.slice(cursor, finNombre)
            );
            cursor = finNombre;
            continue;
        }

        const finApertura = encontrarCierreEtiqueta(html, finNombre);
        if (finApertura === -1) {
            break;
        }

        const etiqueta = html.slice(cursor + 1, finNombre).toLowerCase();
        const atributosCrudos = html.slice(finNombre, finApertura);
        const elemento = doc.createElement(etiqueta);
        parsearAtributos(atributosCrudos, elemento);
        pila[pila.length - 1].appendChild(elemento);

        if (
            !ETIQUETAS_VACIAS.has(etiqueta) &&
            !atributosCrudos.trim().endsWith("/")
        ) {
            pila.push(elemento);
        }
        cursor = finApertura + 1;
    }

    return doc;
}

function crearDocumentoDesdeIndexHtml() {
    const rutaHtml = resolve("src/main/resources/static/index.html");
    return parsearHtmlEnDocumentoPrueba(readFileSync(rutaHtml, "utf-8"));
}

function crearSnapshotBase(sobreescrituras = {}) {
    return {
        estadoRed: "Desconectado",
        intentosReconexion: 0,
        maxIntentosReconexion: 5,
        direccionWs: "ws://127.0.0.1:8081",
        requiereClave: false,
        autenticado: false,
        usuarioActual: null,
        destinatarioActual: null,
        conversacionActiva: null,
        contactos: [],
        mensajesActivos: [],
        cargandoHistorial: false,
        notificaciones: [],
        noLeidas: 0,
        ultimoError: null,
        ultimoIntentoDiagnostico: null,
        ...sobreescrituras
    };
}

function crearApiAppFalsa(snapshotInicial = {}) {
    let snapshot = crearSnapshotBase(snapshotInicial);
    const suscriptores = new Set();

    const emitir = cambios => {
        snapshot = { ...snapshot, ...cambios };
        for (const oyente of suscriptores) {
            oyente(snapshot);
        }
    };

    return {
        emitir,
        suscribirEstado: vi.fn(listener => {
            suscriptores.add(listener);
            return () => suscriptores.delete(listener);
        }),
        obtenerSnapshotRed: vi.fn(() => snapshot),
        inicializarConexionServidor: vi.fn(url => {
            emitir({ direccionWs: url, estadoRed: "Conectando" });
            return true;
        }),
        autenticarEnServidor: vi.fn(() => true),
        abrirConversacionRed: vi.fn(idContacto => {
            const encontrado = snapshot.contactos.find(c => c.id === idContacto);
            if (!encontrado) {
                return false;
            }
            emitir({
                destinatarioActual: { ...encontrado },
                conversacionActiva: idContacto
            });
            return true;
        }),
        enviarMensajeRed: vi.fn(contenido => {
            if (!contenido.trim()) {
                return null;
            }
            return { id: 99, contenido };
        }),
        reintentarMensajeRed: vi.fn(() => true),
        solicitarContactosRed: vi.fn(() => true),
        marcarTodasNotificacionesLeidas: vi.fn(() => {
            emitir({
                noLeidas: 0,
                notificaciones: snapshot.notificaciones.map(n => ({
                    ...n,
                    leida: true
                }))
            });
            return 1;
        }),
        limpiarUltimoError: vi.fn(() => {
            emitir({ ultimoError: null });
        }),
        cerrarSesionRed: vi.fn(() => {
            emitir({
                autenticado: false,
                usuarioActual: null,
                destinatarioActual: null,
                conversacionActiva: null,
                estadoRed: "Desconectado"
            });
        })
    };
}

function crearSessionStorageMemoria() {
    const mapa = new Map();
    return {
        getItem: vi.fn(clave => (mapa.has(clave) ? mapa.get(clave) : null)),
        setItem: vi.fn((clave, valor) => mapa.set(clave, String(valor))),
        removeItem: vi.fn(clave => mapa.delete(clave))
    };
}

afterEach(() => {
    delete globalThis.sessionStorage;
});

describe("Artefactos estáticos (HTML, CSS y SVG fieles a Figma)", () => {
    it("verifica logo.svg exacto, tokens CSS y estructura semántica sin carga de archivos", () => {
        const svg = readFileSync(
            resolve("src/main/resources/static/assets/logo.svg"),
            "utf-8"
        ).trim();
        expect(svg).toBe(
            '<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64" viewBox="0 0 64 64" fill="none"><rect width="64" height="64" rx="20" fill="#174c38"/><g stroke="#fff" stroke-width="3.5" stroke-linecap="round" stroke-linejoin="round"><path d="M34 36c-3 3-7 4-12 3l-9 5 2-10c-3-3-4-6-4-10 0-9 8-15 18-15 9 0 16 5 18 12"/><path d="M51 43l2 9-9-4c-10 2-19-4-19-12 0-8 7-14 16-14s15 6 15 14c0 3-2 5-5 7Z"/></g></svg>'
        );

        const css = readFileSync(
            resolve("src/main/resources/static/css/styles.css"),
            "utf-8"
        );
        expect(css).toContain("--forest: #164B38");
        expect(css).toContain("--cream: #F5F3EB");
        expect(css).toContain("--mint: #E4EFDF");
        expect(css).toContain("--surface: #FFFEFA");
        expect(css).toContain("@media (max-width: 820px)");

        const html = readFileSync(
            resolve("src/main/resources/static/index.html"),
            "utf-8"
        );
        expect(html).toContain('id="wisp-app-root"');
        expect(html).toContain('src="/js/main.js"');
        expect(html).toContain(
            '<h1 class="brand-title">Las buenas<br>conversaciones<br>empiezan aquí.</h1>'
        );
        expect(html).toContain("Tu gente, más cerca.");
        expect(html).not.toContain('type="file"');

        const doc = crearDocumentoDesdeIndexHtml();
        expect(doc.getElementById("message-list").getAttribute("role")).toBe("log");
        expect(doc.getElementById("message-input").getAttribute("maxlength")).toBe("1000");
        expect(doc.getElementById("logout-dialog").getAttribute("role")).toBe("dialog");
    });

    it("descarta comentarios HTML anidados, truncados o intercalados sin reensamblar etiquetas", () => {
        const docIntercalado = parsearHtmlEnDocumentoPrueba(
            '<!DOCTYPE html><!-- cabecera --><scr<!-- comentario -->ipt>evil()</script><p id="seguro" data-nota="a > b">Texto limpio</p>'
        );
        expect(docIntercalado.querySelectorAll("script")).toHaveLength(0);
        expect(docIntercalado.getElementById("seguro").textContent).toBe("Texto limpio");
        expect(docIntercalado.getElementById("seguro").getAttribute("data-nota")).toBe("a > b");

        const docAnidado = parsearHtmlEnDocumentoPrueba(
            '<div id="caja"><!-- comentario <!-- anidado --><span class="ok">Visible</span></div>'
        );
        expect(docAnidado.getElementById("caja").textContent).toBe("Visible");
        expect(docAnidado.querySelector("span.ok").textContent).toBe("Visible");

        const docTruncado = parsearHtmlEnDocumentoPrueba(
            '<section id="raiz"><p>Antes</p><!-- comentario abierto <script>evil()</script><p>Despues</p>'
        );
        expect(docTruncado.querySelectorAll("script")).toHaveLength(0);
        expect(docTruncado.getElementById("raiz").textContent).toBe("Antes");
    });
});

describe("ui/dom.js — constructores seguros y formateadores", () => {
    it("formatea iniciales, horas, estados de red y limpia contenedores", () => {
        const doc = new DocumentoPrueba();
        const caja = crearElemento(doc, "div");
        caja.appendChild(crearElemento(doc, "span", { texto: "uno" }));
        caja.appendChild(crearElemento(doc, "span", { texto: "dos" }));
        limpiarContenedor(caja);
        expect(caja.firstChild).toBeNull();

        expect(obtenerInicialAvatar("  adriana ")).toBe("A");
        expect(obtenerInicialAvatar("")).toBe("?");
        expect(obtenerInicialAvatar(null)).toBe("?");

        expect(formatearHoraBreve("2026-12-03T9:05:22Z")).toBe("09:05");
        expect(formatearHoraBreve("14:32")).toBe("14:32");
        expect(formatearHoraBreve("ayer")).toBe("ayer");
        expect(formatearHoraBreve(null)).toBe("");

        expect(describirEstadoRed({ estadoRed: "Conectado" }).etiqueta).toBe("Conectado");
        expect(describirEstadoRed({ estadoRed: "Conectando" }).etiqueta).toBe("Conectando…");
        expect(
            describirEstadoRed({
                estadoRed: "Reconectando",
                intentosReconexion: 2,
                maxIntentosReconexion: 5
            })
        ).toEqual({
            etiqueta: "Reconectando 2/5",
            tono: "warning",
            textoBanner: "Reconectando al servidor · 2 de 5"
        });
        expect(describirEstadoRed({ estadoRed: "SinConexion" }).etiqueta).toBe("Sin conexión");
        expect(describirEstadoRed({ estadoRed: "Desconectado" }).etiqueta).toBe(
            "Servidor sin conectar"
        );
    });

    it("construye contactos, notificaciones y burbujas previniendo inyección XSS", () => {
        const doc = new DocumentoPrueba();
        const alSeleccionar = vi.fn();
        const itemOnline = construirItemContacto(
            doc,
            {
                id: 7,
                nombre: "Angela",
                estado: "Conectado",
                ultimoMensaje: "",
                ultimaHora: "10:15"
            },
            true,
            alSeleccionar
        );
        expect(itemOnline.getAttribute("data-contact-id")).toBe("7");
        expect(itemOnline.className).toContain("is-active");
        expect(itemOnline.textContent).toContain("En línea");
        itemOnline.click();
        expect(alSeleccionar).toHaveBeenCalledWith(7);

        const itemOffline = construirItemContacto(
            doc,
            {
                id: 8,
                nombre: "Ernesto",
                estado: "Desconectado",
                ultimoMensaje: "",
                ultimaHora: ""
            },
            false,
            alSeleccionar
        );
        expect(itemOffline.textContent).toContain("Sin conexión");

        const payloadXss = "<img src=x onerror=alert(1)><script>evil()</script>";
        const burbujaEntrante = construirBurbujaMensaje(
            doc,
            {
                id: 1,
                remitenteId: 2,
                contenido: payloadXss,
                fechaHora: "14:32",
                estado: "Entregado"
            },
            1,
            vi.fn()
        );
        expect(burbujaEntrante.className).toBe("message-bubble incoming");
        expect(burbujaEntrante.querySelector(".message-text").textContent).toBe(payloadXss);
        expect(burbujaEntrante.querySelectorAll("script")).toHaveLength(0);

        const burbujaSalienteSinHora = construirBurbujaMensaje(
            doc,
            {
                id: 2,
                remitenteId: 1,
                contenido: "Hola",
                fechaHora: "",
                estado: "Enviado"
            },
            1,
            vi.fn()
        );
        expect(burbujaSalienteSinHora.className).toBe("message-bubble outgoing");
        expect(burbujaSalienteSinHora.querySelector(".message-time").textContent).toBe("Enviado");

        const reintentarSpy = vi.fn();
        const burbujaFallida = construirBurbujaMensaje(
            doc,
            {
                id: 3,
                remitenteId: 1,
                contenido: "Falló",
                fechaHora: "14:35",
                estado: "Error"
            },
            1,
            reintentarSpy
        );
        expect(burbujaFallida.className).toBe("message-bubble outgoing failed");
        expect(burbujaFallida.querySelector(".message-time").textContent).toBe(
            "14:35 · No enviado"
        );
        burbujaFallida.querySelector(".retry-msg-btn").click();
        expect(reintentarSpy).toHaveBeenCalledWith(3);

        const avisoNoLeido = construirItemNotificacion(doc, {
            id: 4,
            tipo: "mensaje",
            mensaje: "Nuevo mensaje",
            fecha: "12:00",
            leida: false
        });
        expect(avisoNoLeido.className).toContain("is-unread");

        const avisoLeido = construirItemNotificacion(doc, {
            id: 5,
            tipo: "sesion",
            mensaje: "Bienvenido",
            fecha: "12:01",
            leida: true
        });
        expect(avisoLeido.className).toBe("notice-item");
    });
});

describe("ui/view.js — ciclo completo de pantallas, subvistas y reconexión", () => {
    it("gestiona login, modo clave, configuración avanzada y errores de acceso", () => {
        const doc = crearDocumentoDesdeIndexHtml();
        const apiApp = crearApiAppFalsa({
            direccionWs: "",
            estadoRed: "Desconectado"
        });

        const vista = montarVistaWisp(doc, apiApp, {
            urlWsInicial: "ws://127.0.0.1:8081",
            requiereClaveInicial: false
        });

        expect(doc.getElementById("login-screen").hidden).toBe(false);
        expect(doc.getElementById("app-screen").hidden).toBe(true);
        expect(doc.getElementById("login-password-group").hidden).toBe(true);
        expect(doc.getElementById("ws-url-input").value).toBe("ws://127.0.0.1:8081");

        apiApp.emitir({
            requiereClave: true,
            estadoRed: "Conectado",
            ultimoError: "Credenciales inválidas"
        });
        expect(doc.getElementById("login-password-group").hidden).toBe(false);
        expect(doc.getElementById("login-error").hidden).toBe(false);
        expect(doc.getElementById("login-error").textContent).toBe("Credenciales inválidas");

        doc.getElementById("toggle-advanced-btn").click();
        expect(doc.getElementById("login-advanced").hidden).toBe(false);
        doc.getElementById("ws-url-input").value = "ws://127.0.0.1:9001";
        doc.getElementById("save-ws-btn").click();
        expect(apiApp.inicializarConexionServidor).toHaveBeenCalledWith("ws://127.0.0.1:9001");

        doc.getElementById("toggle-advanced-btn").click();
        expect(doc.getElementById("login-advanced").hidden).toBe(true);

        doc.getElementById("login-user").value = "Adriana";
        doc.getElementById("login-password").value = "clave-demo";
        doc.getElementById("login-form").submit();
        expect(apiApp.autenticarEnServidor).toHaveBeenCalledWith("Adriana", "clave-demo");

        vista.desmontar();
    });

    it("sincroniza chat, directorio, avisos, perfil, ajustes, errores y cierre de sesión sin sessionStorage", () => {
        const doc = crearDocumentoDesdeIndexHtml();
        const apiApp = crearApiAppFalsa({
            estadoRed: "Conectado",
            autenticado: true,
            direccionWs: "",
            usuarioActual: { id: 1, nombre: "Adriana", estado: "Conectado" },
            contactos: [
                {
                    id: 2,
                    nombre: "Angela",
                    estado: "Conectado",
                    ultimoMensaje: "Hola",
                    ultimaHora: "14:10"
                },
                {
                    id: 3,
                    nombre: "Ernesto",
                    estado: "Desconectado",
                    ultimoMensaje: "",
                    ultimaHora: ""
                }
            ],
            notificaciones: [
                {
                    id: 1,
                    tipo: "sesion",
                    mensaje: "Bienvenida",
                    fecha: "14:00",
                    leida: false
                }
            ],
            noLeidas: 1
        });

        montarVistaWisp(doc, apiApp);

        expect(doc.getElementById("app-screen").hidden).toBe(false);
        expect(doc.getElementById("current-user-name").textContent).toBe("Hola, Adriana");
        expect(doc.getElementById("unread-badge").hidden).toBe(false);
        expect(doc.getElementById("unread-badge").textContent).toBe("1");
        expect(doc.getElementById("empty-view").hidden).toBe(false);

        doc.getElementById("contact-search").value = "inexistente";
        doc.getElementById("contact-search").dispatchEvent({ type: "input" });
        expect(doc.getElementById("contact-list").textContent).toContain(
            "No se encontraron contactos"
        );

        doc.getElementById("contact-search").value = "";
        doc.getElementById("contact-search").dispatchEvent({ type: "input" });

        doc.getElementById("empty-new-chat-btn").click();
        expect(apiApp.solicitarContactosRed).toHaveBeenCalledTimes(1);
        expect(doc.getElementById("new-chat-view").hidden).toBe(false);

        doc.getElementById("directory-search").value = "3";
        doc.getElementById("directory-search").dispatchEvent({ type: "input" });
        const botonesDirectorio = doc
            .getElementById("directory-results")
            .querySelectorAll(".contact-item");
        expect(botonesDirectorio).toHaveLength(1);

        botonesDirectorio[0].click();
        expect(apiApp.abrirConversacionRed).toHaveBeenCalledWith(3);
        expect(doc.getElementById("chat-view").hidden).toBe(false);
        expect(doc.getElementById("recipient-offline-banner").hidden).toBe(false);

        apiApp.abrirConversacionRed.mockReturnValueOnce(false);
        doc.getElementById("contact-list").querySelectorAll(".contact-item")[0].click();

        apiApp.emitir({
            cargandoHistorial: true,
            destinatarioActual: { id: 2, nombre: "Angela", estado: "Conectado" }
        });
        expect(doc.getElementById("recipient-offline-banner").hidden).toBe(true);
        expect(doc.getElementById("chat-contact-subtitle").textContent).toBe(
            "Sincronizando historial…"
        );
        expect(doc.getElementById("message-list").textContent).toContain(
            "Cargando historial…"
        );

        doc.getElementById("open-contact-info-btn").click();
        expect(doc.getElementById("contact-info-view").hidden).toBe(false);
        expect(doc.getElementById("info-contact-name").textContent).toBe("Angela");
        doc.getElementById("back-to-chat-btn").click();
        expect(doc.getElementById("chat-view").hidden).toBe(false);

        doc.getElementById("message-input").value = "   ";
        doc.getElementById("composer-form").submit();
        expect(doc.getElementById("message-input").value).toBe("   ");

        doc.getElementById("message-input").value = "Mensaje válido";
        doc.getElementById("composer-form").submit();
        expect(apiApp.enviarMensajeRed).toHaveBeenCalledWith("Mensaje válido");
        expect(doc.getElementById("message-input").value).toBe("");

        apiApp.emitir({
            requiereClave: true,
            mensajesActivos: [
                {
                    id: 49,
                    remitenteId: 1,
                    destinatarioId: 2,
                    contenido: "Mensaje entregado",
                    fechaHora: "14:39",
                    estado: "Entregado"
                }
            ]
        });
        expect(doc.getElementById("diag-auth-mode").textContent).toBe("Clave requerida");

        apiApp.emitir({
            cargandoHistorial: false,
            usuarioActual: null,
            mensajesActivos: [
                {
                    id: 50,
                    remitenteId: -1,
                    destinatarioId: 2,
                    contenido: "Intento fallido",
                    fechaHora: "14:40",
                    estado: "Error"
                }
            ],
            estadoRed: "Reconectando",
            intentosReconexion: 3,
            ultimoError: "Se perdió la conexión",
            ultimoIntentoDiagnostico: "Reintento 3/5"
        });

        expect(doc.getElementById("chat-network-banner").hidden).toBe(false);
        expect(doc.getElementById("chat-network-banner-text").textContent).toBe(
            "Reconectando al servidor · 3 de 5"
        );
        expect(doc.getElementById("message-input").disabled).toBe(true);
        expect(doc.getElementById("send-btn").disabled).toBe(true);
        expect(doc.getElementById("app-error-banner").hidden).toBe(false);

        doc.getElementById("message-list").querySelector(".retry-msg-btn").click();
        expect(apiApp.reintentarMensajeRed).toHaveBeenCalledWith(50);

        doc.getElementById("dismiss-error-btn").click();
        expect(apiApp.limpiarUltimoError).toHaveBeenCalledTimes(1);

        doc.getElementById("reconnect-manual-btn").click();
        expect(apiApp.inicializarConexionServidor).toHaveBeenCalledWith("");

        doc.querySelector('button[data-nav="notices"]').click();
        expect(doc.getElementById("notices-view").hidden).toBe(false);
        doc.getElementById("mark-all-read-btn").click();
        expect(apiApp.marcarTodasNotificacionesLeidas).toHaveBeenCalledTimes(1);
        expect(doc.getElementById("unread-badge").hidden).toBe(true);

        apiApp.emitir({ notificaciones: [] });
        expect(doc.getElementById("notices-list").textContent).toContain(
            "No tienes notificaciones"
        );

        doc.querySelector('button[data-nav="profile"]').click();
        expect(doc.getElementById("profile-view").hidden).toBe(false);

        doc.querySelector('button[data-nav="settings"]').click();
        expect(doc.getElementById("settings-view").hidden).toBe(false);
        doc.getElementById("settings-ws-input").value = "ws://127.0.0.1:8089";
        doc.getElementById("settings-save-ws-btn").click();
        expect(apiApp.inicializarConexionServidor).toHaveBeenCalledWith("ws://127.0.0.1:8089");

        doc.querySelector("[data-subview-back]").click();
        expect(doc.getElementById("app-screen").getAttribute("data-mobile-view")).toBe("list");

        doc.getElementById("mobile-back-btn").click();
        doc.querySelector('button[data-nav="chats"]').click();

        doc.getElementById("logout-open-btn").click();
        expect(doc.getElementById("logout-dialog").hidden).toBe(false);
        doc.getElementById("cancel-logout-btn").click();
        expect(doc.getElementById("logout-dialog").hidden).toBe(true);

        doc.getElementById("logout-open-btn").click();
        doc.getElementById("confirm-logout-btn").click();
        expect(apiApp.cerrarSesionRed).toHaveBeenCalledTimes(1);
        expect(doc.getElementById("login-screen").hidden).toBe(false);
    });

    it("persiste wisp.activeContactId en sessionStorage, restaura una sola vez tras recarga y limpia al salir", () => {
        const storage = crearSessionStorageMemoria();
        globalThis.sessionStorage = storage;
        storage.setItem("wisp.activeContactId", "5");

        const doc = crearDocumentoDesdeIndexHtml();
        const apiApp = crearApiAppFalsa({
            autenticado: true,
            estadoRed: "Conectado",
            usuarioActual: { id: 1, nombre: "Adriana", estado: "Conectado" },
            contactos: [
                {
                    id: 2,
                    nombre: "Angela",
                    estado: "Conectado",
                    ultimoMensaje: "",
                    ultimaHora: ""
                }
            ]
        });

        montarVistaWisp(doc, apiApp);
        expect(apiApp.abrirConversacionRed).not.toHaveBeenCalled();

        apiApp.emitir({
            contactos: [
                {
                    id: 5,
                    nombre: "Carlos",
                    estado: "Desconectado",
                    ultimoMensaje: "Hola",
                    ultimaHora: "09:10"
                }
            ]
        });

        expect(apiApp.abrirConversacionRed).toHaveBeenCalledTimes(1);
        expect(apiApp.abrirConversacionRed).toHaveBeenCalledWith(5);
        expect(doc.getElementById("chat-view").hidden).toBe(false);

        apiApp.emitir({ destinatarioActual: null });
        expect(apiApp.abrirConversacionRed).toHaveBeenCalledTimes(1);

        doc.getElementById("contact-list").querySelector(".contact-item").click();
        expect(storage.setItem).toHaveBeenCalledWith("wisp.activeContactId", "5");

        doc.getElementById("open-contact-info-btn").click();
        expect(doc.getElementById("info-contact-status-text").textContent).toBe("Desconectado");
        apiApp.emitir({ destinatarioActual: null });
        expect(doc.getElementById("empty-view").hidden).toBe(false);

        doc.getElementById("logout-open-btn").click();
        doc.getElementById("confirm-logout-btn").click();
        expect(storage.removeItem).toHaveBeenCalledWith("wisp.activeContactId");
    });
});

describe("main.js — descubrimiento de configuración e inicialización", () => {
    it("construye URLs ws/wss y maneja fallbacks de /api/config", async () => {
        expect(construirUrlServidorWs(undefined)).toBe("ws://127.0.0.1:8080");
        expect(
            construirUrlServidorWs({
                location: { hostname: "", protocol: "http:" }
            })
        ).toBe("ws://127.0.0.1:8080");
        expect(
            construirUrlServidorWs(
                { location: { hostname: "chat.example.org", protocol: "https:" } },
                9443
            )
        ).toBe("wss://chat.example.org:9443");

        expect(await cargarConfiguracionRemota(null)).toEqual({
            wsPort: 8080,
            authRequired: false
        });
        expect(await cargarConfiguracionRemota(async () => null)).toEqual({
            wsPort: 8080,
            authRequired: false
        });
        expect(await cargarConfiguracionRemota(async () => ({ ok: false }))).toEqual({
            wsPort: 8080,
            authRequired: false
        });
        expect(
            await cargarConfiguracionRemota(async () => ({
                ok: true,
                json: async () => ({ wsPort: -1 })
            }))
        ).toEqual({
            wsPort: 8080,
            authRequired: false
        });
        expect(
            await cargarConfiguracionRemota(async () => {
                throw new Error("Sin red");
            })
        ).toEqual({
            wsPort: 8080,
            authRequired: false
        });
    });

    it("monta la aplicación completa cuando existe #wisp-app-root y omite documentos sin raíz", async () => {
        const sinRaiz = await iniciarWispWeb({
            doc: new DocumentoPrueba()
        });
        expect(sinRaiz).toBeNull();

        const doc = crearDocumentoDesdeIndexHtml();
        const apiApp = crearApiAppFalsa();
        const fetchMock = vi.fn(async () => ({
            ok: true,
            json: async () => ({ wsPort: 8095, authRequired: true })
        }));

        const iniciado = await iniciarWispWeb({
            doc,
            win: { location: { hostname: "localhost", protocol: "http:" } },
            fetchFn: fetchMock,
            apiApp
        });

        expect(fetchMock).toHaveBeenCalledWith("/api/config", {
            headers: { Accept: "application/json" }
        });
        expect(iniciado.wsUrl).toBe("ws://localhost:8095");
        expect(apiApp.inicializarConexionServidor).toHaveBeenCalledWith(
            "ws://localhost:8095"
        );
        expect(doc.getElementById("login-password-group").hidden).toBe(false);
    });
});
