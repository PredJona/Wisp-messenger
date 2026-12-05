package com.wisp.repositorio;

import com.wisp.repositorio.dto.ConversacionDTO;
import com.wisp.repositorio.dto.MensajeDTO;
import com.wisp.repositorio.dto.UsuarioDTO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepositorioIntegracionTest {

    @TempDir
    private Path directorioTemporal;

    private UsuarioDAO usuarioDAO;
    private ConversacionDAO conversacionDAO;
    private MensajeDAO mensajeDAO;

    private static char[] generarSecretoDinamico() {
        return ("din-" + UUID.randomUUID() + "-" + System.nanoTime()).toCharArray();
    }

    @BeforeEach
    void prepararBaseDatos() throws SQLException {
        Path archivoBd = directorioTemporal.resolve("wisp-test.db");
        System.setProperty("wisp.db.path", archivoBd.toString());
        DatabaseInitializer.inicializar();
        usuarioDAO = new UsuarioDAO();
        conversacionDAO = new ConversacionDAO();
        mensajeDAO = new MensajeDAO();
    }

    @AfterEach
    void limpiarPropiedades() {
        System.clearProperty("wisp.db.path");
        ConexionBD.limpiarCacheTemporal();
    }

    @Test
    void conexionBdSoportaModoTempYActivaForeignKeys() throws SQLException {
        System.setProperty("wisp.db.path", "temp");
        ConexionBD.limpiarCacheTemporal();
        Path rutaUno = ConexionBD.resolverRuta();
        assertTrue(Files.exists(rutaUno));

        DatabaseInitializer.inicializar();
        try (Connection conexion = ConexionBD.obtenerConexion();
             Statement sentencia = conexion.createStatement();
             ResultSet rs = sentencia.executeQuery("PRAGMA foreign_keys")) {
            assertTrue(rs.next());
            assertEquals(1, rs.getInt(1));
        }

        ConexionBD.limpiarCacheTemporal();
        Path rutaDos = ConexionBD.resolverRuta();
        assertNotEquals(rutaUno, rutaDos);
    }

    @Test
    void seguridadCredencialesGeneraYVerificaHashPbkdf2YTokens() {
        char[] secreto = generarSecretoDinamico();
        char[] otroSecreto = generarSecretoDinamico();

        String hash = SeguridadCredenciales.generarHash(secreto);
        assertTrue(hash.startsWith("pbkdf2_sha256$600000$"));
        assertEquals(4, hash.split("\\$", -1).length);
        assertTrue(SeguridadCredenciales.tieneHashConfigurado(hash));
        assertTrue(SeguridadCredenciales.verificar(secreto, hash));
        assertFalse(SeguridadCredenciales.verificar(otroSecreto, hash));
        assertFalse(SeguridadCredenciales.verificar(secreto, ""));
        assertFalse(SeguridadCredenciales.verificar(secreto, "pbkdf2_sha256$invalido$abc$def"));
        assertFalse(SeguridadCredenciales.verificar(secreto, "pbkdf2_sha256$100$abc$def"));
        assertFalse(SeguridadCredenciales.verificar(new char[0], hash));
        assertThrows(IllegalArgumentException.class, () -> SeguridadCredenciales.generarHash(null));
        assertThrows(IllegalArgumentException.class, () -> SeguridadCredenciales.generarHash(new char[0]));

        String token1 = SeguridadCredenciales.generarTokenSesion();
        String token2 = SeguridadCredenciales.generarTokenSesion();
        assertNotNull(token1);
        assertFalse(token1.contains("="));
        assertTrue(token1.length() >= 43);
        assertNotEquals(token1, token2);
    }

    @Test
    void databaseInitializerSiembraUsuariosDeFormaIdempotenteConYSinClave() throws SQLException {
        DatabaseInitializer.asegurarUsuariosPrueba(false, null);
        assertTrue(usuarioDAO.listarTodos().isEmpty());

        char[] secretoSemilla = generarSecretoDinamico();
        DatabaseInitializer.asegurarUsuariosPrueba(true, secretoSemilla);
        DatabaseInitializer.asegurarUsuariosPrueba(true, secretoSemilla);

        List<UsuarioDTO> sembrados = usuarioDAO.listarTodos();
        assertEquals(2, sembrados.size());
        UsuarioDTO adriana = usuarioDAO.buscarPorNombre("adriana").orElseThrow();
        assertEquals("Adriana", adriana.nombreUsuario());
        assertTrue(usuarioDAO.tieneClaveConfigurada(adriana.idUsuario()));
        assertTrue(usuarioDAO.verificarCredenciales(adriana.idUsuario(), secretoSemilla));
    }

    @Test
    void usuarioDaoGestionaCicloCompletoYValidaciones() throws SQLException {
        UsuarioDTO ana = usuarioDAO.crear("  Ana  ");
        assertEquals("Ana", ana.nombreUsuario());
        assertNull(ana.ultimoAcceso());
        assertFalse(usuarioDAO.tieneClaveConfigurada(ana.idUsuario()));
        assertFalse(usuarioDAO.verificarCredenciales(ana.idUsuario(), generarSecretoDinamico()));

        char[] secretoBeto = generarSecretoDinamico();
        UsuarioDTO beto = usuarioDAO.crearConClave("Beto", secretoBeto);
        assertTrue(usuarioDAO.tieneClaveConfigurada(beto.idUsuario()));
        assertTrue(usuarioDAO.verificarCredenciales(beto.idUsuario(), secretoBeto));
        assertFalse(usuarioDAO.verificarCredenciales(beto.idUsuario(), generarSecretoDinamico()));

        assertTrue(usuarioDAO.actualizarUltimoAcceso(ana.idUsuario()));
        assertFalse(usuarioDAO.actualizarUltimoAcceso(9999));
        UsuarioDTO anaActualizada = usuarioDAO.buscarPorId(ana.idUsuario()).orElseThrow();
        assertNotNull(anaActualizada.ultimoAcceso());

        assertTrue(usuarioDAO.buscarPorId(0).isEmpty());
        assertTrue(usuarioDAO.buscarPorNombre("   ").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> usuarioDAO.crear(" "));
        assertThrows(IllegalArgumentException.class, () -> usuarioDAO.crear("x".repeat(51)));
    }

    @Test
    void conversacionYMnesajeDaoPersistenOrdenanYActualizanEstados() throws SQLException {
        UsuarioDTO u1 = usuarioDAO.crear("Adriana");
        UsuarioDTO u2 = usuarioDAO.crear("Angela");
        UsuarioDTO u3 = usuarioDAO.crear("Carlos");

        ConversacionDTO convA = conversacionDAO.obtenerOCrear(u2.idUsuario(), u1.idUsuario());
        ConversacionDTO convB = conversacionDAO.obtenerOCrear(u1.idUsuario(), u2.idUsuario());
        assertEquals(convA.idConversacion(), convB.idConversacion());
        assertTrue(conversacionDAO.buscarPorId(convA.idConversacion()).isPresent());
        assertEquals(1, conversacionDAO.listarDeUsuario(u1.idUsuario()).size());

        assertThrows(IllegalArgumentException.class,
                () -> conversacionDAO.obtenerOCrear(u1.idUsuario(), u1.idUsuario()));

        MensajeDTO m1 = mensajeDAO.guardar(
                convA.idConversacion(), u1.idUsuario(), u2.idUsuario(), " Hola Angela ", "ENVIADO");
        MensajeDTO m2 = mensajeDAO.guardar(
                convA.idConversacion(), u2.idUsuario(), u1.idUsuario(), "Hola Adriana!", "ENVIADO");

        assertEquals("Hola Angela", m1.contenido());
        assertEquals("ENVIADO", m1.estadoEnvio());
        assertTrue(mensajeDAO.buscarPorId(m1.idMensaje()).isPresent());

        assertTrue(mensajeDAO.actualizarEstado(m1.idMensaje(), "ENTREGADO"));
        assertEquals("ENTREGADO", mensajeDAO.buscarPorId(m1.idMensaje()).orElseThrow().estadoEnvio());

        List<MensajeDTO> historial = mensajeDAO.listarPorConversacion(convA.idConversacion());
        assertEquals(2, historial.size());
        assertEquals(m1.idMensaje(), historial.get(0).idMensaje());
        assertEquals(m2.idMensaje(), historial.get(1).idMensaje());

        assertThrows(IllegalArgumentException.class,
                () -> mensajeDAO.guardar(
                        convA.idConversacion(), u1.idUsuario(), u3.idUsuario(), "Intruso", "ENVIADO"));
        assertThrows(IllegalArgumentException.class,
                () -> mensajeDAO.guardar(
                        convA.idConversacion(), u1.idUsuario(), u2.idUsuario(), "   ", "ENVIADO"));
        assertThrows(IllegalArgumentException.class,
                () -> mensajeDAO.guardar(
                        convA.idConversacion(),
                        u1.idUsuario(),
                        u2.idUsuario(),
                        "a".repeat(1001),
                        "ENVIADO"));
        assertThrows(IllegalArgumentException.class,
                () -> mensajeDAO.actualizarEstado(m1.idMensaje(), "DESCONOCIDO"));
    }

    @Test
    void databaseInitializerMigraEsquemaAnteriorSinPerderDatos() throws SQLException {
        Path bdLegada = directorioTemporal.resolve("wisp-legacy.db");
        System.setProperty("wisp.db.path", bdLegada.toString());
        try (Connection conexion = ConexionBD.obtenerConexion();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("CREATE TABLE usuarios ("
                    + "id_usuario INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "nombre_usuario TEXT NOT NULL COLLATE NOCASE UNIQUE, "
                    + "fecha_registro TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')), "
                    + "ultimo_acceso TEXT)");
            sentencia.execute("INSERT INTO usuarios(nombre_usuario) VALUES ('Legado')");
        }

        DatabaseInitializer.inicializar();

        UsuarioDTO legado = usuarioDAO.buscarPorNombre("legado").orElseThrow();
        assertEquals("Legado", legado.nombreUsuario());
        assertFalse(usuarioDAO.tieneClaveConfigurada(legado.idUsuario()));

        char[] secretoNuevo = generarSecretoDinamico();
        UsuarioDTO nuevo = usuarioDAO.crearConClave("Actualizado", secretoNuevo);
        assertTrue(usuarioDAO.tieneClaveConfigurada(nuevo.idUsuario()));
        assertTrue(usuarioDAO.verificarCredenciales(nuevo.idUsuario(), secretoNuevo));
    }
}
