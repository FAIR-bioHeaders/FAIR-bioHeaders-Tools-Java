/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * SCHEMA-VERSIONS.md rules V1 to V8 through the reader: which release's schema a record is read
 * against, seen from the verdict and from the warnings that name it.
 */
class SelectionTest {

    private static final String RAW = "https://raw.githubusercontent.com/FAIR-bioHeaders/";
    private static final String MAIN_FHR = RAW + "FAIR-bioHeaders-Specification/main/fhr.json";
    private static final String MAIN_FHR_OLD = RAW + "FHR-Specification/main/fhr.json";
    private static final String W3ID = "https://w3id.org/fair-bioheaders/";
    private static final BioHeaders READER = new BioHeaders(Options.defaults());

    /** An otherwise valid FHR record that cites {@code schema} and states {@code version} (YAML). */
    private static VerifyResult fhr(String schema, String version) {
        String[] lines = Fixtures.utf8(Fixtures.fhrFasta("")).split("\n");
        StringBuilder yaml = new StringBuilder();
        for (String line : lines) {
            String text = line.substring(3);
            if (text.startsWith("schema: ")) {
                text = "schema: " + schema;
            } else if (text.startsWith("schemaVersion: ")) {
                text = "schemaVersion: " + version;
            }
            if (!text.startsWith("checksum: ")) {
                yaml.append(text).append('\n');
            }
        }
        return READER.verify(Fixtures.sealedFasta(yaml.toString(), ">c\nA\n"), Kind.FASTA);
    }

    private static String warning(VerifyResult result, String rule) {
        return result.warnings().stream().filter(i -> i.rule().equals(rule)).findFirst()
            .orElseThrow(() -> new AssertionError("no " + rule + ": " + result.issues())).message();
    }

    @Test
    void v1RawMainIsTheCurrentReleaseUnderBothRepositoryNames() {
        for (String main : new String[] {MAIN_FHR, MAIN_FHR_OLD}) {
            VerifyResult result = fhr(main, "'2.1'");
            assertTrue(result.isValid(), result.issues().toString());
            // V8: main is a later major version, so the record is read as the last FHR 2.1 release.
            assertTrue(warning(result, "V8").contains("read as FHR 2.1 (v0.8.0)"),
                result.issues().toString());
        }
        assertTrue(fhr(RAW + "FAIR-bioHeaders-Specification/main/fhp.json", "'2.1'").hasRule("P1"));
    }

    @Test
    void v2AndV3SelectTheReleaseTheUrlNames() {
        for (String form : new String[] {RAW + "FAIR-bioHeaders-Specification/%s/fhr.json",
                RAW + "FHR-Specification/%s/fhr.json", W3ID + "fhr/%s", W3ID + "fhr/%s/"}) {
            // v0.4.0 is FHR 2.0 and does not know 2.1; v0.6.0 is FHR 2.1.
            assertTrue(fhr(form.formatted("v0.4.0"), "'2.0'").isValid(), form);
            assertTrue(fhr(form.formatted("v0.4.0"), "'2.1'").hasRule("SCHEMA.fhr"), form);
            assertTrue(fhr(form.formatted("v0.6.0"), "'2.1'").isValid(), form);
        }
        assertTrue(fhr(W3ID + "fhp/v0.5.0/", "'2.1'").hasRule("P1"), "read as FHP");
    }

    @Test
    void theReleasedFhtContractNeedsNoDraftLane() {
        // The shared suite has no FHT vectors, so this is the evidence for FHT 1.0.
        for (String schema : new String[] {W3ID + "fht/v0.7.0", W3ID + "fht/v1.0.0",
                RAW + "FAIR-bioHeaders-Specification/v0.8.0/fht.json"}) {
            byte[] file = Fixtures.releasedFht(schema, ">t\nAUGG\n");
            VerifyResult result = READER.verify(file, Kind.FASTA);
            assertTrue(result.isValid(), schema + ": " + result.issues());
            assertFalse(result.hasRule("V7"), "a release is no draft");
            assertTrue(READER.verify(Fixtures.releasedFht(schema, ">t\nAUGG\n", "relatedLink: 7"),
                Kind.FASTA).hasRule("SCHEMA.fht"), schema);
        }
        assertEquals(VerifyResult.Status.UNSUPPORTED_VERSION, READER.verify(
            Fixtures.releasedFht(W3ID + "fht/v0.6.0", ">t\nA\n"), Kind.FASTA).status());
    }

    @Test
    void oneReaderKeepsReleasesApartInEitherOrder() {
        for (boolean oldFirst : new boolean[] {true, false}) {
            for (int i = 0; i < 4; i++) {
                boolean old = i % 2 == 0 == oldFirst;
                assertEquals(!old, fhr(W3ID + "fhr/" + (old ? "v0.4.0" : "v0.6.0"), "'2.1'").isValid());
            }
        }
    }

    @Test
    void v4AnUnknownReleaseBranchOrMissingTypeIsUnsupported() {
        for (String schema : new String[] {W3ID + "fhr/v0.0.0",
                RAW + "FAIR-bioHeaders-Specification/my-branch/fhr.json",
                RAW + "FAIR-bioHeaders-Specification/v0.3.1/fhp.json"}) { // v0.3.1 had no FHP
            VerifyResult result = fhr(schema, "'2.1'");
            assertEquals(VerifyResult.Status.UNSUPPORTED_VERSION, result.status(), schema);
            String message = result.errors().stream().filter(i -> i.rule().equals("V4")).findFirst()
                .orElseThrow().message();
            assertTrue(message.contains("unsupported schema version") && message.contains("main (v"),
                message);
        }
    }

    @Test
    void v5AnyOtherValueIsReadAsFhrAndOnlyANearMissIsNamed() {
        VerifyResult other = fhr("https://example.org/profile.json", "'2.1'");
        assertTrue(other.isValid(), other.issues().toString());
        assertFalse(other.hasRule("V5"), "a third party's URL is no near miss");
        assertTrue(fhr("https://example.org/profile.json", "'2.0'").warnings().stream()
            .anyMatch(i -> i.message().contains("read as FHR 2.0")));

        VerifyResult near = fhr(W3ID + "fht/v9.9", "'2.1'");
        assertTrue(warning(near, "V5").contains("read as FHR, not FHT"), near.issues().toString());
    }

    @Test
    void v6TheNumberOneOnRawMainIsFhr1() {
        for (String main : new String[] {MAIN_FHR, MAIN_FHR_OLD}) {
            for (String one : new String[] {"1", "1.0"}) {
                assertTrue(warning(fhr(main, one), "V6").contains("read as FHR 1 (v0.3.1)"), one);
            }
            for (String notOne : new String[] {"'1'", "true"}) {
                assertFalse(fhr(main, notOne).hasRule("V6"), notOne);
            }
        }
    }
}
