/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import tools.jackson.databind.JsonNode;

/**
 * The header's YAML through the reader (FORMAT.md R8, R12, R13). The expectation of every plain
 * scalar was produced on 2026-11-14 by {@code bioheaders.portable_plain_tag()} of the released
 * fair-bioheaders 0.11.0 Python package; {@code R12} means YAML 1.1 and 1.2 read the value
 * differently, or it is a leading-zero integer, which makes the record invalid.
 */
class HeaderYamlTest {

    private static final String TABLE = """
        R12: 010 00 -010 +010 1_000 1:30 1:30:00 yes Yes NO no on Off OFF y Y n N
        R12: 1e3 1.5e3 0o17 0b101 0755 2:3:4 12:34:56.78 1.0e999 =
        R13: .inf .Inf -.inf .nan .NAN 1.0e+999
        int: 0 10 -1 0x1F
        bool: true True TRUE false FALSE
        float: 1.5e+3 .5 1. 12.5 -3.25e-7 0.10 +1.0e-3
        null: ~ null Null NULL <empty>
        str: 2024-01-01 2024-1-2 2024-01-01T10:00:00Z 2024-01-01_10:00:00 abc A x= ==
        """;

    static Stream<String[]> plainScalars() {
        return TABLE.lines().flatMap(line -> Stream.of(line.substring(line.indexOf(' ') + 1).split(" "))
            .map(value -> new String[] {line.substring(0, line.indexOf(':')),
                value.replace("<empty>", "").replace("1_10:", "1 10:")}));
    }

    private static VerifyResult read(String... extraLines) {
        return new BioHeaders(Options.defaults())
            .verify(Fixtures.fhrFasta(">c\nA\n", extraLines), Kind.FASTA);
    }

    private static String type(JsonNode value) {
        return value.isNull() ? "null" : value.isBoolean() ? "bool" : value.isIntegralNumber() ? "int"
            : value.isNumber() ? "float" : value.isString() ? "str" : value.getNodeType().toString();
    }

    @ParameterizedTest(name = "{1} is {0}")
    @MethodSource("plainScalars")
    void aPlainScalarReadsAsTheReferenceReadsIt(String want, String value) {
        VerifyResult result = read("x-value: " + value);
        if (want.startsWith("R1")) {
            assertEquals(VerifyResult.Status.INVALID, result.status());
            assertTrue(result.hasRule(want), result.issues().toString());
        } else {
            assertTrue(result.isValid(), result.issues().toString());
            assertEquals(want, type(result.metadata().get("x-value")));
        }
    }

    @Test
    void aQuotedValueIsAlwaysText() {
        for (String value : List.of("010", "yes", "1:30", ".nan", "=", "~")) {
            assertEquals(value, read("x-value: '" + value + "'").metadata().get("x-value").asString());
        }
    }

    @Test
    void anchorsAliasesTagsMergesAndDuplicateKeysAreRefused() {
        String[][] cases = {
            {"R8", "x-a: &anchor 1"},
            {"R8", "x-a: 1", "x-a: 2"},
            {"R12", "x-a: !!str 1"},
            {"R8", "x-a: &anchor 1", "x-b: *anchor"},
            {"YAML.syntax", "x-a: 1", "x-b: *missing"},
            {"R8", "x-base: {x: 1}", "x-item:", "  <<: 2"},
        };
        for (String[] each : cases) {
            VerifyResult result = read(java.util.Arrays.copyOfRange(each, 1, each.length));
            assertEquals(VerifyResult.Status.INVALID, result.status(), each[1]);
            assertTrue(result.hasRule(each[0]), each[1] + ": " + result.issues());
        }
    }
}
