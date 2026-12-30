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
        FhgmModels.open(Options.builder().enableDraft("FHGM").enableSharedEngine(false).build());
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
        for (FhgmModels models : List.of(HISTORICAL, ENGINE)) {
            assertTrue(models.check(gzip(PRIOR), List.of()).carrier().hasRule("G1"));
        }
    }

    @Test
    void aLongIntegerInAPredecessorIsNoReasonToRefuseIt() {
        byte[] prior = Fixtures.fhgm(Fixtures.record("model-a", "1", "toy-a")
            + "x-long: " + "1".repeat(6000) + "\n", Fixtures.TOY_FEATURES);
        assertTrue(same("a long integer", PRIOR, List.of(prior)).startsWith("PASS"));
        assertTrue(same("in the file itself", prior, List.of()).startsWith("PASS"));
    }

    @Test
    void aBadPredecessorComesBeforeAnUnresolvedPointer() {
        byte[] data = Fixtures.fhgm(Fixtures.withPointer(Fixtures.record("model-a", "2", "toy-a"),
            Fixtures.ABSENT, "model-a", "1"), Fixtures.TOY_FEATURES);
        byte[] junk = "junk".getBytes(StandardCharsets.UTF_8);
        assertTrue(same("no history", data, List.of()).startsWith("REJECT K6"));
        // Wording only the engine has: every other line here passes if the engine is bypassed.
        String reason = ENGINE.check(data, List.of()).issues().get(0).message();
        assertTrue(reason.startsWith("Model '"), reason);
        assertTrue(same("bad history", data, List.of(junk)).startsWith("REJECT B1"));
        assertTrue(same("good then bad", data, List.of(PRIOR, junk)).startsWith("REJECT B1"));
    }

    @Test
    void theFhgmOptionChangesNoPlainVerdict() {
        for (byte[] file : List.of(PRIOR, "junk".getBytes(StandardCharsets.UTF_8))) {
            for (boolean engine : new boolean[] {false, true}) {
                VerifyResult off = new BioHeaders(Options.builder().enableSharedEngine(engine).build())
                    .verify(file, Kind.GFF3);
                VerifyResult on = new BioHeaders(Options.builder().enableDraft("FHGM")
                    .enableSharedEngine(engine).build()).verify(file, Kind.GFF3);
                assertEquals(off.status(), on.status());
                assertEquals(off.issues().toString(), on.issues().toString());
            }
        }
    }

    @Test
    void modelChecksReuseOneEngineAndDropABrokenOne() {
        EnginePool.clear();
        assertEquals(FhgmModels.State.PASS, ENGINE.check(PRIOR, List.of(PRIOR)).state());
        assertEquals(1, EnginePool.idle(""));
        VerifyResult carrier = new BioHeaders().verify(PRIOR, Kind.GFF3);
        try (EnginePool.Lease lease = EnginePool.borrow("")) {
            lease.engine().close(); // the handle is no longer valid
            lease.keep();
        }
        assertEquals(1, EnginePool.idle(""));
        FhgmModels.Report broken =
            SharedEngine.models(PRIOR, List.of(), "x-fhgm-models", carrier, List.of());
        assertEquals("engine", broken.issues().get(0).rule());
        assertEquals(0, EnginePool.idle(""));
        assertEquals(FhgmModels.State.PASS, ENGINE.check(PRIOR, List.of(PRIOR)).state());
    }

    @Test
    void aNullPredecessorIsACallerErrorOnBoth() {
        for (FhgmModels models : List.of(HISTORICAL, ENGINE)) {
            assertThrows(NullPointerException.class, () -> models.check(PRIOR, null));
            assertThrows(NullPointerException.class,
                () -> models.check(PRIOR, Arrays.asList((byte[]) null)));
            byte[] duplicate = Fixtures.fhgm(Fixtures.record("model-a", "1", "toy-a")
                + Fixtures.record("model-a", "2", "toy-a"), Fixtures.TOY_FEATURES);
            assertEquals("K3", models.check(duplicate, Arrays.asList((byte[]) null))
                .issues().get(0).rule(), "the file's own rejection comes first");
        }
    }
}
