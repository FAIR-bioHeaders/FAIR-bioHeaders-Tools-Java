/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.fairbioheaders.core.FhCore;
import io.github.fairbioheaders.core.FhEngine;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Rule V7 through the API: with the lane off nothing changes; with it on, a record that cites the
 * draft is read against the engine's pinned copy and says so, in its result and on the
 * {@link DraftLog} logger.
 */
@Tag("draft")
class DraftLaneTest {

    private static final BioHeaders OFF = new BioHeaders(Options.defaults());
    private static final BioHeaders ON = new BioHeaders(Options.builder().enableDraft("FHT").build());

    @Test
    void theLaneIsNeverOpenUnasked() {
        VerifyResult result = OFF.verify(Fixtures.fhtFasta(">t\nA\n"), Kind.FASTA);
        assertFalse(result.isValid());
        assertFalse(result.hasRule("V7"));
        assertTrue(result.hasRule("V5"), "read as FHR: " + result.issues());
        assertTrue(result.hasRule("SCHEMA.fhr"), result.issues().toString());
    }

    @Test
    void anotherDraftDoesNotOpenIt() {
        BioHeaders fhgm = new BioHeaders(Options.builder().enableDraft("FHGM").build());
        byte[] file = Fixtures.fhtFasta(">t\nA\n");
        assertEquals(OFF.verify(file, Kind.FASTA).issues().toString(),
            fhgm.verify(file, Kind.FASTA).issues().toString());
    }

    @Test
    void theDraftContractIsTheOneApplied() {
        assertEquals(List.of("V7"), ON.verify(Fixtures.fhtFasta(">t\nA\n"), Kind.FASTA).issues()
            .stream().map(Issue::rule).toList());
        VerifyResult badValue = ON.verify(Fixtures.fhtFasta(">t\nA\n", "relatedLink: 7"), Kind.FASTA);
        assertTrue(badValue.hasRule("SCHEMA.fht") && badValue.hasRule("V7"), badValue.issues().toString());
        VerifyResult badField = ON.verify(Fixtures.fhtFasta(">t\nA\n", "notAField: 1"), Kind.FASTA);
        assertTrue(badField.hasRule("R15") && badField.hasRule("V7"), badField.issues().toString());
    }

    @Test
    void everyRecordReadThroughTheLaneIsLoggedAndNoOther() {
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(DraftLog.LOGGER_NAME);
        Level level = logger.getLevel();
        boolean parents = logger.getUseParentHandlers();
        logger.addHandler(handler);
        logger.setLevel(Level.ALL);
        logger.setUseParentHandlers(false);
        try {
            ON.verify(Fixtures.fhrFasta(">c\nA\n"), Kind.FASTA);
            OFF.verify(Fixtures.fhtFasta(">t\nA\n"), Kind.FASTA);
            assertEquals(List.of(), records, "released readings stay quiet");
            for (int i = 1; i <= 2; i++) {
                VerifyResult read = ON.verify(Fixtures.fhtFasta(">t" + i + "\nA\n"), Kind.FASTA);
                assertEquals(i, records.size(), "one log record per record read");
                assertEquals(read.warnings().get(0).message(), records.get(i - 1).getMessage());
                assertEquals(Level.WARNING, records.get(i - 1).getLevel());
            }
        } finally {
            logger.removeHandler(handler);
            logger.setLevel(level);
            logger.setUseParentHandlers(parents);
        }
    }

    @Test
    void theFhgmPinIsTheContractTheEngineApplies() {
        FhgmModels models = new FhgmModels(Options.builder().enableDraft("FHGM").build());
        byte[] file = Fixtures.fhgm(Fixtures.record("model-a", "1", "toy-a"), Fixtures.TOY_FEATURES);
        try (FhEngine engine = FhCore.load().engine()) {
            JsonNode record = new ObjectMapper()
                .readTree(engine.fhgmCheckModels(file, List.of(), true, "draft"))
                .path("report").path("contract").path("record");
            assertEquals(record.path("revision").asString(), models.pinnedCommit());
            assertEquals(record.path("sha256").asString(), models.pinnedSha256());
        }
        assertTrue(models.check(file, List.of()).draftWarnings().get(0).message()
            .contains(models.pinnedCommit()));
    }
}
