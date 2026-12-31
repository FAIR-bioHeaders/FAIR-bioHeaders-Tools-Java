/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The tests of {@link ParentLinksTest} on the shared engine, and what only its path can get wrong. */
class SharedEngineParentLinksTest extends ParentLinksTest {

    @Override
    BioHeaders reader() {
        return new BioHeaders(Options.builder().enableSharedEngine(true).build());
    }

    @Override
    String contractRule() {
        return "G2";
    }

    @Test
    void parentFilesAreReadFromDiskPlainOrGzipped(@TempDir Path dir) throws IOException {
        byte[] parent = Fixtures.fhrFasta(">seq1\nACGT\n");
        String truth = Fixtures.statedChecksum(parent);
        Path plain = Files.write(dir.resolve("parent.fhr.fasta"), parent);
        Path gzip = dir.resolve("parent.fhr.fasta.gz");
        Files.write(gzip, gzip(parent));
        Path child = Files.write(dir.resolve("child.fhgff3.gff3"), Fixtures.fhgff3LinkedTo(truth));
        for (Path file : new Path[] {plain, gzip}) {
            VerifyResult result = reader().verifyFile(child,
                ParentLinks.inMemory(Map.of(truth, ParentLinks.Parent.ofFile(file))));
            assertTrue(result.isValid(), result.errors().toString());
            assertEquals(ParentLinks.State.CHECKED_PASS, result.parentLinkVerdicts().get(0).state());
            assertEquals(truth, result.parentLinkVerdicts().get(0).recomputedChecksum());
        }
    }

    @Test
    void aRecordWhoseContractWasNotSelectedGetsNoLinkVerdicts() {
        byte[] file = Fixtures.fhrFasta(">seq1\nACGT\n");
        String truth = Fixtures.statedChecksum(file);
        byte[] child = new String(Fixtures.fhgff3LinkedTo(truth), StandardCharsets.UTF_8)
            .replaceFirst("fhgff3/v[0-9.]+", "fhgff3/v9.9.9").getBytes(StandardCharsets.UTF_8);
        for (BioHeaders each : new BioHeaders[] {new BioHeaders(Options.builder().enableSharedEngine(false).build()), reader()}) {
            VerifyResult result = each.verify(child, Kind.GFF3, ParentLinks.inMemory(
                Map.of(truth, new ParentLinks.Parent(Kind.FASTA, file))));
            assertEquals(VerifyResult.Status.UNSUPPORTED_VERSION, result.status(),
                result.issues().toString());
            assertTrue(result.parentLinkVerdicts().isEmpty(), result.parentLinkVerdicts().toString());
        }
    }

    /** {@code file} with its first {@code from} replaced, one byte a character. */
    private static byte[] with(byte[] file, String from, String to) {
        String text = new String(file, StandardCharsets.ISO_8859_1);
        assertTrue(text.contains(from), from);
        int at = text.indexOf(from);
        return (text.substring(0, at) + to + text.substring(at + from.length()))
            .getBytes(StandardCharsets.ISO_8859_1);
    }

    private static byte[] gzip(byte[] data) throws IOException {
        var out = new java.io.ByteArrayOutputStream();
        try (var gz = new java.util.zip.GZIPOutputStream(out)) {
            gz.write(data);
        }
        return out.toByteArray();
    }

