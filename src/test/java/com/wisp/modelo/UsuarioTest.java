package com.wisp.modelo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class UsuarioTest {

    @Test
    void creaUsuarioValidoConEstadoDesconectadoPorDefecto() {
        Usuario usuario = new Usuario(1, "  Adriana  ");

        assertEquals(1, usuario.obtenerIdUsuario());
        assertEquals("Adriana", usuario.obtenerNombreUsuario());
        assertEquals(Usuario.ESTADO_DESCONECTADO, usuario.obtenerEstadoConexion());
        assertFalse(usuario.estaConectado());
    }

    @Test
    void rechazaIdentificadorNoPositivo() {
        assertThrows(IllegalArgumentException.class, () -> new Usuario(0, "Adriana"));
        assertThrows(IllegalArgumentException.class, () -> new Usuario(-5, "Adriana"));
    }

    @Test
    void rechazaNombreVacioNuloOExcesivamenteLargo() {
        assertThrows(IllegalArgumentException.class, () -> new Usuario(1, null));
        assertThrows(IllegalArgumentException.class, () -> new Usuario(1, "   "));
        String nombreLargo = "A".repeat(Usuario.LONGITUD_MAXIMA_NOMBRE + 1);
        assertThrows(IllegalArgumentException.class, () -> new Usuario(1, nombreLargo));
    }

    @Test
    void cambiaEstadoConexionConValoresPermitidosYNormalizaMayusculas() {
        Usuario usuario = new Usuario(2, "Angela");

        usuario.cambiarEstadoConexion("conectado");
        assertTrue(usuario.estaConectado());
        assertEquals(Usuario.ESTADO_CONECTADO, usuario.obtenerEstadoConexion());

        usuario.cambiarEstadoConexion("AUSENTE");
        assertFalse(usuario.estaConectado());
        assertEquals(Usuario.ESTADO_AUSENTE, usuario.obtenerEstadoConexion());

        usuario.cambiarEstadoConexion("Desconectado");
        assertEquals(Usuario.ESTADO_DESCONECTADO, usuario.obtenerEstadoConexion());
    }

    @Test
    void rechazaEstadoConexionInvalidoOVacio() {
        Usuario usuario = new Usuario(3, "Ernesto");

        assertThrows(IllegalArgumentException.class, () -> usuario.cambiarEstadoConexion(null));
        assertThrows(IllegalArgumentException.class, () -> usuario.cambiarEstadoConexion("  "));
        assertThrows(IllegalArgumentException.class, () -> usuario.cambiarEstadoConexion("Invisible"));
    }

    @Test
    void comparaIgualdadPorIdentificador() {
        Usuario primero = new Usuario(10, "Adriana");
        Usuario mismoId = new Usuario(10, "OtroNombre");
        Usuario diferente = new Usuario(11, "Adriana");

        assertEquals(primero, mismoId);
        assertEquals(primero.hashCode(), mismoId.hashCode());
        assertNotEquals(primero, diferente);
    }
}
