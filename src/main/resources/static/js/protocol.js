/*
 * Wisp Messenger
 * Modulo: Protocolo de aplicacion sobre WebSocket (texto UTF-8 + Base64URL)
 */

const ALFABETO_BASE64URL =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

const TABLA_DECODIFICACION = (() => {
    const tabla = new Int8Array(128).fill(-1);
    for (let i = 0; i < ALFABETO_BASE64URL.length; i++) {
        tabla[ALFABETO_BASE64URL.charCodeAt(i)] = i;
    }
    tabla["+".charCodeAt(0)] = 62;
    tabla["/".charCodeAt(0)] = 63;
    return tabla;
})();

const codificadorTexto = new globalThis.TextEncoder();
const decodificadorTexto = new globalThis.TextDecoder();

const MAPA_ESTADOS_MENSAJE = {
    ENVIADO: "Enviado",
    ENTREGADO: "Entregado",
    PENDIENTE: "Pendiente",
    NO_ENTREGADO: "Error",
    ERROR: "Error"
};

const MAPA_ESTADOS_USUARIO = {
    CONECTADO: "Conectado",
    ONLINE: "Conectado",
    DESCONECTADO: "Desconectado",
    OFFLINE: "Desconectado",
    AUSENTE: "Ausente"
};

/*
 * Normaliza el estado de entrega de un mensaje proveniente del servidor.
 */
export function normalizarEstado(estado) {
    const clave = String(estado || "")
        .trim()
        .toUpperCase()
        .replace(/\s+/g, "_");
    return MAPA_ESTADOS_MENSAJE[clave] || "Pendiente";
}

function normalizarEstadoUsuario(estado) {
    const texto = String(estado || "").trim();
    return MAPA_ESTADOS_USUARIO[texto.toUpperCase()] || texto || "Desconectado";
}

/*
 * Codifica una cadena UTF-8 en Base64URL sin relleno ('=').
 */
export function codificarBase64Url(texto) {
    const cadena = texto === null || texto === undefined ? "" : String(texto);
    const bytes = codificadorTexto.encode(cadena);
    if (bytes.length === 0) {
        return "";
    }

    let salida = "";
    const resto = bytes.length % 3;
    const limiteCompleto = bytes.length - resto;

    for (let i = 0; i < limiteCompleto; i += 3) {
        const b0 = bytes[i];
        const b1 = bytes[i + 1];
        const b2 = bytes[i + 2];
        salida +=
            ALFABETO_BASE64URL[b0 >> 2] +
            ALFABETO_BASE64URL[((b0 & 0x03) << 4) | (b1 >> 4)] +
            ALFABETO_BASE64URL[((b1 & 0x0f) << 2) | (b2 >> 6)] +
            ALFABETO_BASE64URL[b2 & 0x3f];
    }

    if (resto === 1) {
        const b0 = bytes[limiteCompleto];
        salida +=
            ALFABETO_BASE64URL[b0 >> 2] +
            ALFABETO_BASE64URL[(b0 & 0x03) << 4];
    } else if (resto === 2) {
        const b0 = bytes[limiteCompleto];
        const b1 = bytes[limiteCompleto + 1];
        salida +=
            ALFABETO_BASE64URL[b0 >> 2] +
            ALFABETO_BASE64URL[((b0 & 0x03) << 4) | (b1 >> 4)] +
            ALFABETO_BASE64URL[(b1 & 0x0f) << 2];
    }

    return salida;
}

/*
 * Decodifica una cadena Base64URL (con o sin relleno) hacia UTF-8.
 */
