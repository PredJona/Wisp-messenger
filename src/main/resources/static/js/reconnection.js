
/*
 * Wisp Messenger
 * Modulo: Reconexion automatica
 */

let intentosReconexion = 0;

const MAX_INTENTOS = 5;
const TIEMPO_ESPERA = 3000;


// Registra un nuevo intento.
export function registrarIntento() {

    if (intentosReconexion >= MAX_INTENTOS) {
        return false;
    }

    intentosReconexion++;

    console.log(
        "Intento de reconexion:",
        intentosReconexion
    );

    return true;
}


// Consulta los intentos realizados.
export function obtenerIntentosReconexion() {
    return intentosReconexion;
}


// Reinicia el contador.
export function reiniciarIntentos() {
    intentosReconexion = 0;
}


// Consulta el tiempo de espera.
export function obtenerTiempoEspera() {
    return TIEMPO_ESPERA;
}


// Comprueba si podemos volver a intentar.
export function puedeReconectar() {
    return intentosReconexion < MAX_INTENTOS;
}

