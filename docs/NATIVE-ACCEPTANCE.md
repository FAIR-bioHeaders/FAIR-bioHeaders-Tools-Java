# Running the tests

Everything runs on the JDK and Maven alone. The engine is a WebAssembly module run by
the pure-Java Chicory host: no native library, no subprocess, no Python. The inputs are
this repository and read-only checkouts of the specification's test vectors.

## Commands

```bash
# 0. Check the engine's JAR and POM against the release.
sh scripts/verify-core-wasm.sh

# 1. Released contracts. Repeat with v1.0.0 and -Dtest=FileVectorTest.
git clone -b v0.6.0 https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Specification ../spec-v0.6.0
./mvnw clean test -DexcludedGroups=draft -Dfh.spec.dir=$PWD/../spec-v0.6.0
sh .github/scripts/assert-reports.sh 402

# 2. Drafts (rule V7), counted separately.
git clone https://github.com/FAIR-bioHeaders/FHT-Specification ../fht-pin
git -C ../fht-pin checkout 86438f21c3a17a58334c97aed4955be1a2393522
git clone https://github.com/FAIR-bioHeaders/FHGM-Specification ../fhgm-pin
git -C ../fhgm-pin checkout 06176262f9824f26d974a15d8feeebde1fbeb0a8
./mvnw clean test -Dgroups=draft -Dfh.fht.dir=$PWD/../fht-pin/conformance \
  -Dfh.fhgm.dir=$PWD/../fhgm-pin/development/conformance
sh .github/scripts/assert-reports.sh 303
```

`FH_SPEC_DIR`, `FH_FHT_DIR` and `FH_FHGM_DIR` do the same as the properties, and a
sibling checkout is found by name. A named directory without the suite is an error.
Without a checkout the vector tests are skipped and Maven still succeeds, so
`assert-reports.sh` is what counts: it fails on any skip.

CI runs Temurin 17 and 21 on Linux and macOS. Windows is not tested.

## What fails the build

| guard | fails when |
| --- | --- |
| `assert-reports.sh` | a report is missing, a class ran nothing, anything was skipped or failed, or fewer tests ran than the bound: guard-bound: released=402, measured=402; guard-bound: draft=303, measured=303 (2026-12-31). `ReportBoundConsistencyTest` keeps these equal to `build.yml` and STATUS.md. |
| `FileVectorTest`, `AcceptanceLedgerTest` | a file vector misses its manifest verdict or reads differently as a stream, or a vector is not accounted for |
| `SharedEngineTest` | the engine's JAR, module, version or fixtures differ from the pins; an engine failure is not reported as one; input bytes change; or `verifyFile` holds the file in memory |
| `EnginePoolTest` | two callers share an engine, one is kept after a failure, or concurrent calls get a wrong verdict |
| `DraftHarness`, `FhgmHarness` | a draft checkout is not the pinned revision (`DraftPins`) |
| `NativePurityTest`, `build.yml` | a source starts a process or loads a native library or script engine, the class path holds an undocumented jar, or another language's project file appears |