export function decodificarBase64Url(valor) {
    if (!valor) {
        return "";
    }

    const limpio = String(valor).trim().replace(/=+$/, "");
    if (limpio.length === 0) {
        return "";
    }

    if (limpio.length % 4 === 1) {
        throw new Error("Longitud Base64URL invalida.");
    }

    const salida = new Uint8Array(Math.floor((limpio.length * 3) / 4));
    let acumulador = 0;
    let bits = 0;
    let indiceSalida = 0;

    for (let i = 0; i < limpio.length; i++) {
        const codigo = limpio.charCodeAt(i);
        const sexteto = codigo < 128 ? TABLA_DECODIFICACION[codigo] : -1;
        if (sexteto < 0) {
            throw new Error("Caracter Base64URL invalido.");
        }
        acumulador = ((acumulador << 6) | sexteto) & 0xfff;
        bits += 6;
        if (bits >= 8) {
            bits -= 8;
            salida[indiceSalida++] = (acumulador >> bits) & 0xff;
        }
    }

    return decodificadorTexto.decode(salida);
}

// Constructores de tramas Cliente -> Servidor

export function construirLogin(identificador, clave = "") {
    return (
        "LOGIN|" +
        codificarBase64Url(String(identificador).trim()) +
        "|" +
        codificarBase64Url(String(clave))
    );
}

export function construirResume(token) {
    return "RESUME|" + String(token).trim();
}

export function construirLogout() {
    return "LOGOUT";
}

export function construirUsers() {
    return "USERS";
}

export function construirSend(destinatarioId, contenido, clientTempId = "") {
    return (
        "SEND|" +
        Number(destinatarioId) +
        "|" +
        codificarBase64Url(contenido) +
        "|" +
        String(clientTempId)
    );
}

export function construirHistory(otroUsuarioId) {
    return "HISTORY|" + Number(otroUsuarioId);
}

export function construirAckDelivered(idMensaje) {
    return "ACK_DELIVERED|" + Number(idMensaje);
}

function parsearListaUsuarios(bloque) {
    if (!bloque) {
        return [];
    }

    const entradas = bloque.split(";").filter(Boolean);
    return entradas.map(entrada => {
        const campos = entrada.split(",");
        const id = Number(campos[0]);
        if (campos.length < 3 || !Number.isInteger(id) || id <= 0) {
            throw new Error("Entrada USERS_LIST invalida.");
        }
        return {
            id,
            nombre: decodificarBase64Url(campos[1]),
            estado: normalizarEstadoUsuario(campos[2])
        };
    });
}

/*
 * Parsea una trama Servidor -> Cliente en un objeto estructurado.
 */
