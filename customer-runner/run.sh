#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONFIG_FILE="${1:-${ROOT_DIR}/customer-runner/src/main/distribution/signalflow.properties}"

cd "${ROOT_DIR}"
./mvnw -pl customer-runner -am package -DskipTests -Dmaven.javadoc.skip=true

exec java -jar "${ROOT_DIR}/customer-runner/target/customer-runner.jar" "${CONFIG_FILE}"
