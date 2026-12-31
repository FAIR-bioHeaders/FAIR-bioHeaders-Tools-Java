# Capabilities

What this library can do, by header type. `yes` means a named test or vector set
covers it; anything not marked `yes` is not claimed. Rule names are those of the
[specification](https://github.com/FAIR-bioHeaders/FAIR-bioHeaders-Specification/tree/main/docs).

## Operations

| operation | FHR | FHP | FHGFF3 | FHT |
| --- | --- | --- | --- | --- |
| read, checksum-verify and validate | FASTA, GFA | FASTA | GFF3 | FASTA |
| gzip and bgzip input | yes | yes | yes | yes |
| parent links (`derivedFrom` checksums) | yes, for parent files the caller supplies | yes | yes | yes |
| write, combine, strip, convert, index | no | no | no | no |
| HTML microdata, JSON-LD, standalone metadata files | no | no | no | no |
| GFF3 feature lines | n/a | n/a | no: use gff3-validator | n/a |

A header in the wrong container is an `R17` error. A parent that was not supplied is
`UNCHECKED`, never verified; there is no lineage walk or accession check.

## Schema versions

| type | versions | evidence |
| --- | --- | --- |
| FHR | 1, 2.0, 2.1, 3.0 | 98 vectors of specification v0.6.0 in FASTA and 56 in GFA, and those of v1.0.0 |
| FHP | 1.0, 1.1, 1.2, 2.0 | 36 vectors of v0.6.0, and those of v1.0.0 |
| FHGFF3 | 1.0, 1.1, 1.2, 2.0 | 38 vectors of v0.6.0, and those of v1.0.0 |
| FHT | 1.0 | `SelectionTest`; the shared suite has no FHT vectors |

These are the versions in the engine named in [DEPENDENCIES.md](DEPENDENCIES.md). A
release it does not have is `UNSUPPORTED_VERSION` (rule V4).

## Drafts (rule V7, opt-in)

Drafts are off by default. With one on (`Options.builder().enableDraft("FHT")`,
`--draft FHT`), every record read against it carries a `V7` warning naming the commit
and SHA-256 of the contract. Reading a draft is not support for it.

- **FHT draft.** For records that cite the development schema on FHT-Specification's
  `main`. The 82 vectors of its suite run in the draft job.
- **FHGM draft.** Gene-model records inside an FHGFF3 header, under `x-fhgm-models`.
  `FhgmModels` applies rules K1 to K6 and first refuses a file whose own header or
  checksum fails (B1). It knows only the earlier versions the caller supplies. The 62
  vectors of its suite run in the draft job; the suite's `gff3` layer and its separate
  `base_matrix.json` do not. Whether a K4 `pass` should be given at all is
  [open upstream](https://github.com/FAIR-bioHeaders/FHGM-Specification/issues/22).
