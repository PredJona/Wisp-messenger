# Colaborar en WISP

Parte de `master` actualizado y usa `feature/*`, `fix/*`, `refactor/*`, `chore/*` o `hotfix/*`. El historial independiente de `main` queda fuera del flujo de entregas.

```sh
git switch master
git pull --ff-only
git switch -c fix/estado-del-mensaje
```

Agrupa cambios relacionados. Usa Conventional Commits con un asunto verificable, por ejemplo `fix(messages): conservar el estado tras reconectar` o `test(frontend): cubrir el límite de reintentos`. Ejecuta los comandos del README, revisa `git diff --check` y `git diff`, publica la rama y abre un PR hacia `master`. Describe el caso probado en la plantilla e identifica si cambian permisos, autenticación, infraestructura o dependencias. Si `master` avanzó, intégralo en tu rama y espera la nueva ejecución y revisión.

## WISP Production Protection

La configuración de referencia está en [production.json](../../.github/rulesets/production.json). Para verificar la configuración efectiva en GitHub ejecuta lo siguiente con GitHub CLI autenticado.

```sh
gh api repos/PredJona/Wisp-messenger/rules/branches/master
gh api repos/PredJona/Wisp-messenger --jq .allow_auto_merge
gh api repos/PredJona/Wisp-messenger/collaborators --jq '.[].login'
```

Para instalar o restaurar las reglas, una cuenta administradora debe seguir estos pasos.

1. Abre **Settings → Rules → Rulesets**. Edita **WISP Production Protection** si ya existe. Para instalarlo por primera vez, usa **New ruleset → New branch ruleset**, nombre **WISP Production Protection**, aplicación **Active**, destino `master` y lista de bypass vacía.
2. Activa **Restrict deletions** y **Block force pushes**.
3. Activa **Require a pull request before merging** con una aprobación. Exige revisión de CODEOWNERS, resolución de todas las conversaciones, descarte de aprobaciones obsoletas y aprobación del último envío por una persona distinta de quien lo envió.
4. En **Require status checks to pass**, agrega **WISP Quality Gate** con origen **GitHub Actions** y activa **Require branches to be up to date before merging**. El selector ofrece el check tras una ejecución reciente. Guarda las reglas y verifica el destino con la consulta anterior.
5. En **Settings → General → Pull Requests** activa **Allow auto-merge**. Una persona con escritura puede habilitarlo en un PR concreto cuando espere checks o revisión. Un PR de infraestructura sigue necesitando revisión humana. Los workflows carecen de capacidad para aprobar o fusionar.
6. En el PR revisa la sección de merge. Una validación pendiente, una conversación abierta o la falta de una aprobación tiene que impedir la fusión.

Las rutas sensibles se asignan de forma compartida a las cinco cuentas con escritura verificadas al configurar el repositorio. Una aprobación de otro propietario basta. Revisa la lista cuando cambie el equipo. GitHub lee CODEOWNERS desde la rama de destino. El PR que introduce el archivo necesita su primera revisión humana mediante el ruleset general.

Referencias de GitHub para [rulesets](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-rulesets/available-rules-for-rulesets), [CODEOWNERS](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/about-code-owners) y [auto-merge](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/configuring-pull-request-merges/managing-auto-merge-for-pull-requests-in-your-repository).
