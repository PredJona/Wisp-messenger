// Adaptador del protocolo de WISP_FINAL.zip: UTF-8 + Base64 URL-safe.
export function codificar(texto) {
    const bytes = new TextEncoder().encode(texto);
    return btoa(String.fromCharCode(...bytes)).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
}

export function decodificar(texto) {
    const binario = atob(texto.replaceAll("-", "+").replaceAll("_", "/"));
    return new TextDecoder("utf-8", { fatal: true }).decode(Uint8Array.from(binario, c => c.charCodeAt(0)));
}

export function comandoEnvio(destinatario, contenido) {
    return "SEND|" + destinatario + "|" + codificar(contenido);
}

export function interpretar(trama) {
    const [tipo, ...p] = trama.split("|");
    switch (tipo) {
        case "CONNECTED":
            return { tipo };
        case "LOGIN_OK":
            return { tipo, id: Number(p[0]), nombre: decodificar(p[1]) };
        case "CONTACTS":
            return { tipo, usuarios: p.map(c => {
                const [id, nombre, conectado] = c.split(",");
                return { id: Number(id), nombre: decodificar(nombre),
                    estado: conectado === "1" ? "Conectado" : "Desconectado" };
            }) };
        case "SENT":
        case "MESSAGE":
        case "HISTORY_ITEM":
            return { tipo, mensaje: { id: Number(p[0]), remitenteId: Number(p[1]),
                destinatarioId: Number(p[2]), contenido: decodificar(p[3]),
                fechaHora: p[4], estado: p[5] } };
        case "HISTORY_START":
        case "HISTORY_END":
            return { tipo, contacto: Number(p[0]) };
        case "ERROR":
            return { tipo, detalle: decodificar(p[0]) };
        default:
            throw new Error("Trama de servidor no reconocida.");
    }
}
