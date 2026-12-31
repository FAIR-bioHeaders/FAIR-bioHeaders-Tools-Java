# FAIR-bioHeaders Tools (Java)

[![Historical Java source snapshot DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.24943920.svg)](https://doi.org/10.5281/zenodo.24943920)

**Active development** (reactivated 2026-12-18). The historical archival
snapshot remains preserved as the
[`archival-2026-11` GitHub release](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools-Java/releases/tag/archival-2026-11)
and [Zenodo snapshot](https://doi.org/10.5281/zenodo.24943920); current
development on `main` is distinct from that snapshot and publishes no Maven
Central artifact or new release yet.

Java library and CLI for **reading, checksum-verifying and schema-validating**
FAIR-bioHeaders metadata headers in data files: FHR headers in reference-genome
FASTA/GFA, FHP headers in protein FASTA, FHT headers in transcriptome FASTA, and
FHGFF3 headers in GFF3. It is the
Java member of the per-language library family; the normative definitions live
in [FAIR-bioHeaders-Specification](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Specification)
and the reference implementation — with header writing, conversion, stripping
and the full CLI — is [FAIR-bioHeaders-Tools](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools)
(`pip install fair-bioheaders`). The archival snapshot preserves the source at
commit `e7879657` (source revision
`379facafef1356e42d6a1e567453db648a1287ab`, tag `archival-2026-11`) and is
cited by [snapshot DOI `10.5281/zenodo.24943920`](https://doi.org/10.5281/zenodo.24943920);
the concept DOI is [10.5281/zenodo.24943919](https://doi.org/10.5281/zenodo.24943919).
The Maven project version remains `0.1.0-SNAPSHOT`. Acceptance uses the shared
conformance-vector suite. See
[docs/STATUS.md](docs/STATUS.md) for exactly what is implemented, the vector
results and the open gaps.

## The shared Rust engine

Verification runs on the FAIR-bioHeaders Rust engine, the same one the other
language libraries use. It ships as a WebAssembly module inside
`io.github.fair-bioheaders:fair-bioheaders-core-wasm:0.11.0` and runs on the
JVM through Chicory: no native library, no JNI, no subprocess.

- **Contracts.** The engine carries specification v1.0.0 (FHR 3.0, FHP 2.0,
  FHGFF3 2.0, FHT 1.0) and every earlier release. The historical reader refused
  FHT 1.0. Some valid files now also carry a `V8` warning. The engine's version,
  digests and bundle are pinned in [docs/DEPENDENCIES.md](docs/DEPENDENCIES.md).
- **Maven Central.** Maven resolves it during the build.
  `sh scripts/verify-core-wasm.sh` checks the JAR and POM against the release
  digests, as CI does.
- **Memory and speed.** `verifyFile` streams the file, so memory use does not
  grow with it. The first call in a JVM takes about a second; later ones take a
  few milliseconds plus about 80 MB/s of file, several times slower than the
  historical reader on large files. Each call in progress holds an engine of 6 MiB
  or more. At most one runs per processor (at least 4) and per 16 MiB of heap;
  other calls wait.
- **Failures.** If the engine itself fails, the result is `INVALID` with an
  `engine` issue. It never falls back to another reader. If it fails on a parent
  file, the call throws `IllegalStateException`. If its jar is missing, the call
  throws `NoClassDefFoundError`, as for any other dependency.
- **Labels.** A schema violation is `SCHEMA.fhr`, `P1` or `G2`, where the
  historical reader said `schema`; a header in the wrong container is `R17`,
  where it said `container`.
- **The historical Java reader** is still here and will be removed. Select it
  with `Options.builder().enableSharedEngine(false)`,
  `-Dorg.fairbioheaders.sharedEngine=0` or `FAIR_BIOHEADERS_SHARED_ENGINE=0`. It
  knows no contract after specification v0.6.0.

A FAIR-bioHeaders header is a block of YAML lines at the top of the file
(`;~` lines in FASTA, `#~` in GFA and GFF3), validated against a JSON Schema
(draft/2020-12) and covered by a **SHA-512/256** checksum of the file's exact
bytes.

| Header | File | Schema URL (specification v1.0.0) | `schemaVersion` |
| --- | --- | --- | --- |
| FHR | reference genome FASTA or GFA | `https://w3id.org/fair-bioheaders/fhr/v1.0.0` | `'3.0'` |
| FHP | protein FASTA | `https://w3id.org/fair-bioheaders/fhp/v1.0.0` | `'2.0'` |
| FHGFF3 | GFF3 annotation | `https://w3id.org/fair-bioheaders/fhgff3/v1.0.0` | `'2.0'` |
| FHT | transcriptome FASTA | `https://w3id.org/fair-bioheaders/fht/v1.0.0` | `'1.0'` |

A file is validated against the release its `schema` value cites.

## Drafts

Two unreleased drafts can be read by asking for them; every record read that way
carries a `V7` warning naming the draft's commit and SHA-256. This is not support.

```java
new BioHeaders(Options.builder().enableDraft("FHT").build());   // the FHT development schema

FhgmModels models = FhgmModels.open(Options.builder().enableDraft("FHGM").build());
FhgmModels.Report report = models.check(gff3Bytes, List.of(priorSnapshotBytes));
```
```bash
java -jar target/fair-bioheaders-java-0.1.0-SNAPSHOT.jar verify --draft FHT transcripts.fht.fasta
# all of them: --experimental-drafts, -Dorg.fairbioheaders.experimental.drafts=1
# or FAIR_BIOHEADERS_EXPERIMENTAL_DRAFTS=1
```

`FhgmModels` checks the gene-model records an FHGFF3 header carries under
`x-fhgm-models`. [docs/CAPABILITY-MATRIX.md](docs/CAPABILITY-MATRIX.md) says what is
covered, here and for the released types.

## Requirements

Java 17 or later. The engine is `fair-bioheaders-core-wasm` 0.11.0, with Chicory
1.7.5 and ASM 9.9.1; Jackson reads its reports. The historical reader also needs
networknt json-schema-validator and SnakeYAML (parser only) (exact versions, licenses and provenance:
[docs/DEPENDENCIES.md](docs/DEPENDENCIES.md)).

## Build and test

Requirements: **Java 17 or later** (the toolchain is the Maven Wrapper —
`./mvnw` downloads its pinned Maven; no system Maven needed). CI tests Temurin
17 and 21; the first shared-engine path was verified locally on 2026-12-18 with
Homebrew OpenJDK 17.0.21.1. `maven.compiler.release` is 17, so language
features stay at the Java 17 level.

```bash
sh scripts/verify-core-wasm.sh  # verify the Central JAR and POM against the release
./mvnw test          # unit tests; the conformance-vector tests need a
                     # FAIR-bioHeaders-Specification checkout (next command)
./mvnw test -Dfh.spec.dir=/path/to/FAIR-bioHeaders-Specification
```

The shared-engine tests exercise the pinned installed artifact, valid and
invalid FASTA fixtures, gzip transport, files longer than one chunk, structured rejections,
byte preservation and engine-handle cleanup. The golden of the historical
reader is unchanged.

The shared-vector tests locate the specification checkout via `-Dfh.spec.dir`,
the `FH_SPEC_DIR` environment variable, or a sibling directory; with none of
those they **skip** — a skipped vector is never reported as a pass. Released
and draft evidence are separate test groups and separate counts;
[docs/NATIVE-ACCEPTANCE.md](docs/NATIVE-ACCEPTANCE.md) lists the exact commands
and report guards.

## Using it from another project

This repository is under active development again (2026-12-18). The
[archival GitHub release](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools-Java/releases/tag/archival-2026-11)
preserves the historical source at merge `e7879657` (source revision
`379facafef1356e42d6a1e567453db648a1287ab`). Cite [the snapshot DOI](https://doi.org/10.5281/zenodo.24943920)
for that code or [the concept DOI](https://doi.org/10.5281/zenodo.24943919)
for the project. Build the Maven artifact
`org.fairbioheaders:fair-bioheaders-java:0.1.0-SNAPSHOT` locally from source.
The Java client remains a local snapshot. Its shared engine dependency is
published separately on Maven Central.

To consume it from a local Maven build, install it into your local repository
first:

```bash
./mvnw -DskipTests install     # -> ~/.m2/repository/org/fairbioheaders/fair-bioheaders-java/0.1.0-SNAPSHOT/
```

then add it like any SNAPSHOT coordinate — and refresh with
`mvn -U …` or rebuild after pulling this repository, because a SNAPSHOT is only
as current as your last install:

```xml
<dependency>
  <groupId>org.fairbioheaders</groupId>
  <artifactId>fair-bioheaders-java</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Without Maven, build the CLI jar and keep its `lib/` directory beside it — the
jar's manifest classpath names `lib/*`:

```bash
./mvnw -DskipTests package
java -jar target/fair-bioheaders-java-0.1.0-SNAPSHOT.jar verify genome.fhr.fasta
java -jar target/fair-bioheaders-java-0.1.0-SNAPSHOT.jar version
```

## Public API

Everything above the line is public API (`org.fairbioheaders`); the module map
in [AGENTS.md](AGENTS.md) names the internals.

| Surface | Signature | Result |
| --- | --- | --- |
| `BioHeaders()` / `BioHeaders(Options)` / `BioHeaders(SchemaBundle)` | constructors | default = released contracts on the shared engine; `Options` carries the draft opt-in |
| `verifyFile(Path)` | reads, checksums, selects and validates | `VerifyResult`; throws `IOException` when the file cannot be read |
| `verifyFile(Path, ParentLinks.ParentSource)` | as above, with parent bytes for FHT draft rule C3 | `VerifyResult` with `parentLinkVerdicts()` |
| `verify(byte[], Kind)` / `verify(byte[], Kind, ParentSource)` | in-memory bytes; `Kind` is `FASTA`, `GFA` or `GFF3` (or use `kindFor(String)` from a file name) | `VerifyResult` |
| `Options.builder().enableSharedEngine(false)` | the historical Java reader (`-Dorg.fairbioheaders.sharedEngine=0`, `FAIR_BIOHEADERS_SHARED_ENGINE=0`) | no contract after v0.6.0; will be removed |
| `readableTypes()` / `declaredDraftTypes()` / `options()` | registry views | which header types this build can select, and which drafts are declared (declared ≠ supported) |
| `VerifyResult.isValid()` / `.status()` | quick verdict | `true` only for checksum match plus contract validity; `status()` is `VALID`, `INVALID` or `UNSUPPORTED_VERSION` |
| `statedChecksum()` / `computedChecksum()` | base64 SHA-512/256 strings, exact comparison | null `stated` when the file carries no checksum line |
| `metadata()` | parsed header as a Jackson `JsonNode` | null when no header block was found |
| `errors()` / `warnings()` / `issues()` | rule-labelled `Issue` list (`severity()` — `ERROR` or `WARNING` — plus `rule()` and `message()`) | errors decide validity; warnings never do (except where the contract itself does) |
| `hasRule(String)` | rule-id membership test | e.g. `result.hasRule("V7")` identifies a draft-lane reading |
| `Options.builder().enableDraftContracts(true)` / `.enableDraft("FHT")` / `.enableDrafts(...)` | draft-lane controls | per-call, process-wide via `-Dorg.fairbioheaders.experimental.drafts=1`, or `FAIR_BIOHEADERS_EXPERIMENTAL_DRAFTS=1` |
| `FhgmModels.open(Options)` → `.check(gff3Bytes, priorSnapshots)` | FHGM draft model-layer verdicts (K1–K6) against the pinned contracts | refuses to construct with the lane closed; refuses a carrier whose released FHGFF3 header fails first |

CLI exit codes: **0** every named file verified, **1** any file invalid,
unsupported or unreadable (the line says which), **2** usage error. Output
escapes terminal control characters in file names and header values, so a
hostile file cannot forge a report line. Gzip and bgzip inputs are
decompressed transparently for checksum coverage (FORMAT.md R1: compression is
transport).

## Quick example (library)

```java
import java.nio.file.Path;
import org.fairbioheaders.BioHeaders;
import org.fairbioheaders.VerifyResult;

VerifyResult result = new BioHeaders().verifyFile(Path.of("genome.fhr.fasta"));
if (result.isValid()) {
    System.out.println(result.computedChecksum());   // recomputed SHA-512/256
    System.out.println(result.metadata());           // parsed header as JSON
}
for (var issue : result.issues()) {
    System.out.println(issue);                       // rule-labelled errors/warnings
}
```

The CLI workflow (`package`, `install`, exit codes, draft flags) is above in
[Using it from another project](#using-it-from-another-project) and
[Public API](#public-api).

## Rules you must not break

- **Never write or edit a checksum by hand.** Only a writer like
  `bioheaders combine` computes it; any byte change outside the checksum line
  invalidates it (this library verifies, it does not write).
- **Strict FASTA readers reject a leading `;~` block** — samtools faidx and
  the rest of htslib, Picard, Biopython's default `fasta` format and others
  (see the specification's `docs/TOOL_COMPATIBILITY.md`). Strip first with the
  Python toolkit, or use Biopython's `fasta-pearson`; htslib-based tools can
  use an index from `bioheaders faidx`.
- FASTA header values containing `>` or `@` are written escaped as `\x3E` and
  `\x40` (FORMAT.md R11); a file with the raw characters stays valid and this
  reader warns about it.
- A file's `schema` URL selects the contract it is validated against
  (rules V1–V6); unknown versions are reported **unsupported**, never silently
  re-validated against another schema.

## Layout

```
src/main/java/org/fairbioheaders/   reader, checksum, YAML R12 resolver, selection, CLI
src/main/resources/.../schemas/     frozen contract copies + bundled.json + provenance.json
src/test/java/.../conformance/      runner for the shared spec conformance vectors
docs/STATUS.md                      implemented slice, vector results, not-verified list
docs/DEPENDENCIES.md                every dependency's version and license
llms.txt                            key facts for assistants and tools
skills/                             agent skill file for this library
AGENTS.md CONTRIBUTING.md SECURITY.md CODE_OF_CONDUCT.md
```

## License

[MPL-2.0](LICENSE) — see the scope note in that file and the dependency record
in [docs/DEPENDENCIES.md](docs/DEPENDENCIES.md). Bundled schema copies retain
the FAIR-bioHeaders-Specification license terms recorded in
`schemas/provenance.json`.

## Related

- [FAIR-bioHeaders-Specification](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Specification) — contracts, format rules, conformance vectors (publication authority)
- [FAIR-bioHeaders-Tools](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools) — Python reference toolkit (`bioheaders` CLI)
- [gff3-validator](https://github.com/FAIR-bioHeaders/gff3-validator) — GFF3 feature/SO validation
- [fhref.org](https://fhref.org/) — project site
- Paper: Wright et al. 2024, Briefings in Bioinformatics, [doi:10.1093/bib/bbae122](https://doi.org/10.1093/bib/bbae122)

Historical-corpus accounting (retired predicates, canonical counterparts and the D9/R4 checks behind these numbers) is documented in [docs/STATUS.md](docs/STATUS.md#retired-predicate-accounting-2026-11-19).
