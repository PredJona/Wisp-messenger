package com.wisp.servicio;

import com.wisp.demo.SistemaMensajeria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wisp.modelo.ArchivoAdjunto;
import com.wisp.modelo.Conversacion;
import com.wisp.modelo.Mensaje;
import com.wisp.modelo.Usuario;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SistemaMensajeriaTest {

    private SistemaMensajeria sistema;
    private Usuario adriana;
    private Usuario angela;
    private Usuario ernesto;

    @BeforeEach
    void prepararSistema() {
        sistema = new SistemaMensajeria();
        adriana = new Usuario(1, "Adriana");
        angela = new Usuario(2, "Angela");
        ernesto = new Usuario(3, "Ernesto");
    }

    @Test
    void registraUsuariosYEvitaDuplicadosDeIdONombre() {
        assertTrue(sistema.registrarUsuario(adriana));
        assertFalse(sistema.registrarUsuario(new Usuario(1, "OtroNombre")));
        assertFalse(sistema.registrarUsuario(new Usuario(99, "adriana")));
        assertEquals(1, sistema.obtenerUsuariosRegistrados().size());
        assertSame(adriana, sistema.buscarUsuarioPorId(1));
    }

    @Test
    void flujoCompletoDeSesionConversacionYEnvioDeMensajesEnMemoria() {
        angela.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);
        sistema.iniciarSesion(adriana);
        sistema.seleccionarDestinatario(angela);
        sistema.crearConversacion();

        assertTrue(adriana.estaConectado());
        assertTrue(sistema.enviarMensaje("Hola Angela"));
        assertTrue(sistema.enviarMensaje("¿Avanzamos con Wisp?"));

        List<Mensaje> historial = sistema.obtenerMensajesConversacionActiva();
        assertEquals(2, historial.size());
        assertEquals("Hola Angela", historial.get(0).obtenerContenido());
        assertEquals(Mensaje.ESTADO_ENVIADO, historial.get(1).obtenerEstadoEnvio());
        assertEquals(1, sistema.buscarMensajesEnConversacionActiva("wisp").size());
    }

    @Test
    void rechazaEnvioSiDestinatarioEstaDesconectadoOMensajeEsVacio() {
        sistema.iniciarSesion(adriana);
        sistema.seleccionarDestinatario(ernesto);
        sistema.crearConversacion();

        assertFalse(sistema.enviarMensaje("Hola Ernesto"));

        ernesto.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);
        assertFalse(sistema.enviarMensaje("   "));
        assertTrue(sistema.enviarMensaje("Ahora sí conectado"));
        assertEquals(1, sistema.obtenerMensajesConversacionActiva().size());
    }

    @Test
    void enviaMensajesDeArchivoYAvisosDeSistemaPolimorficamente() {
        angela.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);
        sistema.iniciarSesion(adriana);
        sistema.seleccionarDestinatario(angela);
        sistema.crearConversacion();

        ArchivoAdjunto archivoValido = new ArchivoAdjunto(
                "diagrama.png", "image/png", 1500, adriana, angela);
        ArchivoAdjunto archivoInvalido = new ArchivoAdjunto(
                "", "image/png", -10, adriana, angela);

        assertTrue(sistema.enviarMensajeArchivo("Diagrama UML", archivoValido));
        assertFalse(sistema.enviarMensajeArchivo("Archivo roto", archivoInvalido));
        assertTrue(sistema.enviarAvisoSistema("Angela se conectó"));

        List<Mensaje> mensajes = sistema.obtenerMensajesConversacionActiva();
        assertEquals(2, mensajes.size());
        assertEquals("ARCHIVO", mensajes.get(0).obtenerTipo());
        assertEquals("SISTEMA", mensajes.get(1).obtenerTipo());
    }

    @Test
    void reutilizaConversacionExistenteAlVolverASeleccionarMismoContacto() {
        angela.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);
        ernesto.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);

        sistema.iniciarSesion(adriana);
        sistema.seleccionarDestinatario(angela);
        sistema.crearConversacion();
        Conversacion primera = sistema.obtenerConversacionActiva();
        sistema.enviarMensaje("Primer mensaje");

        sistema.seleccionarDestinatario(ernesto);
        sistema.crearConversacion();
        assertEquals(2, sistema.obtenerConversaciones().size());

        sistema.seleccionarDestinatario(angela);
        sistema.crearConversacion();
        assertSame(primera, sistema.obtenerConversacionActiva());
        assertEquals(1, sistema.obtenerMensajesConversacionActiva().size());
    }

    @Test
    void validaPrecondicionesDeSesionYDestinatario() {
        assertThrows(IllegalStateException.class, () -> sistema.seleccionarDestinatario(angela));
        assertThrows(IllegalStateException.class, () -> sistema.crearConversacion());

        sistema.iniciarSesion(adriana);
        assertThrows(IllegalArgumentException.class, () -> sistema.seleccionarDestinatario(adriana));
        assertThrows(IllegalArgumentException.class, () -> sistema.seleccionarDestinatario(null));
    }

    @Test
    void eliminaYLimpiaMensajesYCierraSesionCorrectamente() {
        angela.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);
        sistema.iniciarSesion(adriana);
        sistema.seleccionarDestinatario(angela);
        sistema.crearConversacion();

        sistema.enviarMensaje("Uno");
        sistema.enviarMensaje("Dos");
        int primerId = sistema.obtenerMensajesConversacionActiva().get(0).obtenerIdMensaje();

        assertTrue(sistema.eliminarMensajeDeConversacionActiva(primerId));
        assertEquals(1, sistema.obtenerMensajesConversacionActiva().size());
        assertEquals(1, sistema.limpiarMensajesConversacionActiva());
        assertTrue(sistema.obtenerMensajesConversacionActiva().isEmpty());

        sistema.cerrarSesion();
        assertFalse(adriana.estaConectado());
        assertNull(sistema.obtenerUsuarioActual());
        assertNull(sistema.obtenerConversacionActiva());
    }

    @Test
    void reutilizaInstanciaRegistradaComoReferenciaPrincipalEnSesionRegistroYConversacion() {
        sistema.registrarUsuario(adriana);
        sistema.registrarUsuario(angela);
        angela.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);

        Usuario copiaAdriana = new Usuario(1, "Adriana");
        Usuario copiaAngela = new Usuario(2, "Angela");

        sistema.iniciarSesion(copiaAdriana);
        sistema.seleccionarDestinatario(copiaAngela);
        sistema.crearConversacion();

        assertSame(adriana, sistema.buscarUsuarioPorId(1));
        assertSame(adriana, sistema.obtenerUsuarioActual());
        assertSame(angela, sistema.obtenerDestinatarioActual());
        assertSame(adriana, sistema.obtenerConversacionActiva().obtenerParticipanteUno());
        assertSame(angela, sistema.obtenerConversacionActiva().obtenerParticipanteDos());
        assertTrue(adriana.estaConectado());
        assertFalse(copiaAdriana.estaConectado());
        assertTrue(sistema.enviarMensaje("Mensaje usando referencias registradas"));
        assertSame(adriana, sistema.obtenerMensajesConversacionActiva().get(0).obtenerRemitente());
        assertSame(angela, sistema.obtenerMensajesConversacionActiva().get(0).obtenerDestinatario());
    }

    @Test
    void rechazaMismoIdConNombreDistintoAlIniciarSesionOSeleccionarDestinatario() {
        sistema.registrarUsuario(adriana);
        sistema.registrarUsuario(angela);
        sistema.iniciarSesion(adriana);

        assertThrows(IllegalArgumentException.class,
                () -> sistema.iniciarSesion(new Usuario(1, "OtroNombre")));
        assertThrows(IllegalArgumentException.class,
                () -> sistema.seleccionarDestinatario(new Usuario(2, "NombreIncorrecto")));

        assertSame(adriana, sistema.obtenerUsuarioActual());
        assertSame(adriana, sistema.buscarUsuarioPorId(1));
        assertTrue(adriana.estaConectado());
    }

    @Test
    void cicloDeVidaDeSesionesDesconectaAnteriorYAlCerrarNoDejaConectados() {
        sistema.iniciarSesion(adriana);
        sistema.seleccionarDestinatario(angela);
        sistema.crearConversacion();
        assertTrue(adriana.estaConectado());

        sistema.iniciarSesion(angela);

        assertFalse(adriana.estaConectado());
        assertEquals(Usuario.ESTADO_DESCONECTADO, adriana.obtenerEstadoConexion());
        assertTrue(angela.estaConectado());
        assertSame(angela, sistema.obtenerUsuarioActual());
        assertNull(sistema.obtenerDestinatarioActual());
        assertNull(sistema.obtenerConversacionActiva());
        assertEquals(List.of(angela), sistema.obtenerUsuariosConectados());

        sistema.cerrarSesion();

        assertFalse(angela.estaConectado());
        assertEquals(Usuario.ESTADO_DESCONECTADO, angela.obtenerEstadoConexion());
        assertNull(sistema.obtenerUsuarioActual());
        assertTrue(sistema.obtenerUsuariosConectados().isEmpty());
    }

    @Test
    void mantieneSesionActivaSiFallaCambioDeSesionPorUsuarioInvalido() {
        sistema.iniciarSesion(adriana);

        assertThrows(IllegalArgumentException.class,
                () -> sistema.iniciarSesion(new Usuario(99, "Adriana")));

        assertSame(adriana, sistema.obtenerUsuarioActual());
        assertTrue(adriana.estaConectado());
    }
}
