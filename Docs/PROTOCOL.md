# Protocolo de Aplicación WISP Messenger (`WISP/1.1`)

WISP Messenger utiliza un protocolo textual sobre **WebSocket** restringido a bucle local (`ws://127.0.0.1:8080` por defecto, anunciado dinámicamente por `GET http://127.0.0.1:8000/api/config`) con registro e inicio de sesión autenticados, confirmación explícita de entrega (`ACK_DELIVERED`), persistencia de sesiones en SQLite (`RESUME`) e idempotencia extremo a extremo (`clientTempId`, persistido en `solicitudes_envio`).

---

## 1. Codificación, Seguridad y Transporte

- **Transporte**: Tramas de texto UTF-8 sobre WebSocket (RFC 6455), máximo `8192` caracteres por trama.
- **Restricción de red y origen**: El servidor solo enlaza en `127.0.0.1` y valida la cabecera `Origin` cuando está presente (`http://127.0.0.1:<puertoHttp>`).
- **Delimitador primario**: Carácter tubería (`|`).
- **Campos de texto libre (nombres, claves, contenido y mensajes de error)**: Codificados en **Base64URL sin relleno (`=`)** (RFC 4648 §5) sobre bytes UTF-8, preservando tildes, CJK, emojis multipunto y delimitadores reservados (`|`, `;`, `,`).
- **Identidad del remitente**: Determinada **exclusivamente** en el servidor a partir de la sesión autenticada del socket (revalidada contra `SesionDAO` en cada operación), nunca aceptada como parámetro del cliente.

---

## 2. Comandos Cliente → Servidor

| Comando | Formato en el cable | Descripción |
|---|---|---|
| `REGISTER` | `REGISTER\|<b64(nombre)>\|<b64(clave)>` | Registra un usuario nuevo (nombre `[A-Za-z][A-Za-z0-9_]{2,49}`, clave de `12..128` caracteres con hash PBKDF2-HMAC-SHA256), crea sesión en SQLite y responde `LOGIN_OK` + `USERS_LIST`. |
| `LOGIN` | `LOGIN\|<b64(identificador)>\|<b64(clave)>` | Autentica un usuario existente por ID o nombre y clave (máx. 5 fallos antes de `RATE_LIMIT`). |
| `RESUME` | `RESUME\|<sessionToken>` | Recupera una sesión activa validando el hash SHA-256 del token en la tabla `sesiones` de SQLite (soportando reinicios del servidor Java). |
| `LOGOUT` | `LOGOUT` | Revoca inmediatamente el token en SQLite (`SesionDAO.eliminar`), desvincula el socket y difunde `USER_STATUS\|...\|Desconectado`. |
| `USERS` | `USERS` | Solicita el catálogo real de usuarios registrados y su estado de presencia actual. |
| `SEND` | `SEND\|<destinatarioId>\|<b64(contenido)>\|<clientTempId>` | Envía un mensaje (`1..1000` chars) con identificador único de solicitud `clientTempId` obligatorio para idempotencia transaccional en SQLite. |
| `HISTORY` | `HISTORY\|<otroUsuarioId>` | Recupera los mensajes persistidos de la conversación entre el usuario autenticado y `<otroUsuarioId>`. |
| `ACK_DELIVERED` | `ACK_DELIVERED\|<idMensaje>` | Emitido únicamente por el destinatario legítimo al recibir `MESSAGE` o `HISTORY_ITEM` pendiente; promueve el estado a `ENTREGADO` en SQLite. |

---

## 3. Eventos Servidor → Cliente

