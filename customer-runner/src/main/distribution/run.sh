#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CONFIG_FILE="${1:-${SCRIPT_DIR}/signalflow.properties}"
JAR_FILE="${SCRIPT_DIR}/customer-runner.jar"

if [[ ! -f "${JAR_FILE}" ]]; then
  echo "Missing application jar: ${JAR_FILE}" >&2
  exit 1
fi

if [[ ! -f "${CONFIG_FILE}" ]]; then
  echo "Missing configuration file: ${CONFIG_FILE}" >&2
  exit 1
fi

exec java -jar "${JAR_FILE}" "${CONFIG_FILE}"
