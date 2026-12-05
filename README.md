# WISP Messenger

Aplicación de mensajería instantánea en tiempo real de **ejecución exclusivamente local**, construida con **Java 21**, **WebSocket (`Java-WebSocket`)**, **SQLite (`sqlite-jdbc`)** y **JavaScript ES Modules** nativos sin frameworks externos ni servicios en la nube.

El servidor autentica cuentas con **PBKDF2-HMAC-SHA256** (`600 000` iteraciones + `salt` aleatorio de 16 bytes), mantiene sesiones independientes respaldadas en SQLite, garantiza idempotencia ante reintentos de red mediante `clientTempId` y la tabla `solicitudes_envio` y solo marca un mensaje como **`Entregado`** cuando el navegador destinatario emite confirmación explícita (`ACK_DELIVERED`).

---

## Arquitectura

```mermaid
flowchart LR
    B1["Navegador A (Contexto 1)"] <-->|HTTP 127.0.0.1:8000| H["ServidorHttpEstatico"]
    B2["Navegador B (Contexto 2)"] <-->|HTTP 127.0.0.1:8000| H
    B1 <-->|WS 127.0.0.1:8080| WS["ServidorMensajeria (Transporte WS)"]
    B2 <-->|WS 127.0.0.1:8080| WS
    WS --> S["SistemaMensajeria (Servicio de negocio)"]
    S --> M["Modelos POO (Usuario, Conversacion, Mensaje...)"]
    S --> D["DAOs + DTOs (UsuarioDAO, SesionDAO, ConversacionDAO, MensajeDAO)"]
    D --> DB[("SQLite WAL (data/wisp.db)")]
```

- **Transporte (`com.wisp.red`)**: `ServidorHttpEstatico` sirve la aplicación web (`/`, `/api/config`, `/api/health`) y `ServidorMensajeria` gestiona conexiones WebSocket simultáneas aisladas, validando `Origin` y sesiones activas por trama.
- **Servicio de negocio (`com.wisp.servicio.SistemaMensajeria`)**: coordina registro, credenciales, sesiones independientes, autorización de entrega (`ACK_DELIVERED`) e historial persistente; mantiene compatibilidad con el coordinador académico en memoria (`com.wisp.demo.SistemaMensajeriaEnMemoria`).
- **Dominio POO (`com.wisp.modelo`)**: `Usuario`, `Conversacion`, `Mensaje`, `MensajeArchivo`, `MensajeSistema` y `ArchivoAdjunto`.
- **Persistencia (`com.wisp.repositorio`)**: `ConexionBD`, `DatabaseInitializer`, `SeguridadCredenciales`, `UsuarioDAO`, `SesionDAO`, `ConversacionDAO`, `MensajeDAO` y DTOs inmutables (`record`).
- **Cliente web (`src/main/resources/static`)**: `protocol.js`, `connection.js`, `reconnection.js`, `users.js`, `messages.js`, `notifications.js`, `app.js`, `main.js` y `ui/{dom.js, view.js}` con renderizado seguro del DOM (cero `innerHTML` dinámico).

---

## Tecnologías

- **Backend**: Java 21 LTS (`jdk.httpserver`, `javax.crypto`, `java.sql`), Maven 3.9+, `org.xerial:sqlite-jdbc:3.50.3.0`, `org.java-websocket:Java-WebSocket:1.6.0`, `org.slf4j:slf4j-simple:2.0.20`.
- **Frontend**: HTML5 semántico, CSS3 con tokens del sistema de diseño WISP (verde bosque `#164B38`, crema `#F5F3EB`, menta `#E4EFDF`), JavaScript ES2022 Modules.
- **Calidad, pruebas y seguridad**: JUnit 5 (`5.13.4`), JaCoCo (`0.8.16`), Checkstyle (`3.6.0`), SpotBugs (`4.10.5.0`), ESLint (`10.16.0`), Vitest (`5.1.2`), Playwright (`1.61.1`), CodeQL, Gitleaks y Trivy.

---

## Requisitos de instalación

