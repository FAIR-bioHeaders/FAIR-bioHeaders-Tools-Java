/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders.conformance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;

import org.fairbioheaders.FhgmModels;
import org.fairbioheaders.Issue;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;

/**
 * The FHT and FHGM draft suites of {@link FhtDraftVectorTest} and {@link FhgmDraftVectorTest}, run
 * on the opt-in shared engine: the same vectors, expectations and pinned revisions, with the
 * engine's own labels read as the historical ones ({@link DraftHarness}). Draft evidence only.
 */
@Tag("draft")
class SharedEngineDraftVectorTest {

    @TestFactory
    List<DynamicTest> fhtDraftVectorsOnTheSharedEngine() {
        DraftHarness harness = new DraftHarness(true);
        if (!harness.available()) {
            return unavailable("fht", harness.drift());
        }
        List<DynamicTest> tests = new ArrayList<>();
        for (var vector : harness.vectors()) {
            tests.add(DynamicTest.dynamicTest(vector.get("id").asString(), () -> {
                DraftHarness.Outcome outcome = harness.run(vector);
                assertTrue(outcome.ran() && outcome.passed(), outcome.id() + ": " + outcome.detail());
            }));
        }
        return tests;
    }

    @TestFactory
    List<DynamicTest> fhgmDraftVectorsOnTheSharedEngine() {
        FhgmHarness harness = new FhgmHarness(true);
        if (!harness.available()) {
            return unavailable("fhgm", harness.drift());
        }
        FhgmHarness historical = new FhgmHarness();
        List<DynamicTest> tests = new ArrayList<>();
        for (var vector : harness.vectors()) {
            tests.add(DynamicTest.dynamicTest(vector.get("id").asString(), () -> {
                FhgmHarness.Outcome outcome = harness.run(vector);
                assertTrue(outcome.ran() && outcome.passed(), outcome.id() + ": " + outcome.detail());
                FhgmModels.Report want = historical.report(vector);
                FhgmModels.Report got = harness.report(vector);
                // Wording only the engine has: without it a fallback would pass every line below.
                for (Issue issue : got.issues()) {
                    assertTrue(switch (issue.rule()) {
                        case "K2" -> issue.message().contains("under draft contract v0.1");
                        case "K4", "K5", "K6" -> issue.message().startsWith("Model '");
                        default -> true;
                    }, outcome.id() + " was not checked by the engine: " + issue);
                }
                assertEquals(want.modelIds(), got.modelIds(), outcome.id() + ": model IDs");
                assertEquals(want.pointers(), got.pointers(), outcome.id() + ": pointer verdicts");
                assertEquals(want.draftWarnings().toString(), got.draftWarnings().toString(), outcome.id());
            }));
        }
        return tests;
    }

    private static List<DynamicTest> unavailable(String suite, String drift) {
        return List.of(DynamicTest.dynamicTest(suite + "-draft-vectors-unavailable", () ->
            assumeTrue(false, drift != null ? drift : "checkout not found (set -Dfh." + suite + ".dir=...)")));
    }
}
