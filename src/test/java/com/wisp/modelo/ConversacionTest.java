package com.wisp.modelo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConversacionTest {

    private Usuario adriana;
    private Usuario angela;
    private Usuario ernesto;
    private Conversacion conversacion;

    @BeforeEach
    void prepararConversacion() {
        adriana = new Usuario(1, "Adriana");
        angela = new Usuario(2, "Angela");
        ernesto = new Usuario(3, "Ernesto");
        conversacion = new Conversacion(1, adriana, angela);
    }

    @Test
    void rechazaConstruccionInvalidaDeConversacion() {
        assertThrows(IllegalArgumentException.class, () -> new Conversacion(0, adriana, angela));
        assertThrows(IllegalArgumentException.class, () -> new Conversacion(1, null, angela));
        assertThrows(IllegalArgumentException.class, () -> new Conversacion(1, adriana, null));
        assertThrows(IllegalArgumentException.class, () -> new Conversacion(1, adriana, adriana));
    }

    @Test
    void verificaParticipantesSinImportarOrden() {
        assertTrue(conversacion.contieneParticipante(adriana));
        assertTrue(conversacion.contieneParticipante(angela));
        assertFalse(conversacion.contieneParticipante(ernesto));
        assertFalse(conversacion.contieneParticipante(null));

        assertTrue(conversacion.tieneMismosParticipantes(angela, adriana));
        assertFalse(conversacion.tieneMismosParticipantes(adriana, ernesto));
    }

    @Test
    void registraMensajesPolimorficosEnMemoriaYActualizaUltimoMensaje() {
        Mensaje texto = new Mensaje(1, adriana, angela, "Hola!", "2026-12-03 18:00:00");
        ArchivoAdjunto adjunto = new ArchivoAdjunto("notas.txt", "text/plain", 512, angela, adriana);
        MensajeArchivo archivo = new MensajeArchivo(2, angela, adriana, "Aquí van las notas", "2026-12-03 18:01:00", adjunto);
        MensajeSistema aviso = new MensajeSistema(3, angela, "Conversación iniciada", "2026-12-03 18:02:00");

        assertTrue(conversacion.registrarUltimoMensaje(texto));
        assertTrue(conversacion.registrarUltimoMensaje(archivo));
        assertTrue(conversacion.registrarUltimoMensaje(aviso));

        assertEquals(3, conversacion.obtenerCantidadMensajes());
        assertEquals(aviso, conversacion.obtenerUltimoMensaje());
        assertEquals(Mensaje.ESTADO_ENVIADO, texto.obtenerEstadoEnvio());
        assertEquals("TEXTO", conversacion.obtenerMensajes().get(0).obtenerTipo());
        assertEquals("ARCHIVO", conversacion.obtenerMensajes().get(1).obtenerTipo());
        assertEquals("SISTEMA", conversacion.obtenerMensajes().get(2).obtenerTipo());
    }

    @Test
    void rechazaMensajesNulosVaciosODeUsuariosExternos() {
        Mensaje vacio = new Mensaje(1, adriana, angela, "   ", "2026-12-03 18:00:00");
        Mensaje externo = new Mensaje(2, adriana, ernesto, "Hola Ernesto", "2026-12-03 18:00:00");

        assertFalse(conversacion.registrarUltimoMensaje(null));
        assertFalse(conversacion.registrarUltimoMensaje(vacio));
        assertFalse(conversacion.registrarUltimoMensaje(externo));
        assertEquals(0, conversacion.obtenerCantidadMensajes());
        assertNull(conversacion.obtenerUltimoMensaje());
    }

    @Test
    void buscaYEliminaMensajesEnMemoriaManteniendoInmutabilidad() {
        Mensaje m1 = new Mensaje(1, adriana, angela, "Hola equipo", "2026-12-03 18:00:00");
        Mensaje m2 = new Mensaje(2, angela, adriana, "Revisa el reporte", "2026-12-03 18:01:00");
        conversacion.registrarUltimoMensaje(m1);
        conversacion.registrarUltimoMensaje(m2);

        List<Mensaje> vista = conversacion.obtenerMensajes();
        assertThrows(UnsupportedOperationException.class, () -> vista.add(m1));

        assertEquals(1, conversacion.buscarMensajesPorTexto("REPORTE").size());
        assertEquals(1, conversacion.buscarMensajesPorRemitente(adriana).size());

        assertTrue(conversacion.eliminarMensaje(2));
        assertEquals(m1, conversacion.obtenerUltimoMensaje());
        assertEquals(1, conversacion.obtenerCantidadMensajes());

        assertEquals(1, conversacion.limpiarMensajes());
        assertEquals(0, conversacion.obtenerCantidadMensajes());
        assertNull(conversacion.obtenerUltimoMensaje());
    }

    @Test
    void rechazaMensajesConIdDuplicadoYReintentoDelMismoMensaje() {
        Mensaje primero = new Mensaje(10, adriana, angela, "Primer mensaje", "2026-12-03 18:00:00");
        Mensaje duplicado = new Mensaje(10, angela, adriana, "Duplicado con mismo ID", "2026-12-03 18:01:00");
        Mensaje segundo = new Mensaje(11, angela, adriana, "Segundo mensaje", "2026-12-03 18:02:00");

        assertTrue(conversacion.registrarUltimoMensaje(primero));
        assertFalse(conversacion.registrarUltimoMensaje(primero));
        assertFalse(conversacion.registrarUltimoMensaje(duplicado));
        assertTrue(conversacion.registrarUltimoMensaje(segundo));

        assertEquals(2, conversacion.obtenerCantidadMensajes());
        assertEquals("Primer mensaje", conversacion.obtenerMensajes().get(0).obtenerContenido());
        assertEquals(segundo, conversacion.obtenerUltimoMensaje());

        assertTrue(conversacion.eliminarMensaje(10));
        assertFalse(conversacion.eliminarMensaje(10));
        assertEquals(1, conversacion.obtenerCantidadMensajes());
        assertEquals(segundo, conversacion.obtenerUltimoMensaje());
    }
}
