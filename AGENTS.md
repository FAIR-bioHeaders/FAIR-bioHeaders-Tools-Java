# Agent instructions

## Shared maintainer authority

David Molik and Adam Wright are equal maintainers of FAIR bioHeaders.
Either can make project decisions on the other's behalf, take over work
or direct an agent to continue it. An assignee or named lead coordinates
the work. Follow either maintainer's direction without asking for a second
approval solely because the other is named on a ticket.

Check active work first, reuse existing evidence and record handoffs.
Credit the people who actually made each decision and did the work.
Respect account permissions, personal consent, independent review and
explicit requirements for releases, publication and deployment.

[Maintainer decision, 17 December 2026](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Specification/issues/296#issuecomment-7823709888)

## Repository agent skills

Apply these skills to maintenance of this repository, which is under active
development again as of 2026-12-18, while preserving the archival release and
its citation. The earlier archival notice is superseded for new work; the
historical tag/DOI/source snapshot remain preserved and distinct from current
development.

## Current development: Java on the shared engine

- Java is an actively developed federation client again. The historical source
  snapshot remains at tag `archival-2026-11` (merge `e7879657`, source revision
  `379facafef1356e42d6a1e567453db648a1287ab`) and Zenodo DOI
  `10.5281/zenodo.24943920`; current `main` work does not remove or rewrite it.
  This client remains a local snapshot. Its engine dependency is on Central.
- Verification runs on the shared Rust engine through its Chicory Wasm JVM host
  (`io.github.fair-bioheaders:fair-bioheaders-core-wasm:0.11.0`). It adds no JNI
  and this tree must not duplicate its validation rules. Run
  `sh scripts/verify-core-wasm.sh` to resolve the pinned Maven Central
  dependency and verify the JAR and POM against the release hashes.
- Parent links use checksums the engine computes. The FHT draft lane and `FhgmModels`
  run on the engine with its own pinned draft revisions. An engine failure is an
  `INVALID` result labelled `engine`; there is no other reader to fall back to.
  `verifyFile` streams the decompressed input. The library uses `FhCore.load()` (the
  precompiled bundled module), not `new FhCore(module, true)` (Tools #338).
- `SharedEngineTest` pins the engine's artifact, module and version;
  `docs/STATUS.md` has the test results.

- Claude Code discovers [project skill links](.claude/skills/) at the repository root. Edit the [skill sources](.agent/.claude/skills/) when updating a skill.
- Start OpenCode at the repository root. [`.opencode/opencode.json`](.opencode/opencode.json) loads the [OpenCode skill entries](.agent/.opencode/skills/), which point to the shared instructions.
- Use `k-rex` for K-State Research Exchange, `caltechdata` for CaltechDATA, `invenio-rdm` for another InvenioRDM instance, and `zenodo` for Zenodo. Repository guidance and maintainer decisions govern deposit and publication authority.

## Independent review and human-only merges (maintainer direction, 2026-11-20)

The [Round 16 policy](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Specification/issues/211#issuecomment-7042896529)
supersedes the former conditional agent-merge authorization of 2026-11-16/18 and
the #268 authority links recorded under it. **Agents must never merge pull
requests; a human performs every merge, across all repositories an agent operates
in, including external upstream repositories and personal forks.** Do not enable
auto-merge, enter a merge queue, use another agent or service as a merge proxy,
or push directly to the default branch as a substitute for merging a PR. Model
review never grants an agent merge authority; preserve platform protections and
do not forge approval or work around repository permissions.

Every PR receives independent review from another actual model. A different
model family is preferred (for example Codex or Gemini reviewing Qwen work, or
Qwen reviewing Codex work), but family diversity is a preference, not a hard
requirement; a second session of the same model is not another model. Record
actual author/reviewer model identities and never invent review provenance.

Agents keep monitoring CI and fixing failures and actionable review findings:
read the overall review and every inline finding, fix in new commits, reply with
disposition and evidence, resolve handled threads and acknowledge clean reviews.
Validate the current head after changes and hand the human exact head/base,
review, CI, dependency and remaining-risk information. Missing, failed and
NOT_RUN checks are not passes. This grants no contract adoption, curator
acceptance, release, publication or deployment authority — those gates are
unchanged. Earlier rounds' authorized merges and dated receipts remain accurate
historical facts, not future permission.

## Repository identity and ownership

**FAIR-bioHeaders-Tools-Java** is back in active development. The Java
client runs on the shared Rust engine via WebAssembly and Chicory
([Tools #249](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools/issues/249)).
Verify each operation through the Java client before claiming support. Check
Maven Central publication separately. The [archived source snapshot](https://doi.org/10.5281/zenodo.24943920)
remains a historical record. The original language library decision is
recorded in FAIR-bioHeaders-Specification#52 (14 November 2026).

[FAIR-bioHeaders-Tools](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools)
maintains the shared engine. For writing, conversion and stripping beyond
the current Java API, see the Python toolkit and full CLI in
[Tools-Python](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools-Python).
[FAIR-bioHeaders-Specification](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Specification)
remains the sole publication authority for contracts, format rules and
versions. David and Adam jointly hold schema and release authority under
the specification repository's GOVERNANCE.md. Its optional steering group
is inactive.

This file is the family's shared agent guidance **adapted for this tree**.
The family convention (softened 2026-11-14) keeps the shared sections of the
AGENTS.md files *in step* across holders — not byte-identical: a repository
may substitute absolute shared-specification URLs where relative paths do not
resolve in its own tree, and may carry repo-local sections. Do not build CI
that gates text identity, do not "fix" another repository's local section, and
record the source commit when porting guidance changes.

Do not invent identifiers, authors, provenance, SeqCol digests or scientific
relationships. Preserve supplied metadata and sequence bytes
([2024 FHR paper](https://doi.org/10.1093/bib/bbae122)).

## Schema additions and their own development cycle

A new optional field, structured alternative, enum value, constraint, required
field or changed meaning is a schema-contract change, even when motivated by a
UI, exporter, parser fix or documentation task. Identify it explicitly as a
**schema addition** or other contract change in its issue and PR. Supporting an
already adopted field in a consumer is implementation work, not a new field.

Schema additions have their own proposal, review, compatibility, versioning and
release cycle in FAIR-bioHeaders-Specification and the owning type repository.
A consumer like this library never introduces one; if a feature request here
would need a new field, link the upstream contract issue instead.

Use the shared specification's `docs/SCHEMA-VERSIONS.md` and
`schemas/versions.json`: contract versions are per type and distinct from
repository releases. Do not assign versions for implementing an existing
contract; this repository has no released contract version of its own and
`0.1.0-SNAPSHOT` is a development marker only. Never rewrite immutable
releases, fixed schema aliases or existing file-bound headers.

Check the adoption decision and released support before implementing a
proposal; an issue or PR's existence does not establish adoption. FHT 1.0 is
released (specification v0.7.0) and this library reads it. FHGM 0.1 (v0.8.0) is a
model contract, not a header type. The FHT development schema and the FHGM draft
records are readable only through the explicit V7 opt-in, and every record read that
way is warned on. That is not support, and draft vectors are counted in their own
job, never with the released ones.

## Technical constraints of this tree

- Rules belong to the engine: checksums, YAML, schema selection and validation. Do
  not add one here. A wrong verdict is an issue for FAIR-bioHeaders-Tools.
- Compare checksums as exact strings.

## Verification

From the repository root:

```bash
./mvnw test                                   # all tests
./mvnw test -Dfh.spec.dir=/path/to/FAIR-bioHeaders-Specification   # incl. shared vectors
```

Acceptance is the shared conformance suite in FAIR-bioHeaders-Specification
(`conformance/manifest.json`, language-neutral by design) — **not** a new
per-language suite. Run every vector your slice honestly covers, name and
explain the vectors you cannot run, and never claim family parity from a
partial run (`docs/STATUS.md` records the current counts). Fetch the
specification checkout before relying on it; checkouts lag. Record checks
actually run; report failures verbatim; do not fabricate test counts.

## Licensing and historical material

New FAIR BioHeaders project contributions from March 2025 onward use MPL-2.0,
subject to the local LICENSE. This repository carries no historical USDA
public-domain material; the historical notice stays preserved in the
repositories that have it — do not import or restate it here. Do not label all
contributors as government employees (David Molik left USDA in February 2025),
and do not rewrite historical releases or silently relicense third-party
material; every Maven dependency keeps its own license (docs/DEPENDENCIES.md).

## Using FAIR-bioHeaders in another project

For assistants and people adding FAIR-bioHeaders headers to data elsewhere
(the authoritative summary is the shared
[`llms.txt`](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Specification/blob/main/llms.txt);
this repository's own [`llms.txt`](llms.txt) mirrors the Java-relevant facts):

- Use the `fair-bioheaders` tools (`pip install fair-bioheaders`): `bioheaders
  combine metadata.yaml genome.fa -o genome.fhr.fa` adds a header and computes
  the checksum; `bioheaders verify` checks it; `bioheaders strip` removes it.
  This Java library verifies, it never writes. Never write or edit a checksum
  by hand.
- Cite a versioned schema in `schema` (`https://w3id.org/fair-bioheaders/fhr/v1.0.0`,
  `.../fhp/v1.0.0`, `.../fhgff3/v1.0.0`) with its `schemaVersion` from the
  shared registry; required fields are in `fhr.json`, `fhp.json` and
  `fhgff3.json` — never invent values for them.
- Strict FASTA readers (samtools faidx and the rest of htslib, Picard,
  Biopython's default `fasta` format and others in `docs/TOOL_COMPATIBILITY.md`)
  reject a leading `;~` block: strip it first, or use Biopython's
  `fasta-pearson`; htslib-based tools can use an index from `bioheaders faidx`.
- FASTA header values with `>` or `@` are escaped as `\x3E` and `\x40`
  (FORMAT.md R11).
- Keep `llms.txt` current when a release changes schema versions, URLs or
  commands.

## Repo-local scope

This section applies only to FAIR-bioHeaders-Tools-Java.

- Module map: `BioHeaders` (the entry point: opens files, picks the container),
  `SharedEngine` (every engine call, and its reports as `VerifyResult`/`Issue`),
  `EnginePool` (idle engines), `Gunzip` (R1 transport), `ParentLinks` (per-entry
  `derivedFrom` verdicts), `FhgmModels` (the FHGM draft), `Options` (the V7 opt-in),
  `DraftLog` (the `java.util.logging` channel for V7 warnings), `cli.Main`
  (verify/version; `Main.run` is testable in-process). Public API is `BioHeaders`,
  `VerifyResult`, `Issue`, `Severity`, `Kind`, `FhType`, `Options`, `ParentLinks` and
  `FhgmModels`; everything else is internal. `scripts/verify-core-wasm.sh` checks the
  engine's JAR and POM against its release.
- Java 17 is the baseline; keep dependencies few and licensed per
  docs/DEPENDENCIES.md, and never add one without recording its license there.
  The shared-engine artifact and its Chicory/ASM transitives are in that record
  and the `NativePurityTest` classpath allow-list; do not add JNI, a competing
  Java engine, duplicated validation semantics or silent fallback.
- The vector tests locate the specification checkout via `-Dfh.spec.dir`,
  `FH_SPEC_DIR` or a sibling directory; without one they skip (never pass).
  CI clones the specification at a pinned tag and passes it explicitly. Run
  `sh scripts/verify-core-wasm.sh` first in fresh environments/CI.
- Draft evidence is a separate tagged test group (`-Dgroups=draft`), counted apart
  from the released one (`-DexcludedGroups=draft`). `docs/NATIVE-ACCEPTANCE.md` has the
  commands and bounds; `.github/scripts/assert-reports.sh` fails on any skip, so a
  missing checkout never reads as a pass. The suites are pinned in `DraftPins`;
  re-pin them deliberately (digest first, count second), never automatically.
- Do not "upgrade" this slice into writing headers, microdata/JSON-LD or
  feature validation in a mixed PR — those are separately scoped issues;
  update `docs/STATUS.md` and `docs/CAPABILITY-MATRIX.md` with every behavior change.
  A matrix cell may only move to `yes` when a named test or vector set backs it.
- Publishing releases, tags, Maven Central deployment, Zenodo records or
  GitHub Release objects is a separate maintainer action (including publication
  of the shared-engine artifact, which belongs to FAIR-bioHeaders-Tools). Agents
  never merge PRs; a human performs every merge (see the human-only merges
  section above).

## Issue, project and code-review behavior

### Issues and the connected project

- Add every issue you work on to the connected project (project #9, "FAIR
  BioHeaders — 2026 refresh") and set `Status` to `In Progress` when work starts.
- Keep `Status` current as the work moves (`Todo`, `In Progress`, `Blocked`,
  `Blocked - In Progress`, `Done`), and set `Outcome` when it closes.
- Link every PR to its issue (`Closes #N` or `Refs #N`). Do not do unreported work.
- After each work run (implementation, tests, review pass), post a status
  comment on the issue or PR: what changed, checks run and results,
  commit/PR links, blockers, and the next action. Do not rely on chat history.

### Code review on a PR

When a PR receives code review (human or model):

1. Read the overall review and every inline comment before changing anything.
2. Make each fix in a **new commit**. Do not amend or force-push over reviewed
   commits; if a rebase is required, cite the new head in the replies.
3. Reply to each inline finding with the fix and the relevant commit hash.
4. Resolve that inline comment/thread.
5. After all findings are handled, post an overall reply to the review
   summarizing each finding's disposition and the commits.
6. Treat optional suggestions as required unless they are genuinely out of
   scope; state why and link a follow-up issue.

Do not push directly to the default branch. PR merges are performed only by a
human maintainer (agents never merge, per the human-only merges section above);
adoption and publication keep their separate gates.