    /** What {@code reader} says of the first link, or the exception it throws. */
    private static String outcome(BioHeaders reader, byte[] child, byte[] parent) {
        try {
            VerifyResult result = reader.verify(child, Kind.GFF3, (stated, type, index) -> index == 0
                ? Optional.of(new ParentLinks.Parent(Kind.FASTA, parent)) : Optional.empty());
            return result.isValid() + " " + result.parentLinkVerdicts().stream()
                .map(v -> v.state() + "=" + v.recomputedChecksum()).toList();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("not a readable headed FASTA file"), e.getMessage());
            return "refused";
        }
    }

    @Test
    void theSameParentsAreHashedAndRefusedAsByTheDefaultReader() throws IOException {
        byte[] good = Fixtures.fhrFasta(">seq1\nACGT\n");
        String stated = Fixtures.statedChecksum(good);
        String line = ";~checksum: " + stated;
        if (!new String(good, StandardCharsets.UTF_8).contains(line)) {
            line = ";~ checksum: " + stated;
        }
        String genome = "genome: ";
        Map<String, byte[]> refused = new LinkedHashMap<>();
        refused.put("no header", ">seq1\nACGT\n".getBytes(StandardCharsets.UTF_8));
        refused.put("empty", new byte[0]);
        refused.put("a header byte that is not UTF-8", with(good, genome, genome + "\u00ff"));
        refused.put("no checksum line", with(good, line + "\n", ""));
        refused.put("a checksum that is not canonical", with(good, stated, "!!!"));
        refused.put("two checksum lines", with(good, line, line + "\n" + line));
        refused.put("a late header line", with(good, "ACGT\n", "ACGT\n;~late: 1\n"));
        refused.put("a byte order mark", with(good, ";~", "\u00ef\u00bb\u00bf;~"));
        refused.put("gzip bytes given as decompressed", gzip(good));
        refused.put("an oversized header", with(good, genome, genome + "a".repeat(1_100_000)));
        Map<String, byte[]> hashed = new LinkedHashMap<>();
        hashed.put("unchanged", good);
        hashed.put("another sequence", with(good, "ACGT", "ACGA"));
        hashed.put("a long integer", with(good, genome, "x-long: " + "1".repeat(6000) + "\n;~ " + genome));
        hashed.put("more YAML nodes than the engine reads", with(good, genome,
            "x-many: [" + "1,".repeat(30_000) + "1]\n;~ " + genome));
        hashed.put("deeper YAML than the engine reads", with(good, genome,
            "x-deep: " + "[".repeat(200) + "]".repeat(200) + "\n;~ " + genome));
        hashed.put("YAML that does not parse", with(good, genome, genome + "["));

        byte[] child = Fixtures.fhgff3LinkedTo(stated);
        BioHeaders historical = new BioHeaders(Options.builder().enableSharedEngine(false).build());
        for (Map.Entry<String, byte[]> each : refused.entrySet()) {
            assertEquals("refused", outcome(historical, child, each.getValue()), each.getKey());
            assertEquals("refused", outcome(reader(), child, each.getValue()), each.getKey());
        }
        for (Map.Entry<String, byte[]> each : hashed.entrySet()) {
            String want = outcome(historical, child, each.getValue());
            assertFalse(want.equals("refused"), each.getKey());
            assertEquals(want, outcome(reader(), child, each.getValue()), each.getKey());
        }
    }

    @Test
    void parentsAreHashedByTheEngine() {
        // The engine's own label in the refusal: the default reader's would be R2.
        IllegalArgumentException e = org.junit.jupiter.api.Assertions.assertThrows(
            IllegalArgumentException.class, () -> reader().verify(
                Fixtures.fhgff3LinkedTo(Fixtures.ABSENT), Kind.GFF3, (stated, type, index) ->
                    Optional.of(new ParentLinks.Parent(Kind.FASTA, new byte[] {'>', 'a', '\n'}))));
        assertTrue(e.getMessage().contains("INPUT.no-header"), e.getMessage());
    }

    @Test
    void checksumOfFollowsTheOptOut() {
        ParentLinks.Parent parent = new ParentLinks.Parent(Kind.FASTA, new byte[] {'>', 'a', '\n'});
        assertTrue(refusal(parent).contains("INPUT.no-header"), refusal(parent));
        System.setProperty("org.fairbioheaders.sharedEngine", "0");
        try {
            assertFalse(refusal(parent).contains("INPUT.no-header"), refusal(parent));
        } finally {
            System.clearProperty("org.fairbioheaders.sharedEngine");
        }
    }

    private static String refusal(ParentLinks.Parent parent) {
        return org.junit.jupiter.api.Assertions.assertThrows(
            IllegalArgumentException.class, () -> ParentLinks.checksumOf(parent)).getMessage();
    }

    @Test
    void parentsAreNotConsultedForAChildThatCannotBeRead() {
        byte[] child = Fixtures.fhgff3LinkedTo(Fixtures.ABSENT);
        String stated = Fixtures.statedChecksum(child);
        Map<String, byte[]> children = Map.of(
            "a value R13 refuses", with(child, "derivedFrom:", "x-note: .nan\n#~ derivedFrom:"),
            "a checksum that is not canonical", with(child, stated, "!!!"),
            "no checksum line", with(child, "checksum: " + stated, "x-note: a"));
        for (Map.Entry<String, byte[]> each : children.entrySet()) {
            for (BioHeaders reader : new BioHeaders[] {new BioHeaders(Options.builder().enableSharedEngine(false).build()), reader()}) {
                VerifyResult result = reader.verify(each.getValue(), Kind.GFF3, (sum, type, index) -> {
                    throw new AssertionError("consulted for " + each.getKey());
                });
                assertEquals(VerifyResult.Status.INVALID, result.status(), each.getKey());
                assertTrue(result.parentLinkVerdicts().isEmpty(), each.getKey());
            }
        }
    }
}
