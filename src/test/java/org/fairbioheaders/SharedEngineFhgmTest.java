/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link FhgmModels} on the shared engine, beside the historical checker, on inputs no vector has. */
@Tag("draft")
class SharedEngineFhgmTest {

    private static final FhgmModels HISTORICAL =
        FhgmModels.open(Options.builder().enableDraft("FHGM").build());
    private static final FhgmModels ENGINE =
        FhgmModels.open(Options.builder().enableDraft("FHGM").enableSharedEngine(true).build());

    private static final byte[] PRIOR =
        Fixtures.fhgm(Fixtures.record("model-a", "1", "toy-a"), Fixtures.TOY_FEATURES);

    /** Everything a report says except wording. */
    private static String shape(FhgmModels.Report report) {
        return report.state() + " " + report.issues().stream().map(Issue::rule).findFirst().orElse("-")
            + " ids=" + report.modelIds() + " pointers=" + report.pointers()
            + " carrier=" + report.carrier().status() + " warnings=" + report.draftWarnings().size();
    }

    private static String same(String what, byte[] data, List<byte[]> predecessors) {
        String want = shape(HISTORICAL.check(data, predecessors));
        FhgmModels.Report got = ENGINE.check(data, predecessors);
        assertEquals(want, shape(got), () -> what + ": " + got.issues());
        return want;
    }

    private static byte[] gzip(byte[] data) throws IOException {
        var out = new java.io.ByteArrayOutputStream();
        try (var gz = new java.util.zip.GZIPOutputStream(out)) {
            gz.write(data);
        }
        return out.toByteArray();
    }

    @Test
    void aPredecessorThatIsNoValidFileIsB1WithItsOwnVerdict() throws IOException {
        byte[] stale = PRIOR.clone();
        stale[stale.length - 2] ^= 1;
        Map<String, byte[]> bad = new LinkedHashMap<>();
        bad.put("junk", "junk".getBytes(StandardCharsets.UTF_8));
        bad.put("empty", new byte[0]);
        bad.put("a FASTA file", Fixtures.fhrFasta(">seq1\nACGT\n"));
        bad.put("gzip bytes", gzip(PRIOR));
        bad.put("a stale checksum", stale);
        bad.put("YAML that does not parse", new String(PRIOR, StandardCharsets.UTF_8)
            .replaceFirst("#~ ", "#~ x: [\n#~ ").getBytes(StandardCharsets.UTF_8));
        byte[] duplicate = Fixtures.fhgm(Fixtures.record("model-a", "1", "toy-a")
            + Fixtures.record("model-a", "2", "toy-a"), Fixtures.TOY_FEATURES);
        for (Map.Entry<String, byte[]> each : bad.entrySet()) {
            String shape = same(each.getKey(), PRIOR, List.of(each.getValue()));
            assertTrue(shape.startsWith("REJECT B1 ids=[model-a]")
                && shape.contains("carrier=INVALID"), each.getKey() + ": " + shape);
            assertTrue(same(each.getKey(), duplicate, List.of(each.getValue()))
                .startsWith("REJECT K3"), "the file's own rejection comes first");
            assertTrue(same(each.getKey(), PRIOR, List.of(duplicate, each.getValue()))
                .startsWith("REJECT K3"), "so does an earlier predecessor's");
        }
    }

    @Test
    void onlyTheFirstUnresolvablePointerIsListed() {
        String pointed = Fixtures.withPointer(
                Fixtures.record("model-a", "2", "toy-a"), Fixtures.ABSENT, "model-a", "1")
            + Fixtures.withPointer(
                Fixtures.record("model-b", "2", "toy-b"), Fixtures.ABSENT, "model-b", "1");
        String shape = same("two pointers", Fixtures.fhgm(pointed, Fixtures.TOY_FEATURES), List.of());
        String pointers = shape.substring(shape.indexOf("pointers="), shape.indexOf(" carrier="));
        assertEquals(1, pointers.split("UNRESOLVABLE", -1).length - 1, shape);
    }

    @Test
    void gzipBytesAreNoCarrier() throws IOException {
        assertTrue(same("gzip bytes", gzip(PRIOR), List.of()).startsWith("REJECT -"));
    }

    @Test
    void aNullPredecessorIsACallerErrorOnBoth() {
        for (FhgmModels models : List.of(HISTORICAL, ENGINE)) {
            assertThrows(NullPointerException.class, () -> models.check(PRIOR, null));
            assertThrows(NullPointerException.class,
                () -> models.check(PRIOR, Arrays.asList((byte[]) null)));
        }
    }
}
