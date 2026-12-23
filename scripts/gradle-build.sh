#!/usr/bin/env bash
set -euo pipefail

TOOLS_DIR="/home/thuythao/.gemini/antigravity/scratch/tools"
PROJECT_DIR="/home/thuythao/.gemini/antigravity/scratch/frostify"

EXTRA_JVM_OPTS=""
if [[ "$(hostname 2>/dev/null || true)" == "sandbox" ]]; then
  printf "127.0.0.1 localhost penguin sandbox\n::1 localhost\n" > /tmp/frostify_hosts
  EXTRA_JVM_OPTS="-Djdk.net.hosts.file=/tmp/frostify_hosts"
fi

mkdir -p "${TOOLS_DIR}/.android"

export JAVA_HOME="${TOOLS_DIR}/jdk-17"
export ANDROID_HOME="${TOOLS_DIR}/android-sdk"
export ANDROID_SDK_ROOT="${TOOLS_DIR}/android-sdk"
export ANDROID_USER_HOME="${TOOLS_DIR}/.android"
export GRADLE_USER_HOME="${TOOLS_DIR}/.gradle"
export GRADLE_OPTS="-Xmx540m -XX:MaxMetaspaceSize=210m -XX:+UseSerialGC -Xss512k -Dfile.encoding=UTF-8 ${EXTRA_JVM_OPTS}"
export PATH="${JAVA_HOME}/bin:${TOOLS_DIR}/gradle-8.10.2/bin:${TOOLS_DIR}/bin:${PATH}"

cd "${PROJECT_DIR}"
exec "${TOOLS_DIR}/gradle-8.10.2/bin/gradle" "$@"
