# Status

The library reads, checksum-verifies and schema-validates FAIR-bioHeaders headers
in FASTA, GFA and GFF3 files. Every rule is applied by the shared Rust engine; this
library opens files, removes gzip, checks parent links and gives the verdict a Java
shape. [CAPABILITY-MATRIX.md](CAPABILITY-MATRIX.md) says what is and is not covered,
and [NATIVE-ACCEPTANCE.md](NATIVE-ACCEPTANCE.md) how to run the tests.

It is unreleased: version `0.1.0-SNAPSHOT`, not on Maven Central.

## Test results

Measured on 2026-12-31 with JDK 21.0 on Linux x86-64; no failures or skips.
**705 measured in total** (402 + 303): the released job and the draft job.

| suite | vectors | passed |
| --- | --- | --- |
| specification v1.0.0, file vectors | 409 | 409 |
| specification v0.6.0, file vectors | 228 | 228 |
| specification v0.6.0, microdata and JSON-LD | 63 | not run: no such binding here |
| reader-policy corpus | 64 | 64 |
| FHT draft suite, commit `86438f21` | 82 | 82 |
| FHGM draft suite, commit `06176262` | 62 | 62 |

A vector passes when a valid file is `VALID` with the manifest's checksum, metadata
and warnings, or an invalid one fails with the rule the manifest names. Each file
vector must also read the same as a stream and from memory.

In v0.6.0, 69 file vectors use parent checksums that rule R4 later refused. 30 of them were
valid: each must now be refused, and its canonical counterpart must be valid. The
other 39 run on their canonical counterparts, so they still test their own rule.

The FHT and FHGM results are of unreleased drafts (rule V7). They are no claim of
support and are never added to the released counts.

## Speed

One small FASTA file, JDK 21.0, 8 processors, one run: the first call takes about
0.9 s, later calls a median of 7 ms. Large files are read at about 80 MB/s and memory
use does not grow with the file.

## Not verified

- Windows, and JDKs other than 17 and 21.
- FHT in GFA, and any draft revision other than those the engine carries.

## The old Java reader

Until 2026-12-31 this repository had its own reader, schema copies and tests that
pinned its behaviour. They were removed once the engine gave the same verdict on every
shared vector. The [old status page](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Tools-Java/blob/1e93f392/docs/STATUS.md) keeps that record.

Code written against the snapshot needs these changes:

- `SchemaBundle`, `SchemaSelection` and the constructors that took a `SchemaBundle` are gone.
- `Options.enableSharedEngine`, `sharedEngineEnabled`, the `SHARED_ENGINE_*` constants, their
  settings and `verify --shared-engine` are gone; there is one reader.
- `FhType` is an enum of the four released types, FHT included, in that order;
  `of`, `releasedTypes`, `fileKey`, `status`, `transport` and `isDraft` are gone.

Nothing here reports that a draft repository has moved past `DraftPins`; re-pinning is
a deliberate change made with an engine update.
