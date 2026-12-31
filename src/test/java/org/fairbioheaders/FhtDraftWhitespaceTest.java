/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The FHT draft's patterns are ECMA-262 regular expressions, whose white space is neither Java's
 * nor Python's (FAIR-bioHeaders-Tools-Java#16).
 */
@Tag("draft")
class FhtDraftWhitespaceTest {

    private static boolean accepted(String line) {
        VerifyResult result = new BioHeaders(Options.builder().enableDraft("FHT").build())
            .verify(Fixtures.fhtFasta(">t\nA\n", line), Kind.FASTA);
        assertEquals(!result.isValid(), result.hasRule("SCHEMA.fht"), result.issues().toString());
        assertTrue(result.hasRule("V7"), result.issues().toString());
        return result.isValid();
    }

    private static boolean doi(String escaped) {
        return accepted("scholarlyArticle: \"" + escaped + "\"");
    }

    @Test
    void aDoiTakesNoEcmaWhiteSpace() {
        assertTrue(doi("10.1234/abc"));
        for (String space : new String[] {" ", "\\u00a0", "\\u202f", "\\ufeff", "\\n"}) {
            assertTrue(!doi("10.1234/abc" + space), space);
        }
    }

    @Test
    void whatEcmaDoesNotCallWhiteSpaceStaysLegal() {
        assertTrue(doi("10.1234/ab\\u0085cd"), "next line");
        assertTrue(doi("10.1234/ab\\u200dcd"), "zero-width joiner");
    }

    @Test
    void aRunAccessionEndsWhereItsPatternEnds() {
        assertTrue(accepted("sequencingRuns: [SRR12345]"));
        assertTrue(!accepted("sequencingRuns: [SRR12345x]"));
    }
}
