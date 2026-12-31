/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders.conformance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.fairbioheaders.BioHeaders;
import org.fairbioheaders.Kind;
import org.fairbioheaders.Options;
import org.fairbioheaders.VerifyResult;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The vectors of {@link FileVectorTest}, run on the shared engine. Each vector must meet
 * the manifest, get the same verdict as the historical reader, and read the same from its file
 * (streamed) as from memory. Issue labels and wording are the engine's own and are not compared.
 */
class SharedEngineVectorTest {

    @TestFactory
    List<DynamicTest> fileVectorsOnTheSharedEngine() throws Exception {
        BioHeaders engine = new BioHeaders(Options.builder().enableSharedEngine(true).build());
        BioHeaders historical = new BioHeaders(Options.builder().enableSharedEngine(false).build());
        ConformanceHarness harness = new ConformanceHarness(engine);
        List<DynamicTest> tests = new ArrayList<>();
        if (!harness.vectorsAvailable()) {
            tests.add(DynamicTest.dynamicTest("conformance-vectors-unavailable", () ->
                assumeTrue(false,
                    "FAIR-bioHeaders-Specification checkout not found (set -Dfh.spec.dir=...)")));
            return tests;
        }
        for (var vector : harness.fileVectors()) {
            String id = vector.get("id").asString();
            Path file = harness.specDir().resolve("conformance").resolve(vector.get("file").asString());
            Kind kind = ConformanceHarness.kindForFormat(vector.get("format").asString());
            tests.add(DynamicTest.dynamicTest(id, () -> {
                ConformanceHarness.Outcome outcome = harness.run(vector);
                assertTrue(outcome.passed(), "vector " + id + " failed: " + outcome.detail());

                VerifyResult streamed = engine.verifyFile(file);
                VerifyResult whole = engine.verify(BioHeaders.readAll(file), kind);
                assertEquals(whole.status(), streamed.status(), id + ": file and memory differ");
                assertEquals(whole.statedChecksum(), streamed.statedChecksum(), id);
                assertEquals(whole.computedChecksum(), streamed.computedChecksum(), id);
                assertEquals(whole.metadata(), streamed.metadata(), id);
                assertEquals(whole.issues().toString(), streamed.issues().toString(), id);
                assertEquals(historical.verifyFile(file).status(), streamed.status(),
                    id + ": the engine and the historical reader differ");
            }));
        }
        return tests;
    }
}
