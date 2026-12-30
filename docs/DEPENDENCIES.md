# Dependency record

All licenses were read from the resolved POMs or bundled `META-INF/LICENSE` on
2026-11-14; the shared-engine dependencies were added and their POMs/LICENSE
records read on 2026-12-18 (`mvn dependency:tree` output cross-checked against
`~/.m2` copies). The 0.11.0 engine POM, bundled licence and notices were
checked again on 2026-12-20.
This library is MPL-2.0; the dependencies below stay under their own terms.
No dependency is GPL/copyleft with wider reach than the MPL obligations, and
nothing is vendored at source level. Maven resolves the dependencies below from Central.

## Runtime (compile scope)

| Artifact | Version | License | Used for |
| --- | --- | --- | --- |
| `io.github.fair-bioheaders:fair-bioheaders-core-wasm` | 0.11.0 | MPL-2.0 (bundled `META-INF/LICENSE` and third-party notices in the jar) | the shared Rust engine and its JVM host (Chicory); official release asset `core-v0.11.0`, verified by `scripts/verify-core-wasm.sh` — jar SHA-256 `fa652a7f3a6aee7bd9eaf29024c863f2589414ad5d948d65bf10d4a2dc10ffe1`, POM SHA-256 `c0fa7e9bbb64310f790f13834bf6be2421cb35fc0d39150b5b00f90ea01ea3c1`; embedded module SHA-256 `68711fcf9f61291bca524fa79c958c2f3ef1b2e4330aed465162c1389872542a`; engine `0.11.0`, C ABI `0.8`, Wasm interface `0.12`, bundle `fhb-b92850d5ef8a2003`, profile `family-1`, spec commit `fde0e6d01aa6ff564f33e1c07f84d587a2950af9` |
| `com.dylibso.chicory:runtime` | 1.7.5 | Apache-2.0 | transitive of `fair-bioheaders-core-wasm`; pure-Java Wasm runtime (no native library) |
| `com.dylibso.chicory:wasm` | 1.7.5 | Apache-2.0 | transitive of Chicory runtime; Wasm parser/module model |
| `com.dylibso.chicory:compiler` | 1.7.5 | Apache-2.0 | transitive of `fair-bioheaders-core-wasm` (Chicory compiler for compiled-mode module support) |
| `org.ow2.asm:asm` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler |
| `org.ow2.asm:asm-commons` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler |
| `org.ow2.asm:asm-tree` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler (`asm-commons`) |
| `org.ow2.asm:asm-analysis` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler (`asm-util`) |
| `org.ow2.asm:asm-util` | 9.9.1 | BSD-3-Clause | transitive of Chicory compiler |
| `tools.jackson.core:jackson-databind` | 3.1.8 | Apache-2.0 | reads the engine's reports; the type of `VerifyResult.metadata()` |
| `tools.jackson.core:jackson-core` | 3.1.8 | Apache-2.0 | transitive |
| `com.fasterxml.jackson.core:jackson-annotations` | 2.21 | Apache-2.0 | transitive |

## Shared-engine artifact verification

Maven resolves `fair-bioheaders-core-wasm:0.11.0` directly from
[Central](https://repo.maven.apache.org/maven2/io/github/fair-bioheaders/fair-bioheaders-core-wasm/0.11.0/).
Both CI workflows check the resolved JAR and POM against the SHA-256 values
above from [core-v0.11.0](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools/releases/tag/core-v0.11.0).
A mismatch stops the job, including on a cache hit.

```bash
sh scripts/verify-core-wasm.sh
```

For a separate cache set `MAVEN_LOCAL_REPO` for the script and pass the
same directory to later Maven commands with `-Dmaven.repo.local`.

Native-purity tests allow only these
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
its own license files). Java 17 is the minimum supported JDK; builds run on the current
LTS and newer JDKs — CI pins 17 and 21.