export function parsearTramaServidor(trama) {
    if (typeof trama !== "string") {
        return { tipo: "UNKNOWN", raw: String(trama || "") };
    }

    const textoLimpio = trama.trim();
    if (!textoLimpio) {
        return { tipo: "UNKNOWN", raw: "" };
    }

    const p = textoLimpio.split("|");
    const comando = p[0];

    try {
        switch (comando) {
            case "CONNECTED": {
                const modoAuth = p[1] || "LOCAL_DEV";
                return {
                    tipo: "CONNECTED",
                    modoAuth,
                    requiereClave: modoAuth === "AUTH_REQUIRED"
                };
            }

            case "LOGIN_OK": {
                const idUsuario = Number(p[1]);
                if (p.length < 3 || !Number.isInteger(idUsuario) || idUsuario <= 0) {
                    return { tipo: "UNKNOWN", raw: textoLimpio };
                }
                return {
                    tipo: "LOGIN_OK",
                    idUsuario,
                    nombre: decodificarBase64Url(p[2]),
                    tokenSesion: p[3] || ""
                };
            }

            case "LOGOUT_OK":
                return { tipo: "LOGOUT_OK" };

            case "USERS_LIST":
                return {
                    tipo: "USERS_LIST",
                    usuarios: parsearListaUsuarios(p[1] || "")
                };

            case "USER_STATUS": {
                const id = Number(p[1]);
                if (p.length < 4 || !Number.isInteger(id) || id <= 0) {
                    return { tipo: "UNKNOWN", raw: textoLimpio };
                }
                return {
                    tipo: "USER_STATUS",
                    usuario: {
                        id,
                        nombre: decodificarBase64Url(p[2]),
                        estado: normalizarEstadoUsuario(p[3])
                    }
                };
            }

            case "SENT": {
                const idMensaje = Number(p[1]);
                if (p.length < 3 || !Number.isInteger(idMensaje) || idMensaje <= 0) {
                    return { tipo: "UNKNOWN", raw: textoLimpio };
                }
                return {
                    tipo: "SENT",
                    idMensaje,
                    estado: normalizarEstado(p[2]),
                    fechaHora: p[3] || "",
                    clientTempId: p[4] || ""
                };
            }

            case "MESSAGE": {
                const idMensaje = Number(p[1]);
                const remitenteId = Number(p[2]);
                if (
                    p.length < 7 ||
                    !Number.isInteger(idMensaje) ||
                    idMensaje <= 0 ||
                    !Number.isInteger(remitenteId) ||
                    remitenteId <= 0
                ) {
                    return { tipo: "UNKNOWN", raw: textoLimpio };
                }
                return {
                    tipo: "MESSAGE",
                    idMensaje,
                    remitenteId,
                    nombreRemitente: decodificarBase64Url(p[3]),
                    contenido: decodificarBase64Url(p[4]),
                    fechaHora: p[5],
                    estado: normalizarEstado(p[6])
                };
            }

            case "MESSAGE_STATUS": {
                const idMensaje = Number(p[1]);
                if (p.length < 3 || !Number.isInteger(idMensaje) || idMensaje <= 0) {
                    return { tipo: "UNKNOWN", raw: textoLimpio };
                }
                return {
                    tipo: "MESSAGE_STATUS",
                    idMensaje,
                    estado: normalizarEstado(p[2])
                };
            }

            case "HISTORY_START": {
                const idConversacion = Number(p[1]);
                if (p.length < 2 || !Number.isInteger(idConversacion) || idConversacion <= 0) {
                    return { tipo: "UNKNOWN", raw: textoLimpio };
                }
                return {
                    tipo: "HISTORY_START",
                    idConversacion,
                    otroUsuarioId: p[2] ? Number(p[2]) : null
                };
            }

            case "HISTORY_ITEM": {
                const idMensaje = Number(p[1]);
                const remitenteId = Number(p[2]);
                const destinatarioId = Number(p[3]);
                if (
                    p.length < 7 ||
                    !Number.isInteger(idMensaje) ||
                    idMensaje <= 0 ||
                    !Number.isInteger(remitenteId) ||
                    remitenteId <= 0 ||
                    !Number.isInteger(destinatarioId) ||
                    destinatarioId <= 0
                ) {
                    return { tipo: "UNKNOWN", raw: textoLimpio };
                }
                return {
                    tipo: "HISTORY_ITEM",
                    idMensaje,
                    remitenteId,
                    destinatarioId,
                    contenido: decodificarBase64Url(p[4]),
                    fechaHora: p[5],
                    estado: normalizarEstado(p[6])
                };
            }

            case "HISTORY_END":
                return {
                    tipo: "HISTORY_END",
                    idConversacion: p[1] ? Number(p[1]) : null,
                    otroUsuarioId: p[2] ? Number(p[2]) : null
                };

            case "HISTORY_EMPTY":
                return {
                    tipo: "HISTORY_EMPTY",
                    otroUsuarioId: p[1] ? Number(p[1]) : null
                };

            case "ERROR": {
                if (p.length < 2) {
                    return { tipo: "UNKNOWN", raw: textoLimpio };
                }
                if (p.length >= 3) {
                    return {
                        tipo: "ERROR",
                        codigo: p[1],
                        mensaje: decodificarBase64Url(p[2])
                    };
                }
                return {
                    tipo: "ERROR",
                    codigo: "",
                    mensaje: decodificarBase64Url(p[1])
                };
            }

            default:
                return { tipo: "UNKNOWN", raw: textoLimpio };
        }
    } catch {
        return { tipo: "UNKNOWN", raw: textoLimpio };
    }
}
