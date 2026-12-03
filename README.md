# WISP Messenger

Proyecto académico de mensajería en Java 21 y JavaScript ES Modules. El cliente permite simular una sesión, elegir contactos y mantener mensajes y notificaciones en memoria. El módulo WebSocket puede intentar conectarse a una dirección configurada. El backend contiene modelos y esqueletos de servicio y red. Todavía falta implementar el servidor que atenderá esas conexiones.

## Ejecutar las comprobaciones

Instala un JDK 21, Maven 3.9.x y Node.js 24 LTS con npm. Desde la raíz del clon ejecuta los mismos controles de aplicación que en CI.

```sh
mvn -B -ntp compile
mvn -B -ntp verify
npm ci
npm run check:syntax
npm run lint
npm test
```

Abre `target/site/jacoco/index.html` y `coverage/index.html` para explorar la cobertura. Surefire escribe los resultados JUnit en `target/surefire-reports/` y Vitest en `reports/vitest-junit.xml`.

Para las demostraciones originales, sirve los recursos por HTTP, por ejemplo con `python -m http.server 8000 --bind 127.0.0.1 --directory src/main/resources/static`. Abre `http://127.0.0.1:8000/prueba.html` o `http://127.0.0.1:8000/prueba-app.html`. Los resultados corresponden a operaciones del cliente.

## Guía del equipo

| Documento | Contenido |
|---|---|
| [Arquitectura](Docs/devops/ARCHITECTURE.md) | Auditoría inicial, decisiones e interfaces |
| [Pipeline](Docs/devops/PIPELINE.md) | Comprobaciones, informes y diagnóstico |
| [Seguridad](Docs/devops/SECURITY.md) | Políticas y manejo de hallazgos |
| [Colaboración](Docs/devops/CONTRIBUTING.md) | Ramas, PR, revisión y configuración de GitHub |
| [Entrega y despliegue](Docs/devops/DEPLOYMENT.md) | Requisitos de activación, promoción, observabilidad y rollback |

Los PDF académicos originales se conservan en [Docs](Docs/).
