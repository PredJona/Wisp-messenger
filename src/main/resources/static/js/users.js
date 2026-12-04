
// Usuarios de prueba de Wisp Messenger.
// Estos datos son temporales; luego vendrán del servidor.

let usuarios = [
    {
        id: 1,
        nombre: "Adriana",
        estado: "Conectado"
    },
    {
        id: 2,
        nombre: "Angela",
        estado: "Conectado"
    },
    {
        id: 3,
        nombre: "Ernesto",
        estado: "Desconectado"
    }
];

// Devuelve todos los usuarios.
export function obtenerUsuarios() {
    return usuarios;
}

// Busca un usuario utilizando su ID.
export function buscarUsuario(id) {
    return usuarios.find(usuario => usuario.id === id);
}

// Cambia el estado de conexión de un usuario.
export function cambiarEstadoUsuario(id, nuevoEstado) {

    const usuario = buscarUsuario(id);

    if (usuario === undefined) {
        return false;
    }

    usuario.estado = nuevoEstado;

    return true;
}

// El modo conectado sustituye los datos de demostración por el catálogo del servidor.
export function sincronizarUsuarios(lista) {
    usuarios = lista.map(usuario => ({ ...usuario }));
}