1. **JDK 21 LTS** configurado en `JAVA_HOME` y `java` disponible en `PATH`.
2. **Apache Maven 3.9+** (`mvn`) disponible en `PATH`.
3. **Node.js 24 LTS** (también compatible con `26.x`) con `npm` (requerido para las suites de pruebas JavaScript/Playwright y el lanzador auxiliar `npm start`).

---

## Comando de inicio

Para compilar e iniciar toda la aplicación local (SQLite + Servidor WebSocket + Servidor HTTP + Frontend web) con **un solo comando**:

```sh
mvn compile exec:java
```

Direcciones predeterminadas en bucle local:
- **Interfaz Web (HTTP)**: `http://127.0.0.1:8000`
- **Servidor WebSocket**: `ws://127.0.0.1:8080`
- **Base de datos SQLite**: `data/wisp.db` (creada automáticamente al primer arranque)

Detén ordenadamente los servicios con **`Ctrl+C`**.

*(Alternativa con Node.js que autodetecta JDK/Maven locales en entornos con IntelliJ IDEA)*:
```sh
npm start
# o bien: .\start-wisp.bat (Windows) / ./start-wisp.sh (Linux)
```

---

## Instrucciones para Windows y Linux

### Windows (PowerShell)
```powershell
# Si JDK 21 y Maven ya están en PATH:
mvn compile exec:java

# Si usas el JDK descargado en ~/.jdks y Maven integrado de IntelliJ IDEA:
$env:JAVA_HOME = "$HOME\.jdks\ms-21.0.12.1"
& "C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.3\plugins\maven-plugin\lib\maven3\bin\mvn.cmd" compile exec:java
```

### Linux (Bash)
```bash
export JAVA_HOME=/usr/lib/jvm/temurin-21-jdk-amd64 # ajusta según tu distribución
mvn compile exec:java
```

---

## Registro e inicio de sesión

- Al abrir `http://127.0.0.1:8000`, introduce un **nombre de usuario** (`3..50` caracteres ASCII: letra inicial y después letras, números o `_`, único sin distinguir mayúsculas/minúsculas) y una **clave de acceso** (entre `12` y `128` caracteres).
- Pulsa **Crear cuenta** para registrar un usuario nuevo, o **Conectar** si la cuenta ya fue registrada previamente.
- Las contraseñas nunca se almacenan en texto plano: se derivan con **PBKDF2-HMAC-SHA256** (`600 000` iteraciones y `salt` criptográfico aleatorio de 16 bytes) y se verifican en tiempo constante.
- El servidor emite un token de sesión aleatorio de 256 bits (almacenado hasheado con SHA-256 en la tabla `sesiones` de SQLite) que permite recuperar la sesión automáticamente tras recargas o reinicios del servidor.
- Cada cuenta mantiene un socket activo. Abrirla en otra ventana devuelve la ventana anterior al formulario; utiliza dos cuentas distintas para la prueba simultánea.
- Las bases antiguas se migran sin borrar usuarios ni mensajes. Una cuenta heredada sin contraseña no puede iniciar sesión; crea una cuenta nueva, ya que el MVP no incluye recuperación de claves.

---

## Prueba manual con dos usuarios

1. Ejecuta `mvn compile exec:java` y espera la línea `WISP_READY http://127.0.0.1:8000 ws://127.0.0.1:8080`.
2. Abre `http://127.0.0.1:8000` en una **ventana normal** del navegador → registra la cuenta **`Adriana`** con una clave de entre 12 y 128 caracteres.
3. Abre `http://127.0.0.1:8000` en una **ventana privada/incógnito** (o en un segundo navegador independiente) → registra la cuenta **`Angela`** con su propia clave.
4. En la ventana de **Adriana**, pulsa **Nueva conversación**, selecciona a **Angela** y envía un mensaje (incluyendo tildes o emojis).
5. Observa cómo **Angela** recibe el mensaje instantáneamente sin recargar la página y cómo el estado en **Adriana** cambia de `Pendiente` → `Enviado` → **`Entregado`** tras el `ACK_DELIVERED` real.
6. Recarga ambas páginas (`F5`) o reinicia `mvn compile exec:java`: ambas sesiones recuperan la conversación e historial desde `data/wisp.db` sin duplicados.

---

## Configuración SQLite y puertos

