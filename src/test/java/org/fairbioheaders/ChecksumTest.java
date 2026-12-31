/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

/**
 * The checksum (FORMAT.md R4). The two anchor values were computed on 2026-11-14 with Python's
 * {@code hashlib.new("sha512_256")}, the primitive the reference toolkit uses.
 */
class ChecksumTest {

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void theTestsOwnReferenceIsSha512_256() {
        assertEquals("UwSOJoGUHvmbLim3a0x9q+TC0MY0/G1G4OLxMQfnryM=",
            Fixtures.referenceChecksum(utf8("abc"), "none"));
        assertEquals("xnK40e9W7Sirh8NiLFEUBpvdOte4+XN0mNDAHs7wlno=",
            Fixtures.referenceChecksum(new byte[0], "none"));
    }

    @Test
    void theReaderComputesTheReferenceValue() {
        byte[] file = Fixtures.fhrFasta(">c\r\nACGT\rAC\n");
        assertEquals(Fixtures.referenceChecksum(file, ";~ checksum:"),
            new BioHeaders(Options.defaults()).verify(file, Kind.FASTA).computedChecksum());
    }

    @Test
    void onlyTheCanonicalSpellingOfAValueIsAChecksum() {
        // The character before "=" carries four bits, so it is one of AEIMQUYcgkosw048.
        byte[] file = Fixtures.fhrFasta(">c\nACGT\n");
        String stated = Fixtures.statedChecksum(file);
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        char next = alphabet.charAt(alphabet.indexOf(stated.charAt(42)) + 1);
        String respelled = stated.substring(0, 42) + next + "=";
        assertEquals(java.util.HexFormat.of().formatHex(java.util.Base64.getDecoder().decode(stated)),
            java.util.HexFormat.of().formatHex(java.util.Base64.getDecoder().decode(respelled)),
            "the same 32 bytes");
        VerifyResult result = new BioHeaders(Options.defaults())
            .verify(utf8(Fixtures.utf8(file).replace(stated, respelled)), Kind.FASTA);
        assertFalse(result.isValid());
        assertTrue(result.hasRule("R5"), result.issues().toString());
    }
}
