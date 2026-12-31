/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.fairbioheaders.Fixtures;
import org.fairbioheaders.Options;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The CLI, driven in-process through {@link Main#run(String[], PrintStream)} - no subprocess, no
 * shell, nothing foreign in the test path. Covers the exit codes, the rule V7 opt-in as an operator
 * sees it, and the parent-link flags.
 */
class CliTest {

    /** Runs the CLI and returns {exitCode, stdout}. */
    private static Result run(String... args) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        int code = Main.run(args, out);
        out.flush();
        return new Result(code, bytes.toString(StandardCharsets.UTF_8));
    }

    private record Result(int code, String out) {
    }

    private static Path write(Path dir, String name, byte[] data) {
        try {
            Path file = dir.resolve(name);
            Files.write(file, data);
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] sharedFixture(String name) {
        try (var in = CliTest.class.getResourceAsStream("/shared-engine/" + name)) {
            if (in == null) {
                throw new IllegalStateException("missing test fixture " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void theSharedEngineFlagIsKeptAndTheEngineIsTheDefault(@TempDir Path dir) {
        byte[] valid = sharedFixture("fasta-lf.fhr.fasta");
        Path good = write(dir, "good.fhr.fasta", valid);
        Result opted = run("verify", "--shared-engine", good.toString());
        assertEquals(0, opted.code(), opted.out());
        assertTrue(opted.out().contains("checksum verified; metadata valid"), opted.out());
        assertTrue(opted.out().contains("Z1p/siczUlN/N+lDB5Kg6vFRrztGErgLw9H4MfVfZeU="), opted.out());
        assertFalse(opted.out().contains("[engine]"), opted.out());

        Result plain = run("verify", good.toString());
        assertEquals(0, plain.code(), plain.out());
        assertEquals(opted.out(), plain.out(), "the flag changes nothing");

        Path bad = write(dir, "bad.fhr.fasta", sharedFixture("mismatch.fhr.fasta"));
        Result mismatch = run("verify", "--shared-engine", bad.toString());
        assertEquals(1, mismatch.code(), mismatch.out());
        assertTrue(mismatch.out().contains("[R3] Checksum verification failed"), mismatch.out());

        // FASTA bytes in a file named .gfa: the engine reads the file as GFA and finds no header.
        Path gfa = write(dir, "genome.gfa", valid);
        Result notGfa = run("verify", "--shared-engine", gfa.toString());
        assertEquals(1, notGfa.code(), notGfa.out());
        assertTrue(notGfa.out().contains("[INPUT.no-header]"), notGfa.out());
        assertFalse(notGfa.out().contains("checksum verified"), notGfa.out());

        Result drafts = run("verify", "--shared-engine", "--experimental-drafts", good.toString());
        assertEquals(0, drafts.code(), drafts.out());

        System.setProperty(Options.SHARED_ENGINE_PROPERTY, "0");
        try {
            Result old = run("verify", good.toString());
            assertEquals(0, old.code(), old.out());
            assertTrue(old.out().contains("the historical Java reader is selected"), old.out());
            assertEquals(opted.out(), run("verify", "--shared-engine", good.toString()).out(), "the flag wins");
        } finally {
            System.clearProperty(Options.SHARED_ENGINE_PROPERTY);
        }

        Result help = run("--help");
        assertEquals(0, help.code(), help.out());
        assertTrue(help.out().contains("--shared-engine"), help.out());
    }

    @Test
    void equalSignsDoNotTurnAnOrdinaryParentPathIntoAChecksumArgument() {
        String plain = "./" + "x".repeat(41) + "==parent.fhr.fasta";
        assertEquals('=', plain.charAt(43));
        assertEquals('=', plain.charAt(44));
        Main.ParentSpec parsed = Main.parentSpec(plain);
        assertEquals(null, parsed.checksum());
        assertEquals(plain, parsed.file());
        String checksum = Fixtures.statedChecksum(Fixtures.fhrFasta(">seq1\nACGT\n"));
        String file = "folder/with=sign/parent.fhr.fasta";
        Main.ParentSpec explicit = Main.parentSpec(checksum + "=" + file);
        assertEquals(checksum, explicit.checksum());
        assertEquals(file, explicit.file());
    }

    @Test
    void anUnknownDraftNameIsAUsageErrorBeforeAnyLaneClaim(@TempDir Path dir) {
        Path file = write(dir, "valid.fhr.fasta", Fixtures.fhrFasta(">seq1\nACGT\n"));
        Result result = run("verify", "--draft", "FHTT", file.toString());
        assertEquals(2, result.code(), result.out());
        assertTrue(result.out().contains("unknown draft type FHTT"), result.out());
        assertFalse(result.out().contains("draft lane is ON"), result.out());
    }

    @Test
    void versionNamesTheReaderAndTheDrafts() {
        Result r = run("version");
        assertEquals(0, r.code());
        assertTrue(r.out().contains("fair-bioheaders-java 0.1.0-SNAPSHOT"), r.out());
        assertTrue(r.out().contains("(engine 0.11.0; drafts, opt-in and not released: "), r.out());
        assertTrue(r.out().contains("FHT"), r.out());
        assertTrue(r.out().contains("FHGM"), r.out());
        System.setProperty("org.fairbioheaders.sharedEngine", "0");
        try {
            r = run("version");
            assertTrue(r.out().contains("historical Java reader, contracts up to v0.6.0"), r.out());
        } finally {
            System.clearProperty("org.fairbioheaders.sharedEngine");
        }
    }

    @Test
    void usageIsTheFailureModeForNoCommandAndUnknownFlags() {
        assertEquals(2, run().code());
        assertEquals(0, run("help").code());
        assertEquals(0, run("--help").code());
        Result unknown = run("verify", "--nonsense", "x.fa");
        assertEquals(2, unknown.code());
        assertTrue(unknown.out().contains("unknown flag: --nonsense"), unknown.out());
        assertEquals(2, run("verify").code(), "verify needs a file");
        assertEquals(2, run("verify", "--parent").code());
        assertEquals(2, run("verify", "--draft").code());
    }

    @Test
    void verifyReportsAValidFileAndATamperedOne(@TempDir Path dir) {
        byte[] good = Fixtures.fhrFasta(">seq1\nACGT\n");
        Path file = write(dir, "good.fhr.fasta", good);
        Result ok = run("verify", file.toString());
        assertEquals(0, ok.code(), ok.out());
        assertTrue(ok.out().contains("checksum verified; metadata valid"), ok.out());

        byte[] tampered = Fixtures.utf8(good).replace("ACGT", "ACGG").getBytes(StandardCharsets.UTF_8);
        Result bad = run("verify", write(dir, "tampered.fhr.fasta", tampered).toString());
        assertEquals(1, bad.code());
        assertTrue(bad.out().contains("[R3]"), bad.out());

        Result missing = run("verify", dir.resolve("absent.fasta").toString());
        assertEquals(1, missing.code());
        assertTrue(missing.out().contains("cannot read file"), missing.out());
    }

    @Test
    void theDraftLaneIsOffUnlessAskedAndOnWhenAsked(@TempDir Path dir) {
        byte[] fht = Fixtures.fhtFasta(">tx1\nAUGG\n");
        Path file = write(dir, "transcripts.fht.fasta", fht);

        Result closed = run("verify", file.toString());
        assertEquals(1, closed.code(), closed.out());
        assertFalse(closed.out().contains("V7"), closed.out());
        assertTrue(closed.out().contains("[V5]"),
            "the draft citation must still be read as FHR by rule V5: " + closed.out());

        Result open = run("verify", "--experimental-drafts", file.toString());
        assertEquals(0, open.code(), open.out());
        assertTrue(open.out().contains("rule V7 draft lane is ON"), open.out());
        assertTrue(open.out().contains("[V7]"), open.out());
        assertTrue(open.out().contains("4ddda69cbcbb3920a06ab657173c0198672cd7bf"), open.out());
        assertTrue(open.out().contains("b62c4e227042e162b43d2c461cfe6c3ece3806636ca88a4cf9b0b2f902fb1fc3"),
            open.out());
        assertTrue(open.out().contains("not a released schema"), open.out());
        assertTrue(open.out().contains("checksum verified; metadata valid"), open.out());

        Result named = run("verify", "--draft", "FHT", file.toString());
        assertEquals(0, named.code(), named.out());
        assertTrue(named.out().contains("[V7]"), named.out());
    }

    @Test
    void parentLinksAreOnlyConsultedWhenAParentIsGiven(@TempDir Path dir) {
        byte[] parent = Fixtures.fhrFasta(">seq1\nACGT\n");
        String truth = Fixtures.statedChecksum(parent);
        Path parentFile = write(dir, "parent.fhr.fasta", parent);
        Path childFile = write(dir, "child.fhgff3.gff3", Fixtures.fhgff3LinkedTo(truth));

        Result withoutParent = run("verify", childFile.toString());
        assertEquals(0, withoutParent.code(), withoutParent.out());
        assertFalse(withoutParent.out().contains("parent link"),
            "no --parent means no link verdicts at all: " + withoutParent.out());

        // A candidate parent that satisfies the link: CHECKED_PASS, and nothing is claimed about
        // the second link, whose parent was not supplied.
        Result passing = run("verify", "--parent", parentFile.toString(), childFile.toString());
        assertEquals(0, passing.code(), passing.out());
        assertTrue(passing.out().contains("parent link 0 (annotates FHR) CHECKED_PASS"), passing.out());
        assertTrue(passing.out().contains("parent link 1 (filteredFrom FHR) UNCHECKED"), passing.out());

        // Naming the parent of a link explicitly is what turns a stale claim into a rejection: the
        // child states a value the supplied file does not produce, so the verdict is CHECKED_FAIL
        // and the record is invalid (C3 is a rejection, not a note).
        String stale = "B".repeat(42) + "A="; // canonical R4 shape, deliberately wrong identity
        Path staleChild = write(dir, "stale.fhgff3.gff3", Fixtures.fhgff3LinkedTo(stale));
        Result failing = run("verify", "--parent", stale + "=" + parentFile, staleChild.toString());
        assertEquals(1, failing.code(), failing.out());
        assertTrue(failing.out().contains("parent link 0 (annotates FHR) CHECKED_FAIL"), failing.out());
        assertTrue(failing.out().contains("[" + "C3" + "]"), failing.out());

        // A candidate that satisfies no link changes nothing.
        byte[] unrelated = Fixtures.fhrFasta(">seq9\nTTTT\n");
        write(dir, "unrelated.fhr.fasta", unrelated);
        Result candidateOnly = run("verify", "--parent", dir.resolve("unrelated.fhr.fasta").toString(),
            staleChild.toString());
        assertEquals(0, candidateOnly.code(), candidateOnly.out());
        assertTrue(candidateOnly.out().contains("UNCHECKED"), candidateOnly.out());
        assertFalse(candidateOnly.out().contains("CHECKED_PASS"), candidateOnly.out());
    }

    @Test
    void untrustedTextIsPrintedWithControlsEscaped(@TempDir Path dir) {
        Path file = write(dir, "evil\u001b[2J.fasta",
            Fixtures.fhrFasta(">c\nA\n", "relatedLink:", "- \"javascript:\\e]0;x\\a\""));
        Result r = run("verify", file.toString());
        assertFalse(r.out().chars().anyMatch(c -> c == 0x1B || c == 0x07), r.out());
        assertTrue(r.out().contains("evil\\x1B[2J.fasta"), r.out());
        assertTrue(r.out().contains("\\x1b]0;x\\x07"), r.out()); // the engine's own escapes
    }

    @Test
    void anUnsupportedExtensionIsACleanError(@TempDir Path dir) {
        Path file = write(dir, "genome.txt", Fixtures.fhrFasta(">c\nA\n"));
        Result r = run("verify", file.toString());
        assertEquals(1, r.code());
        assertTrue(r.out().contains("cannot read file: unsupported file extension"), r.out());
    }

    @Test
    void aMissingParentIsAUsageErrorNotAStackTrace(@TempDir Path dir) {
        Path file = write(dir, "child.fasta", Fixtures.fhrFasta(">c\nA\n"));
        Result r = run("verify", "--parent", dir.resolve("absent.fasta").toString(), file.toString());
        assertEquals(2, r.code());
        assertTrue(r.out().contains("cannot use --parent"), r.out());
    }

    @Test
    void printableLeavesOrdinaryTextAlone() {
        assertEquals("plain ACGT \u00e9", Main.printable("plain ACGT \u00e9"));
        assertEquals("a\\x0Db\\x0Ac\\u202Ed", Main.printable("a\rb\nc\u202Ed"));
    }
}
