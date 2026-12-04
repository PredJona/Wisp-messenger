package com.wisp.aplicacion;

import com.wisp.modelo.Mensaje;
import com.wisp.modelo.Usuario;
import com.wisp.servicio.SistemaMensajeria;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Punto de entrada para la prueba local en consola de Wisp.
 */
public class Main {

    /**
     * Solicita datos por consola con BufferedReader, valida entradas numéricas
     * y coordina el envío de un mensaje de prueba mediante SistemaMensajeria.
     *
     * @param args argumentos de ejecución
     */
    public static void main(String[] args) {
        try (BufferedReader lector = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            System.out.println("=== Wisp Messenger - Prueba local ===");

            int idRemitente = leerEnteroPositivo(lector, "Ingrese el ID numérico del usuario: ");
            String nombreRemitente = leerTextoNoVacio(lector, "Ingrese el nombre del usuario: ");
            Usuario remitente = new Usuario(idRemitente, nombreRemitente);

            int idDestinatario = leerEnteroPositivo(lector, "Ingrese el ID numérico del destinatario: ");
            String nombreDestinatario = leerTextoNoVacio(lector, "Ingrese el nombre del destinatario: ");
            Usuario destinatario = new Usuario(idDestinatario, nombreDestinatario);
            destinatario.cambiarEstadoConexion(Usuario.ESTADO_CONECTADO);

            SistemaMensajeria sistema = new SistemaMensajeria();
            sistema.iniciarSesion(remitente);
            sistema.seleccionarDestinatario(destinatario);
            sistema.crearConversacion();

            String contenido = leerTextoNoVacio(lector, "Escriba el contenido del mensaje: ");
            boolean enviado = sistema.enviarMensaje(contenido);

            if (enviado) {
                System.out.println("\nMensaje enviado correctamente.");
                sistema.obtenerConversacionActiva().mostrarResumen();
                for (Mensaje mensaje : sistema.obtenerMensajesConversacionActiva()) {
                    mensaje.mostrarMensaje();
                }
            } else {
                System.out.println("\nNo fue posible enviar el mensaje. Verifique contenido y estado de conexión.");
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.out.println("Error de validación: " + e.getMessage());
        } catch (IOException e) {
            System.out.println("Error al leer datos desde la consola: " + e.getMessage());
        }
    }

    private static int leerEnteroPositivo(BufferedReader lector, String etiqueta) throws IOException {
        while (true) {
            System.out.print(etiqueta);
            String linea = lector.readLine();
            if (linea == null) {
                throw new IllegalArgumentException("No se recibió entrada para el identificador.");
            }
            try {
                int valor = Integer.parseInt(linea.trim());
                if (valor > 0) {
                    return valor;
                }
                System.out.println("El identificador debe ser un número entero mayor que cero.");
            } catch (NumberFormatException e) {
                System.out.println("Entrada inválida: debe ingresar un número entero válido.");
            }
        }
    }

    private static String leerTextoNoVacio(BufferedReader lector, String etiqueta) throws IOException {
        while (true) {
            System.out.print(etiqueta);
            String linea = lector.readLine();
            if (linea == null) {
                throw new IllegalArgumentException("No se recibió texto de entrada.");
            }
            if (!linea.isBlank()) {
                return linea.trim();
            }
            System.out.println("El valor no puede quedar vacío. Intente nuevamente.");
        }
    }
}
