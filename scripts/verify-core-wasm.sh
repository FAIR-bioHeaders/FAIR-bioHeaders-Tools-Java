#!/bin/sh
# Resolve the POM dependency using Maven itself and compare the local artifacts
# with the attested core-v0.10.0 GitHub Release. Run from the repository root.
set -eu

repo=${MAVEN_LOCAL_REPO:-"${HOME}/.m2/repository"}
version=0.10.0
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

verify "$base.jar" 5453df3d4af102dae7aa4e20da3f8820597bd6d6e7fa6f0869be816c7de99c48
verify "$base.pom" e3d74151a137972218e1106f71d724200509f24fb39b9a77359849c498df4feb
echo "Verified $artifact:$version JAR and POM"
