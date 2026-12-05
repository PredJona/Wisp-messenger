/*
 * Wisp Messenger
 * Modulo: Gestion de usuarios y contactos
 */

// El catálogo procede exclusivamente del servidor.
let usuarios = [];

// Devuelve todos los usuarios.
export function obtenerUsuarios() {
    return usuarios;
}

// Busca un usuario utilizando su ID.
export function buscarUsuario(id) {
    return usuarios.find(usuario => usuario.id === id);
}

// Cambia el estado de conexion de un usuario.
export function cambiarEstadoUsuario(id, nuevoEstado) {
    const usuario = buscarUsuario(id);

    if (usuario === undefined) {
        return false;
    }

    usuario.estado = nuevoEstado;

    return true;
}

// Sincroniza el catalogo completo con la lista reportada por el servidor.
export function sincronizarUsuarios(listaServidor) {
    if (!Array.isArray(listaServidor)) {
        return usuarios;
    }

    const sincronizados = [];

    for (const entrada of listaServidor) {
        const id = Number(entrada?.id);
        const nombre = String(entrada?.nombre || "").trim();

        if (!Number.isInteger(id) || id <= 0 || !nombre) {
            continue;
        }

        const estado = entrada.estado || "Desconectado";
        const existente = buscarUsuario(id);

        if (existente) {
            existente.nombre = nombre;
            existente.estado = estado;
            sincronizados.push(existente);
        } else {
            sincronizados.push({ id, nombre, estado });
        }
    }

    usuarios = sincronizados;
    return usuarios;
}

// Actualiza un usuario existente o lo inserta si no estaba registrado.
export function actualizarOInsertarUsuario(usuario) {
    const id = Number(usuario?.id);
    const nombre = String(usuario?.nombre || "").trim();

    if (!Number.isInteger(id) || id <= 0 || !nombre) {
        return null;
    }

    const estado = usuario.estado || "Desconectado";
    const existente = buscarUsuario(id);

    if (existente) {
        existente.nombre = nombre;
        existente.estado = estado;
        return existente;
    }

    const nuevoUsuario = { id, nombre, estado };
    usuarios.push(nuevoUsuario);
    return nuevoUsuario;
}

// Filtra usuarios por coincidencia parcial de nombre y exclusion opcional de ID.
export function filtrarUsuarios(texto, excluirId = null) {
    const termino = String(texto || "").trim().toLowerCase();

    return usuarios.filter(usuario => {
        if (excluirId !== null && usuario.id === excluirId) {
            return false;
        }
        if (!termino) {
            return true;
        }
        return usuario.nombre.toLowerCase().includes(termino);
    });
}

// Vacía el catálogo al terminar la sesión.
export function restablecerUsuariosPorDefecto() {
    usuarios = [];
    return usuarios;
}