| Evento | Formato en el cable | Significado |
|---|---|---|
| `CONNECTED` | `CONNECTED\|<AUTH_REQUIRED\|LOCAL_DEV>` | Saludo inicial al completar el handshake WebSocket. |
| `LOGIN_OK` | `LOGIN_OK\|<id>\|<b64(nombre)>\|<sessionToken>` | Confirma registro, login o `RESUME` exitoso. |
| `LOGOUT_OK` | `LOGOUT_OK` | Confirma el cierre de sesión. |
| `USERS_LIST` | `USERS_LIST\|<id>,<b64(nombre)>,<Conectado\|Desconectado>;...` | Catálogo real de cuentas registradas en SQLite. |
| `USER_STATUS` | `USER_STATUS\|<id>\|<b64(nombre)>\|<Conectado\|Desconectado>` | Cambio de presencia en tiempo real. |
| `SENT` | `SENT\|<idMensaje>\|<estado>\|<fechaHora>\|<clientTempId>` | Confirma persistencia en SQLite; el cliente exige `clientTempId` válido para correlacionar el mensaje pendiente. |
| `MESSAGE` | `MESSAGE\|<idMensaje>\|<remId>\|<b64(nombreRem)>\|<b64(contenido)>\|<fechaHora>\|<estado>` | Entrega en tiempo real al destinatario conectado. |
| `MESSAGE_STATUS` | `MESSAGE_STATUS\|<idMensaje>\|ENTREGADO` | Notifica que el destinatario confirmó recepción mediante `ACK_DELIVERED`. |
| `HISTORY_START` | `HISTORY_START\|<idConv>\|<otroUsuarioId>` | Inicio de transmisión del historial de conversación. |
| `HISTORY_ITEM` | `HISTORY_ITEM\|<idMensaje>\|<remId>\|<destId>\|<b64(contenido)>\|<fechaHora>\|<estado>` | Mensaje histórico individual ordenado por `(fecha_hora, id_mensaje)`. |
| `HISTORY_END` | `HISTORY_END\|<idConv>\|<otroUsuarioId>` | Cierre de transmisión del historial. |
| `HISTORY_EMPTY` | `HISTORY_EMPTY\|<otroUsuarioId>` | Indica que aún no existen mensajes entre ambos participantes. |
| `ERROR` | `ERROR\|<codigo>\|<b64(detalle)>` | Error controlado (`AUTH_REQUIRED`, `AUTH_INVALID`, `SESSION_EXPIRED`, `USERNAME_TAKEN`, `INVALID_REGISTRATION`, `USER_NOT_FOUND`, `SELF_MESSAGE`, `INVALID_MESSAGE`, `FORBIDDEN`, `RATE_LIMIT`, `BAD_REQUEST`, `INTERNAL_ERROR`). |

---

## 4. Reconexión Progresiva, Idempotencia y Timeout de Confirmación

1. **Timeout de confirmación (`15 s`)**: todo `SEND` inicia un temporizador local de 15 segundos; si no llega `SENT` con el mismo `clientTempId`, el mensaje pasa a `Error` permitiendo reintento seguro sin duplicar filas en SQLite (`PRIMARY KEY(remitente_id, solicitud_id)` en `solicitudes_envio`).
2. **Espera progresiva de reconexión**: ante cortes involuntarios, `reconnection.js` / `connection.js` aplican backoff exponencial acotado (`3 s`, `6 s`, `12 s`, `24 s`, tope `30 s`, hasta 5 intentos automáticos + reconexión manual ilimitada) e ignoran eventos tardíos de sockets reemplazados.
3. **Recuperación tras corte o reinicio del servidor**: al reabrir el socket, el cliente espera `LOGIN_OK` de `RESUME|<sessionToken>` antes de reenviar pendientes de la misma cuenta y sincronizar `HISTORY|<destinatarioId>`, fusionando `SENT` tardíos con `HISTORY_ITEM` sin degradar `Entregado`.
4. **Reemplazo por otra ventana:** solo hay un socket activo por cuenta. El servidor cierra el anterior con código `4001`; ese cliente elimina su token local y vuelve al formulario sin reconectar automáticamente. El nuevo login en el mismo socket revoca el token previamente asociado.
5. **Revocación:** además de validar los comandos entrantes, el servidor verifica la sesión del destinatario antes de enviar `MESSAGE`. Una sesión revocada recibe `SESSION_EXPIRED` y el mensaje permanece persistido para una futura sesión válida.
