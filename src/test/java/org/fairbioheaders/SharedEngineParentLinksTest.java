/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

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
        try (var out = new java.util.zip.GZIPOutputStream(Files.newOutputStream(gzip))) {
            out.write(parent);
        }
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
        byte[] child = new String(Fixtures.fhgff3LinkedTo(truth), java.nio.charset.StandardCharsets.UTF_8)
            .replaceFirst("fhgff3/v[0-9.]+", "fhgff3/v9.9.9").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (BioHeaders each : new BioHeaders[] {new BioHeaders(Options.defaults()), reader()}) {
            VerifyResult result = each.verify(child, Kind.GFF3, ParentLinks.inMemory(
                Map.of(truth, new ParentLinks.Parent(Kind.FASTA, file))));
            assertEquals(VerifyResult.Status.UNSUPPORTED_VERSION, result.status(),
                result.issues().toString());
            assertTrue(result.parentLinkVerdicts().isEmpty(), result.parentLinkVerdicts().toString());
        }
    }
}
