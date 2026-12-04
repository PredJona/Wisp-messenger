# Política de seguridad

Comunica vulnerabilidades y exposiciones al administrador del repositorio por un canal privado. Identifica el archivo o la ejecución y el efecto observado. Evita incluir el valor de una credencial, datos de usuarios o contenidos de conversaciones en issues, capturas, PR y reportes.

## Riesgos observados al introducir CI

El POM puede ejecutar plugins y el frontend instala dependencias de desarrollo. Cualquier contribución que cambie estos archivos, un script de pruebas o una acción puede ejecutar código en el runner. Por ello los jobs usan máquinas efímeras de GitHub, permisos explícitos, checkout sin credenciales persistentes y cero secretos de ambientes. El job final solo consume resultados. Los PR se ejecutan con `pull_request`. Revisar cualquier nuevo origen de datos usado en comandos y mantener los valores de eventos fuera del código shell.

Las cachés de Maven y npm aceleran la resolución de dependencias. El hash del manifiesto o lock participa en la clave, el acceso sigue el ámbito de referencia de GitHub y los runners de entrega deberán reconstruir desde un SHA confiable. Excluir credenciales, archivos de configuración personal, ejecutables de la aplicación y salidas de tests de las cachés compartidas. Los artefactos de CI tienen nombres fijos, retención corta y se usan solo para diagnóstico.

Un PR puede modificar los propios checks. El ruleset vincula el check a la aplicación GitHub Actions, exige revisión del último envío y protege los workflows y automatizaciones con CODEOWNERS. El revisor debe inspeccionar cambios a disparadores, permisos, filtros, comandos, umbrales y pasos condicionales. El token del repositorio se verificó con permisos de lectura por defecto y la opción de aprobar PR desde Actions desactivada.

## Dependencias y actualizaciones

| Control obligatorio | Alcance y política de bloqueo |
|---|---|
| CodeQL | Dos análisis con `security-extended`, uno para Java y otro para JavaScript. Se usa `build-mode: none` para extraer el código fuente. Maven verifica por separado la compilación en Java 21. El control local al runner exige SARIF válido y bloquea hallazgos con `security-severity` de 7,0 o superior. Procesar SARIF en el runner evita solicitar escritura sobre los eventos de seguridad del repositorio. |
| Gitleaks | Reglas predeterminadas sobre el historial disponible y el commit de fusión de prueba. Cualquier detección o error del escaneo bloquea el job. El valor completo se redacta y la salida privada del escáner permanece en el runner. |
| Trivy | SBOM CycloneDX resuelto por Maven con dependencias de prueba, más el lockfile de npm con dependencias de desarrollo. Bloquea cualquier vulnerabilidad HIGH o CRITICAL, incluso si aún carece de parche. Un inventario vacío también bloquea. |

GitHub ofrece CodeQL y Dependency Review para repositorios públicos. Se verificaron el grafo de dependencias (SBOM SPDX), las alertas y las actualizaciones de seguridad de Dependabot para WISP. El grafo representa el contenido disponible en la rama predeterminada. Dependabot propone actualizaciones de Maven, npm y acciones de GitHub. Cada PR de actualización pasa por los mismos controles y revisión.

Las referencias `uses:` externas se fijan a commits completos del repositorio oficial. El comentario de cada referencia identifica su versión. Antes de actualizar: resuelve la etiqueta oficial, comprueba el commit resultante y revisa el diff y los permisos. La acción de checkout, las configuraciones de Java/Node y la subida de informes también siguen este criterio.

## Responder a un hallazgo

- **Credencial**. Revoca o rota de inmediato, retira la credencial del cambio y revisa los accesos durante el periodo de exposición. Trata el material como comprometido aunque desaparezca en un commit posterior. Si afecta al historial compartido, coordina su saneamiento con el administrador antes de modificarlo.
- **Código**. Revisa el flujo de datos y el punto que informa CodeQL. Corrige la causa y prueba el comportamiento esperado. Un falso positivo requiere evidencia técnica, alcance mínimo y revisión independiente.
- **Dependencia vulnerable**. Identifica el ecosistema y la cadena transitiva, actualiza la versión que la introduce y repite pruebas y escaneos. Si se evalúa una excepción, debe tener responsable, justificación, alcance y vencimiento acordados en revisión.
- **Escáner indisponible**. Diagnostica conectividad, descarga de la base, permisos y formato de salida. Repite la validación tras corregir la causa. El gate necesita un resultado de seguridad completo.

Consulta las referencias de [seguridad de Actions](https://docs.github.com/en/actions/reference/security/secure-use), [modos de compilación de CodeQL](https://docs.github.com/en/code-security/how-tos/find-and-fix-code-vulnerabilities/manage-your-configuration/codeql-for-compiled-languages) y [Dependency Review](https://docs.github.com/en/code-security/concepts/supply-chain-security/dependency-review).
