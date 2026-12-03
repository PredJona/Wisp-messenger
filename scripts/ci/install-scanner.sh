#!/usr/bin/env bash
# Instala solo la herramienta solicitada en el directorio efímero del runner.
set -euo pipefail
tool=${1:?herramienta obligatoria}
case "$tool" in
  actionlint)
    repo=rhysd/actionlint
    version=1.7.12
    asset=actionlint_1.7.12_linux_amd64.tar.gz
    sha256=8aca8db96f1b94770f1b0d72b6dddcb1ebb8123cb3712530b08cc387b349a3d8
    ;;
  gitleaks)
    repo=gitleaks/gitleaks
    version=8.30.1
    asset=gitleaks_8.30.1_linux_x64.tar.gz
    sha256=551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb
    ;;
  trivy)
    repo=aquasecurity/trivy
    version=0.77.0
    asset=trivy_0.77.0_Linux-64bit.tar.gz
    sha256=c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6
    ;;
  *) exit 2 ;;
esac

cd "${RUNNER_TEMP:?}"
curl --fail --location --silent --show-error --retry 3 --proto '=https' \
  "https://github.com/$repo/releases/download/v$version/$asset" --output "$asset"
printf '%s  %s\n' "$sha256" "$asset" | sha256sum --check --strict
tar -xzOf "$asset" "$tool" > "$tool"
chmod 0755 "$tool"
