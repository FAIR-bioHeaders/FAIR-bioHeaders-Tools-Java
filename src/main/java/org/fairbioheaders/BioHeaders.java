/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Entry point for reading, checksum-verifying and schema-validating FAIR-bioHeaders headers
 * ({@link FhType}) in FASTA, GFA and GFF3 files.
 *
 * <p>Verification runs on the shared FAIR-bioHeaders Rust engine ({@link SharedEngine}): the
 * checksum, the header's YAML, the choice of schema and every rule are the engine's. This library
 * opens files, removes gzip and gives the verdict a Java shape. It does not write, combine, strip
 * or convert headers, and it does not validate GFF3 feature lines.
 *
 * <p>{@code new BioHeaders()} reads released contracts only, unless the environment opts in to a
 * draft ({@link Options}); every record read against a draft carries a {@code V7} warning.
 */
public final class BioHeaders {

    private final Options options;

    /** The released-contract reader; the environment may opt in to the rule V7 draft lane. */
    public BioHeaders() {
        this(Options.fromEnvironment());
    }

    /** A reader configured by {@code options}; released contracts unless the lane is opted in. */
    public BioHeaders(Options options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    /** The version of the shared engine this library is built for and tested with. */
    public static String engineVersion() {
        return SharedEngine.ENGINE_VERSION;
    }

    /** The configuration this reader was built with. */
    public Options options() {
        return options;
    }

    /** The released header types this reader can select. A draft is not listed. */
    public List<FhType> readableTypes() {
        return List.of(FhType.values());
    }

    /** The drafts {@link Options.Builder#enableDraft(String)} accepts, whether or not one is on. */
    public List<String> declaredDraftTypes() {
        return SharedEngine.DRAFTS;
    }

    /**
     * Verify a file on disk; the container is inferred from the file name ({@link #kindFor}).
     *
     * <p>The file is read once, as a stream: gzip and bgzip input is decompressed on the fly, the
     * header block is held (at most 1 MiB and 10 000 lines) and every other byte goes through the
     * SHA-512/256 digest and is dropped, so memory use does not grow with the file. Corrupt or
     * truncated gzip input is an {@code R1} error in the result, not an exception.
     *
     * @throws IOException when the file cannot be read
     * @throws IllegalArgumentException when the file name has no FASTA, GFA or GFF3 extension
     */
    public VerifyResult verifyFile(Path file) throws IOException {
        return verifyFile(file, null);
    }

    /**
     * Verify a file on disk and, when the caller supplies parent files, its {@code derivedFrom}
     * links too. {@code null} is exactly {@link #verifyFile(Path)}.
     *
     * @throws IllegalStateException when the engine itself failed on a parent file, which says
     *     nothing of either file
     */
    public VerifyResult verifyFile(Path file, ParentLinks.ParentSource parents) throws IOException {
        Kind kind = kindFor(file.getFileName().toString());
        VerifyResult rejection = SharedEngine.preflight(kind, options);
        if (rejection != null) {
            return rejection;
        }
        try (InputStream in = openForEngine(file)) {
            return SharedEngine.verify(in, kind, parents, options);
        } catch (Gunzip.FormatException e) {
            return new VerifyResult(VerifyResult.Status.INVALID, null, null, null,
                List.of(Issue.error("R1", "invalid gzip input: " + e.getMessage())));
        }
    }

    /** A file's bytes as a stream, decompressed when they are gzip (R1: compression is transport). */
    static InputStream open(Path file) throws IOException {
        InputStream raw = Files.newInputStream(file);
        try {
            return Gunzip.maybeDecompress(new BufferedInputStream(raw, 1 << 16));
        } catch (IOException | RuntimeException e) {
            raw.close();
            throw e;
        }
    }

    /**
     * {@link #open} for the shared engine, which itself removes one gzip layer. Compression is
     * one layer of transport (R1), so a file still gzip after {@link #open} removed a layer goes
     * to the engine as it is on disk: the engine removes that layer and judges what is inside.
     */
    static InputStream openForEngine(Path file) throws IOException {
        InputStream in = new BufferedInputStream(open(file), 1 << 16);
        try {
            if (!Gunzip.startsWithMagic(in)) {
                return in;
            }
        } catch (IOException | RuntimeException e) {
            in.close();
            throw e;
        }
        in.close();
        return Files.newInputStream(file);
    }

    /** Verify already-read (decompressed) bytes of a given container. */
    public VerifyResult verify(byte[] data, Kind kind) {
        return verify(data, kind, null);
    }

    /**
     * Verify bytes and, where the caller hands over the parent files, check the record's
     * {@code derivedFrom} links too (see {@link ParentLinks}).
     *
     * <p>Passing {@code null} is exactly {@link #verify(byte[], Kind)}. With a source, each link
     * whose recomputed parent checksum differs becomes an ERROR under the label
     * {@value ParentLinks#RULE}; a link whose parent was not supplied stays a warning-free
     * {@code UNCHECKED} verdict and changes no verdict, because an absent parent is not evidence
     * about the child. The distinction - and the requirement that a failing link be reported
     * rather than passed - is the SCHEMA/FORMAT position the FHT development suite states as its
     * rule C3.
     */
    public VerifyResult verify(byte[] data, Kind kind, ParentLinks.ParentSource parents) {
        return SharedEngine.verify(data, kind, parents, options);
    }

    /**
     * Sequence file extensions and their containers, as the reference toolkit names them
     * ({@code bioheaders.cli.FORMATS}). One trailing {@code .gz} or {@code .bgz} is transport
     * and is ignored first.
     */
    private static final Map<String, Kind> EXTENSIONS = Map.ofEntries(
        Map.entry(".fa", Kind.FASTA), Map.entry(".fasta", Kind.FASTA), Map.entry(".fas", Kind.FASTA),
        Map.entry(".fna", Kind.FASTA), Map.entry(".faa", Kind.FASTA), Map.entry(".ffn", Kind.FASTA),
        Map.entry(".frn", Kind.FASTA), Map.entry(".fsa", Kind.FASTA), Map.entry(".mpfa", Kind.FASTA),
        Map.entry(".gfa", Kind.GFA),
        Map.entry(".gff3", Kind.GFF3), Map.entry(".gff", Kind.GFF3));

    /**
     * Infer the container from a file name, as the reference toolkit does: drop one trailing
     * {@code .gz} or {@code .bgz}, then read the last extension (case-insensitively).
     *
     * @throws IllegalArgumentException for a name with no FASTA, GFA or GFF3 extension
     */
    public static Kind kindFor(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String compressed : new String[] {".gz", ".bgz"}) {
            if (lower.endsWith(compressed)) {
                lower = lower.substring(0, lower.length() - compressed.length());
                break;
            }
        }
        int dot = lower.lastIndexOf('.');
        Kind kind = dot <= 0 ? null : EXTENSIONS.get(lower.substring(dot));
        if (kind == null) {
            throw new IllegalArgumentException("unsupported file extension: " + name
                + " (expected a FASTA .fa/.fasta/.fas/.fna/.faa/.ffn/.frn/.fsa/.mpfa, GFA .gfa or"
                + " GFF3 .gff3/.gff name, optionally with .gz or .bgz)");
        }
        return kind;
    }

    /** Largest decompressed input {@link #readAll} will hold in memory. */
    public static final long MAX_IN_MEMORY_BYTES = 1L << 30;

    /**
     * Read a whole file into memory, inflating gzip (including multi-member/bgzip streams)
     * transparently: compression is transport, so the checksum covers the decompressed bytes
     * (R1). For in-memory use only; it refuses input that decompresses past
     * {@link #MAX_IN_MEMORY_BYTES}. {@link #verifyFile} does not use it: it streams.
     */
    public static byte[] readAll(Path file) throws IOException {
        try (InputStream in = open(file)) {
            return Gunzip.readBounded(in, MAX_IN_MEMORY_BYTES);
        }
    }

    static byte[] inflateIfNeeded(byte[] raw) throws IOException {
        return Gunzip.isGzip(raw) ? Gunzip.decompress(raw, MAX_IN_MEMORY_BYTES) : raw;
    }
}
