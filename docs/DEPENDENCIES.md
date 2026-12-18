# Dependency record

All licenses were read from the resolved POMs or bundled `META-INF/LICENSE` on
2026-11-14; the shared-engine dependencies were added and their POMs/LICENSE
records read on 2026-12-18 (`mvn dependency:tree` output cross-checked against
`~/.m2` copies).
This library is MPL-2.0; the dependencies below stay under their own terms.
No dependency is GPL/copyleft with wider reach than the MPL obligations, and
nothing is vendored at source level. Every dependency except
`fair-bioheaders-core-wasm` comes from Maven Central; that one artifact is
installed from the official GitHub release by `scripts/install-core-wasm.sh`
after SHA-256 verification because Maven Central publication is pending.

## Runtime (compile scope)

| Artifact | Version | License | Used for |
| --- | --- | --- | --- |
| `io.github.fair-bioheaders:fair-bioheaders-core-wasm` | 0.9.0 | MPL-2.0 (bundled `META-INF/LICENSE` and third-party notices in the jar) | opt-in shared Rust engine Wasm JVM host (Chicory); official release asset `core-v0.9.0`, installed locally by `scripts/install-core-wasm.sh` — jar SHA-256 `fd544b8d06180c3e12163574642c43cdea5e81b3fdf60d4e3ae9f89bdbf37834`, POM SHA-256 `847ff28028d408b2eb02d1a0c7b7cd14241246418b3570b4fd73b37a9db1402c`; embedded module SHA-256 `058ed7eba15572e6ec3d1d48b023e5eb387b7a5e8c3ad0a426c28e4140ea79b8`; engine `0.9.0`, C ABI `0.7`, Wasm interface `0.10`, bundle `fhb-e4069b5663d5922e`, profile `python`, spec commit `72cb46b98160ecc7a7f20ef579a6879d5030c40b` |
| `com.dylibso.chicory:runtime` | 1.7.5 | Apache-2.0 | transitive of `fair-bioheaders-core-wasm`; pure-Java Wasm runtime (no native library) |
| `com.dylibso.chicory:wasm` | 1.7.5 | Apache-2.0 | transitive of Chicory runtime; Wasm parser/module model |
| `com.dylibso.chicory:compiler` | 1.7.5 | Apache-2.0 | transitive of `fair-bioheaders-core-wasm` (Chicory compiler for compiled-mode module support) |
| `org.ow2.asm:asm` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler |
| `org.ow2.asm:asm-commons` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler |
| `org.ow2.asm:asm-tree` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler (`asm-commons`) |
| `org.ow2.asm:asm-analysis` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler (`asm-util`) |
| `org.ow2.asm:asm-util` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler |
| `com.networknt:json-schema-validator` | 3.0.9 | Apache-2.0 | draft/2020-12 contract validation (E0-verified; see `docs/STATUS.md`) |
| `com.ethlo.time:itu` | 1.17.0 | Apache-2.0 | transitive (RFC 3339 date/time checks) |
| `tools.jackson.core:jackson-databind` | 3.1.8 | Apache-2.0 | JSON model shared with the validator |
| `tools.jackson.core:jackson-core` | 3.1.8 | Apache-2.0 | transitive |
| `com.fasterxml.jackson.core:jackson-annotations` | 2.21 | Apache-2.0 | transitive |
| `tools.jackson.dataformat:jackson-dataformat-yaml` | 3.1.8 | Apache-2.0 | transitive (validator YAML input support) |
| `org.snakeyaml:snakeyaml-engine` | 3.0.1 | Apache-2.0 | transitive of the Jackson YAML format |
| `org.slf4j:slf4j-api` | 2.0.20 | MIT | transitive logging API facade |
| `org.yaml:snakeyaml` | 2.7 | Apache-2.0 | direct: low-level YAML *parser* only; scalar typing is decided by this library's own R12 resolver, not by any bundled YAML 1.1/1.2 resolver |

`com.networknt:json-schema-validator` also lists optional dependencies
(`org.jruby.joni:joni`, GraalVM JS regex support); they are `optional=true` in
its POM and are not resolved or required by this project.

## Shared-engine artifact installation

`fair-bioheaders-core-wasm:0.9.0` is built and attested by the
FAIR-bioHeaders-Tools `core-v0.9.0` release; Maven Central publication is
pending (namespace verification/release signing is owned upstream). The
repository therefore pins the exact release coordinates and digests in
`pom.xml` and `scripts/install-core-wasm.sh`:

```bash
sh scripts/install-core-wasm.sh
# or: MAVEN_LOCAL_REPO=/path/to/repo sh scripts/install-core-wasm.sh
```

The script checks the existing local jar/POM if both are present, otherwise
downloads the exact official release assets, verifies the jar and POM SHA-256
values above, and installs them atomically. CI runs the same step before Maven
in `build.yml` and `reader-policy.yml`. Native-purity tests allow only these
documented artifacts on the classpath; `fair-bioheaders-core-wasm` uses pure
Java Chicory and loads no native library.

## Test scope

| Artifact | Version | License |
| --- | --- | --- |
| `org.junit.jupiter:junit-jupiter` (api/params/engine, platform 1.11.4, opentest4j 1.3.0, apiguardian 1.1.2) | 5.11.4 | EPL-2.0 |

## Build

Maven wrapper (`mvnw`) pinned to Apache Maven 3.9.11 (Apache-2.0);
`maven-compiler-plugin` with `release=17`, `maven-surefire-plugin` 3.5.2,
`maven-jar-plugin` 3.4.2 (its manifest names `lib/*.jar` on the class path so
`java -jar` works), `maven-dependency-plugin` 3.8.1 (copies the runtime jars above
to `target/lib/` at `package`; nothing is shaded or repackaged, so each jar keeps
its own license files). Java 17 is the minimum supported JDK (the
json-schema-validator 3.x line targets Java 17); builds run on the current
LTS and newer JDKs — CI pins 17 and 21.

## Data files

`src/main/resources/org/fairbioheaders/schemas/*.json` are verbatim copies of
released FAIR-bioHeaders-Specification files, redistributed under that
repository's license terms with tags, commits and SHA-256 digests recorded in
`provenance.json` (see the LICENSE scope section).