Puedes personalizar puertos y almacenamiento mediante variables de entorno o propiedades JVM sin tocar el código fuente:

| Variable / Propiedad | Predeterminado | Descripción |
|---|---|---|
| `WISP_HOST` | `127.0.0.1` | Restringido estrictamente a `127.0.0.1` por seguridad local |
| `WISP_HTTP_PORT` / `-Dwisp.http.port` | `8000` | Puerto HTTP del frontend y `/api/config` |
| `WISP_WS_PORT` / `-Dwisp.ws.port` | `8080` | Puerto del servidor WebSocket (`WISP_PORT` aceptado como alias) |
| `WISP_DB_PATH` / `-Dwisp.db.path` | `data/wisp.db` | Ruta del archivo SQLite (`temp` usa archivo temporal aislado) |
| `WISP_DB_TEMP` | `false` | `true` fuerza base de datos temporal eliminada al salir |

Ejemplo cambiando puertos y ruta de base de datos:
```sh
mvn compile exec:java -Dwisp.http.port=8090 -Dwisp.ws.port=8091 -Dwisp.db.path=data/otra-prueba.db
```

Los archivos `data/`, `*.db`, `*.db-wal` y `*.db-shm` están protegidos en `.gitignore`. SQLite opera con `PRAGMA foreign_keys = ON`, `PRAGMA journal_mode = WAL` y `PRAGMA busy_timeout = 5000`.

---

## Ejecución de pruebas

```sh
# 1. Compilación limpia, 55 pruebas JUnit 5, cobertura JaCoCo, Checkstyle y SpotBugs
mvn clean verify

# 2. Instalación reproducible de dependencias frontend/E2E
npm ci

# 3. Validación de sintaxis ES Modules, ESLint (0 warnings) y 64 pruebas Vitest con cobertura V8
npm run check:syntax
npm run lint
npm test

# 4. Suite E2E real en Playwright (dos navegadores + Java real + SQLite temporal + capturas)
npx playwright install chromium
npm run test:e2e

# 5. Diagnóstico SARIF y arranque de Maven/npm/wrapper de este sistema
python -m unittest discover -s tests/ci -v
python scripts/ci/check-startup.py
```

Las capturas reales del intercambio entre ambos clientes se guardan en `reports/e2e/usuario-a.png` y `reports/e2e/usuario-b.png`.

---

## Solución de problemas frecuentes

- **`Address already in use: bind` al iniciar**: otro proceso ocupa `8000` o `8080`. Cierra la instancia previa o inicia con `-Dwisp.http.port=8001 -Dwisp.ws.port=8082`.
- **`mvn` o `java` no se reconoce en terminal**: verifica `java -version` (debe ser `21.x`) y `mvn -v`, o usa `npm start` que detecta instalaciones locales en `~/.jdks` e IntelliJ IDEA.
- **Pantalla muestra `Sin conexión` o `Reconectando`**: verifica que el proceso Java sigue activo; el cliente reintenta con espera progresiva (`3 s` → `30 s` máx.) y ofrece botón **Reintentar** manual.
- **Error `Credenciales inválidas` al conectar**: si la base `data/wisp.db` es nueva, usa primero **Crear cuenta**; si ya existe, asegúrate de introducir la clave con la que registraste ese usuario.

---

## Limitaciones reales y documentación adicional

- **Alcance estrictamente local**: HTTP y WebSocket escuchan únicamente en `127.0.0.1` sin TLS (`https`/`wss`) ni servicios cloud externos.
- **Funcionalidades fuera de alcance del MVP**: envío binario real de archivos adjuntos (oculto en la interfaz para no simularlo), confirmación de lectura (`Leído`), grupos, llamadas de voz/video y recuperación de contraseña.
- Documentación complementaria:
  - [Auditoría y estabilización final](Docs/AUDITORIA_FINAL.md)
  - [Especificación del protocolo WebSocket](Docs/PROTOCOL.md)
  - [Pipeline CI y calidad](Docs/devops/PIPELINE.md) · [Política de seguridad](Docs/devops/SECURITY.md) · [Alcance local y operación](Docs/devops/DEPLOYMENT.md)
