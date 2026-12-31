#!/bin/sh
# Resolve the POM dependency using Maven itself and compare the local artifacts
# with the attested core-v0.11.0 GitHub Release. Run from the repository root.
set -eu

repo=${MAVEN_LOCAL_REPO:-"${HOME}/.m2/repository"}
version=0.11.0
artifact=fair-bioheaders-core-wasm
base="$repo/io/github/fair-bioheaders/$artifact/$version/$artifact-$version"

./mvnw -B -ntp -C "-Dmaven.repo.local=$repo" \
  org.apache.maven.plugins:maven-dependency-plugin:3.9.0:resolve \
  -DincludeArtifactIds="$artifact"

verify() {
  if command -v sha256sum >/dev/null 2>&1; then
    sum=$(sha256sum "$1")
  else
    sum=$(shasum -a 256 "$1")
  fi
  if [ "${sum%% *}" != "$2" ]; then
    echo "SHA-256 mismatch for $1" >&2
    exit 1
  fi
}

verify "$base.jar" fa652a7f3a6aee7bd9eaf29024c863f2589414ad5d948d65bf10d4a2dc10ffe1
verify "$base.pom" c0fa7e9bbb64310f790f13834bf6be2421cb35fc0d39150b5b00f90ea01ea3c1
echo "Verified $artifact:$version JAR and POM"
