/*
 * Wisp Messenger
 * Modulo UI: Constructores DOM seguros (sin inyeccion HTML)
 */

export function crearElemento(doc, etiqueta, opciones = {}) {
    const elemento = doc.createElement(etiqueta);

    if (opciones.clase) {
        elemento.className = opciones.clase;
    }
    if (opciones.texto !== undefined) {
        elemento.textContent = String(opciones.texto);
    }
    if (opciones.atributos) {
        for (const [clave, valor] of Object.entries(opciones.atributos)) {
            elemento.setAttribute(clave, String(valor));
        }
    }

    return elemento;
}

export function limpiarContenedor(contenedor) {
    while (contenedor.firstChild) {
        contenedor.removeChild(contenedor.firstChild);
    }
}

export function obtenerInicialAvatar(nombre) {
    const limpio = String(nombre || "").trim();
    return limpio ? limpio.charAt(0).toUpperCase() : "?";
}

export function formatearHoraBreve(fechaHora) {
    const texto = String(fechaHora || "").trim();
    const coincidencia = /(\d{1,2}):(\d{2})/.exec(texto);
    if (!coincidencia) {
        return texto;
    }
    return coincidencia[1].padStart(2, "0") + ":" + coincidencia[2];
}

export function describirEstadoRed(snapshot) {
    switch (snapshot.estadoRed) {
        case "Conectado":
            return {
                etiqueta: "Conectado",
                tono: "online",
                textoBanner: ""
            };
        case "Conectando":
            return {
                etiqueta: "Conectando…",
                tono: "warning",
                textoBanner: "Conectando con el servidor…"
            };
        case "Reconectando":
            return {
                etiqueta:
                    "Reconectando " +
                    snapshot.intentosReconexion +
                    "/" +
                    snapshot.maxIntentosReconexion,
                tono: "warning",
                textoBanner:
                    "Reconectando al servidor · " +
                    snapshot.intentosReconexion +
                    " de " +
                    snapshot.maxIntentosReconexion
            };
        case "SinConexion":
            return {
                etiqueta: "Sin conexión",
                tono: "error",
                textoBanner: "No pudimos conectar con el servidor"
            };
        default:
            return {
                etiqueta: "Servidor sin conectar",
                tono: "offline",
                textoBanner: "No pudimos conectar con el servidor"
            };
    }
}

export function construirItemContacto(doc, contacto, activo, alSeleccionar) {
    const enLinea = contacto.estado === "Conectado";
    const boton = crearElemento(doc, "button", {
        clase: activo ? "contact-item is-active" : "contact-item",
        atributos: {
            type: "button",
            role: "listitem",
            "data-contact-id": contacto.id
        }
    });

    const contenedorAvatar = crearElemento(doc, "span", {
        clase: "contact-avatar-wrap"
    });
    contenedorAvatar.appendChild(
        crearElemento(doc, "span", {
            clase: "avatar",
            texto: obtenerInicialAvatar(contacto.nombre)
        })
    );
    contenedorAvatar.appendChild(
        crearElemento(doc, "span", {
            clase: enLinea ? "contact-dot is-online" : "contact-dot"
        })
    );

    const cuerpo = crearElemento(doc, "span", {
        clase: "contact-item-body"
    });
    const filaSuperior = crearElemento(doc, "span", {
        clase: "contact-item-top"
    });
    filaSuperior.appendChild(
        crearElemento(doc, "strong", {
            clase: "contact-item-name",
            texto: contacto.nombre
        })
    );
    filaSuperior.appendChild(
        crearElemento(doc, "span", {
            clase: "contact-item-time",
            texto: formatearHoraBreve(contacto.ultimaHora)
        })
    );

    const textoPrevio =
        contacto.ultimoMensaje || (enLinea ? "En línea" : "Sin conexión");
    const vistaPrevia = crearElemento(doc, "span", {
        clase: "contact-item-preview",
        texto: textoPrevio
    });

    cuerpo.appendChild(filaSuperior);
    cuerpo.appendChild(vistaPrevia);

    boton.appendChild(contenedorAvatar);
    boton.appendChild(cuerpo);

    boton.addEventListener("click", () => {
        alSeleccionar(contacto.id);
    });

    return boton;
}

export function construirBurbujaMensaje(
    doc,
    mensaje,
    idUsuarioActual,
    alReintentar
) {
    const esSaliente = mensaje.remitenteId === idUsuarioActual;
    const esFallido = esSaliente && mensaje.estado === "Error";

    let clase = "message-bubble incoming";
    if (esSaliente) {
        clase = esFallido
            ? "message-bubble outgoing failed"
            : "message-bubble outgoing";
    }

    const burbuja = crearElemento(doc, "article", {
        clase,
        atributos: {
            "data-message-id": mensaje.id,
            "data-status": mensaje.estado
        }
    });

    burbuja.appendChild(
        crearElemento(doc, "p", {
            clase: "message-text",
            texto: mensaje.contenido
        })
    );

    const meta = crearElemento(doc, "div", {
        clase: "message-meta"
    });
    const hora = formatearHoraBreve(mensaje.fechaHora);

    if (esSaliente) {
        const etiquetaEstado = esFallido ? "No enviado" : mensaje.estado;
        const textoPie = hora ? hora + " · " + etiquetaEstado : etiquetaEstado;
        meta.appendChild(
            crearElemento(doc, "span", {
                clase: "message-time",
                texto: textoPie
            })
        );

        if (esFallido) {
            const botonReintentar = crearElemento(doc, "button", {
                clase: "retry-msg-btn",
                texto: "Reintentar",
                atributos: { type: "button" }
            });
            botonReintentar.addEventListener("click", () => {
                alReintentar(mensaje.id);
            });
            meta.appendChild(botonReintentar);
        }
    } else {
        meta.appendChild(
            crearElemento(doc, "span", {
                clase: "message-time",
                texto: hora
            })
        );
    }

    burbuja.appendChild(meta);
    return burbuja;
}

export function construirItemNotificacion(doc, notificacion) {
    const item = crearElemento(doc, "div", {
        clase: notificacion.leida ? "notice-item" : "notice-item is-unread",
        atributos: {
            role: "listitem",
            "data-notice-id": notificacion.id
        }
    });

    const cabecera = crearElemento(doc, "div", {
        clase: "notice-top"
    });
    cabecera.appendChild(
        crearElemento(doc, "span", {
            clase: "notice-type",
            texto: notificacion.tipo
        })
    );
    cabecera.appendChild(
        crearElemento(doc, "span", {
            clase: "notice-time",
            texto: formatearHoraBreve(notificacion.fecha)
        })
    );

    item.appendChild(cabecera);
    item.appendChild(
        crearElemento(doc, "p", {
            clase: "notice-message",
            texto: notificacion.mensaje
        })
    );

    return item;
}
