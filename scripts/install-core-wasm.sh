#!/bin/sh
# Install the exact-pinned FAIR-bioHeaders shared Rust Wasm engine JVM artifact into
# the local Maven repository. The artifact is built and attested by
# FAIR-bioHeaders-Tools release core-v0.9.0; Maven Central publication is pending.
# This script verifies the release jar and POM digests before installing either.
# Usage: sh scripts/install-core-wasm.sh
# Set MAVEN_LOCAL_REPO to override ~/.m2/repository.
set -eu

VERSION=0.9.0
GROUP_PATH=io/github/fair-bioheaders
ARTIFACT=fair-bioheaders-core-wasm
BASE_URL="https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools/releases/download/core-v${VERSION}"
JAR_SHA256=fd544b8d06180c3e12163574642c43cdea5e81b3fdf60d4e3ae9f89bdbf37834
POM_SHA256=847ff28028d408b2eb02d1a0c7b7cd14241246418b3570b4fd73b37a9db1402c

LOCAL_REPO=${MAVEN_LOCAL_REPO:-"${HOME}/.m2/repository"}
TARGET_DIR="${LOCAL_REPO}/${GROUP_PATH}/${ARTIFACT}/${VERSION}"
JAR="${TARGET_DIR}/${ARTIFACT}-${VERSION}.jar"
POM="${TARGET_DIR}/${ARTIFACT}-${VERSION}.pom"

sha256() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$1" | awk '{print $1}'
  else
    echo "no sha256sum or shasum available" >&2
    exit 1
  fi
}

verify() {
  file=$1
  expected=$2
  actual=$(sha256 "$file")
  if [ "$actual" != "$expected" ]; then
    echo "digest mismatch for $file: expected $expected, got $actual" >&2
    exit 1
  fi
}

if [ -f "$JAR" ] && [ -f "$POM" ]; then
  verify "$JAR" "$JAR_SHA256"
  verify "$POM" "$POM_SHA256"
  echo "verified ${ARTIFACT}:${VERSION} in ${TARGET_DIR}"
  exit 0
fi

work=$(mktemp -d "${TMPDIR:-/tmp}/fair-bioheaders-core-wasm.XXXXXX")
trap 'rm -rf "$work"' EXIT HUP INT TERM
download() {
  url=$1
  output=$2
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL "$url" -o "$output"
  elif command -v wget >/dev/null 2>&1; then
    wget -q "$url" -O "$output"
  else
    echo "no curl or wget available" >&2
    exit 1
  fi
}

download "${BASE_URL}/${ARTIFACT}-${VERSION}.jar" "${work}/${ARTIFACT}-${VERSION}.jar"
download "${BASE_URL}/${ARTIFACT}-${VERSION}.pom" "${work}/${ARTIFACT}-${VERSION}.pom"
verify "${work}/${ARTIFACT}-${VERSION}.jar" "$JAR_SHA256"
verify "${work}/${ARTIFACT}-${VERSION}.pom" "$POM_SHA256"

mkdir -p "$TARGET_DIR"
cp "${work}/${ARTIFACT}-${VERSION}.jar" "${TARGET_DIR}/.${ARTIFACT}-${VERSION}.jar.tmp"
cp "${work}/${ARTIFACT}-${VERSION}.pom" "${TARGET_DIR}/.${ARTIFACT}-${VERSION}.pom.tmp"
mv "${TARGET_DIR}/.${ARTIFACT}-${VERSION}.jar.tmp" "$JAR"
mv "${TARGET_DIR}/.${ARTIFACT}-${VERSION}.pom.tmp" "$POM"
echo "installed and verified ${ARTIFACT}:${VERSION} into ${TARGET_DIR}"
