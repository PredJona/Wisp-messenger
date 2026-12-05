package com.wisp.servicio;

import com.wisp.repositorio.DatabaseInitializer;
import com.wisp.repositorio.ConexionBD;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PersistenciaServicioTest {
    @TempDir Path directorio;

    @AfterEach
    void limpiar() {
        System.clearProperty("wisp.db.path");
    }

    @Test
    void sesionesYReintentosSobrevivenReinicioSinDuplicar() throws Exception {
        System.setProperty("wisp.db.path", directorio.resolve("persistencia.db").toString());
        DatabaseInitializer.inicializar();
        var servicio = new SistemaMensajeria();
        var a = servicio.registrar("Persona_A", "Clave segura A 123".toCharArray());
        var b = servicio.registrar("Persona_B", "Clave segura B 123".toCharArray());
        assertThrows(IllegalArgumentException.class,
                () -> servicio.registrar("nombre|invalido", "Clave segura 123".toCharArray()));
        assertThrows(IllegalArgumentException.class,
                () -> servicio.registrar("Corta", "123".toCharArray()));
        assertTrue(servicio.verificarCredenciales(a.idUsuario(), "Clave segura A 123".toCharArray()));
        assertFalse(servicio.verificarCredenciales(a.idUsuario(), "incorrecta".toCharArray()));
        String token = servicio.crearSesion(a.idUsuario());
        var primero = servicio.enviar(a.idUsuario(), b.idUsuario(), "Persistente 🌿", "request-1");
        assertTrue(primero.nuevo());
        DatabaseInitializer.inicializar();
        var reiniciado = new SistemaMensajeria();
        assertEquals(a.idUsuario(), reiniciado.reanudar(token).orElseThrow().idUsuario());
        var repetido = reiniciado.enviar(a.idUsuario(), b.idUsuario(), "Persistente 🌿", "request-1");
        assertFalse(repetido.nuevo());
        assertEquals(primero.mensaje().idMensaje(), repetido.mensaje().idMensaje());
        assertThrows(IllegalArgumentException.class,
                () -> reiniciado.enviar(a.idUsuario(), b.idUsuario(), "cambiado", "request-1"));
        assertThrows(IllegalArgumentException.class,
                () -> reiniciado.confirmarEntrega(a.idUsuario(), primero.mensaje().idMensaje()));
        reiniciado.confirmarEntrega(b.idUsuario(), primero.mensaje().idMensaje());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var uno = pool.submit(() -> reiniciado.enviar(a.idUsuario(), b.idUsuario(), "Concurrente", "request-2"));
            var dos = pool.submit(() -> reiniciado.enviar(a.idUsuario(), b.idUsuario(), "Concurrente", "request-2"));
            assertEquals(uno.get().mensaje().idMensaje(), dos.get().mensaje().idMensaje());
        }
        assertEquals(2, reiniciado.historial(a.idUsuario(), b.idUsuario()).size());
        reiniciado.cerrarSesion(token);
        assertTrue(reiniciado.reanudar(token).isEmpty());
        try (var conexion = ConexionBD.obtenerConexion(); var consulta = conexion.createStatement();
                var filas = consulta.executeQuery("SELECT password_hash FROM usuarios")) {
            while (filas.next()) {
                assertTrue(filas.getString(1).startsWith("pbkdf2_sha256$"));
            }
        }
    }
}
