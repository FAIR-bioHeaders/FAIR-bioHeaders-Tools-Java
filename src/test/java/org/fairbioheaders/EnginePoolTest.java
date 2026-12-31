/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import io.github.fairbioheaders.core.FhEngine;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@link EnginePool}: engines are reused, never shared, and never kept after a failure. */
class EnginePoolTest {

    private static final BioHeaders ENGINE =
        new BioHeaders(Options.builder().enableSharedEngine(true).build());

    @BeforeEach
    void empty() {
        EnginePool.clear();
    }

    private static FhEngine use(boolean keep) {
        try (EnginePool.Lease lease = EnginePool.borrow("")) {
            if (keep) {
                lease.keep();
            }
            return lease.engine();
        }
    }

    @Test
    void anEngineServesTheNextCallButNeverTwoAtOnce() {
        FhEngine first = use(true);
        assertSame(first, use(true));
        try (EnginePool.Lease one = EnginePool.borrow(""); EnginePool.Lease two = EnginePool.borrow("")) {
            assertSame(first, one.engine());
            assertNotSame(one.engine(), two.engine());
        }
    }

    @Test
    void anEngineIsNotKeptAfterAFailureOrForOtherOptions() {
        FhEngine first = use(false);
        assertEquals(0, EnginePool.idle(""));
        FhEngine second = use(true);
        assertNotSame(first, second);
        try (EnginePool.Lease fht = EnginePool.borrow("{\"draft_lanes\":[\"fht\"]}")) {
            assertNotSame(second, fht.engine());
        }
    }

    @Test
    void aReadErrorPartWayDropsTheEngineAndTheNextCallIsRight() {
        byte[] file = Fixtures.fhrFasta(">seq1\nACGT\n");
        assertTrue(ENGINE.verify(file, Kind.FASTA).isValid());
        assertEquals(1, EnginePool.idle(""));
        InputStream broken = new InputStream() {
            private int at;

            @Override
            public int read() throws IOException {
                if (at == 40) {
                    throw new IOException("the disk went away");
                }
                return file[at++];
            }
        };
        assertThrows(IOException.class,
            () -> SharedEngine.verify(broken, Kind.FASTA, null, Options.defaults()));
        assertEquals(0, EnginePool.idle(""));
        assertTrue(ENGINE.verify(file, Kind.FASTA).isValid());
    }

    @Test
    void aBrokenIdleEngineFailsOneCallAndIsDropped() {
        byte[] file = Fixtures.fhrFasta(">seq1\nACGT\n");
        use(true).close(); // the idle engine's handle is no longer valid
        assertEquals(1, EnginePool.idle(""));
        VerifyResult broken = ENGINE.verify(file, Kind.FASTA);
        assertTrue(broken.hasRule("engine"), broken.errors().toString());
        assertEquals(0, EnginePool.idle(""));
        assertTrue(ENGINE.verify(file, Kind.FASTA).isValid());
        assertEquals(1, EnginePool.idle(""));
    }

    @Test
    void anEngineThatGrewIsNotKept() {
        byte[] file = Fixtures.fhrFasta(">seq1\n" + "ACGT".repeat(12 << 20) + "\n");
        assertTrue(ENGINE.verify(file, Kind.FASTA).isValid());
        assertEquals(0, EnginePool.idle(""));
    }

    @Test
    void theLimitFollowsProcessorsAndHeap() {
        assertEquals(4, EnginePool.maxLive(1, 4L << 30));
        assertEquals(64, EnginePool.maxLive(64, 4L << 30));
        assertEquals(8, EnginePool.maxLive(64, 128L << 20));
        assertEquals(1, EnginePool.maxLive(8, 8L << 20));
        assertEquals(8, EnginePool.maxLive(8, -1));
    }

    @Test
    void aCallerPastTheLimitWaitsForAnEngine() throws Exception {
        byte[] file = Fixtures.fhrFasta(">seq1\nACGT\n"); // sealing it takes an engine
        List<EnginePool.Lease> all = new ArrayList<>();
        var thread = Executors.newSingleThreadExecutor();
        try {
            for (int i = 0; i < EnginePool.MAX_LIVE; i++) {
                all.add(EnginePool.borrow(""));
            }
            Future<VerifyResult> waiting = thread.submit(() -> ENGINE.verify(file, Kind.FASTA));
            assertThrows(TimeoutException.class, () -> waiting.get(300, TimeUnit.MILLISECONDS));
            EnginePool.Lease first = all.remove(0);
            first.close();
            first.close(); // gives back one place, not two
            assertTrue(waiting.get(60, TimeUnit.SECONDS).isValid());
        } finally {
            all.forEach(EnginePool.Lease::close);
            thread.shutdownNow();
        }
    }

    @Test
    void anEngineThatCannotBeMadeGivesItsPlaceBack() {
        for (int i = 0; i <= EnginePool.MAX_LIVE; i++) {
            assertThrows(RuntimeException.class, () -> EnginePool.borrow("not JSON"));
        }
        use(true);
    }

    @Test
    void oneReaderGivesEveryThreadItsOwnFilesVerdict() throws Exception {
        List<byte[]> files = new ArrayList<>();
        List<String> want = new ArrayList<>();
        BioHeaders historical = new BioHeaders(Options.builder().enableSharedEngine(false).build());
        for (int i = 0; i < 24; i++) {
            byte[] file = Fixtures.fhrFasta(">seq" + i + "\n" + "ACGT".repeat(i * 500 + 1) + "\n");
            if (i % 3 == 0) {
                file[file.length - 2] = 'A';
            }
            files.add(i % 8 == 7 ? "junk".getBytes(StandardCharsets.UTF_8) : file);
            want.add(verdict(historical, files.get(i)));
        }
        var threads = Executors.newFixedThreadPool(6);
        try {
            List<Callable<String>> calls = new ArrayList<>();
            for (int i = 0; i < 240; i++) {
                byte[] file = files.get(i % files.size());
                calls.add(() -> verdict(ENGINE, file));
            }
            List<Future<String>> got = threads.invokeAll(calls);
            for (int i = 0; i < got.size(); i++) {
                assertEquals(want.get(i % want.size()), got.get(i).get(), "call " + i);
            }
        } finally {
            threads.shutdownNow();
        }
        assertTrue(EnginePool.idle("") <= EnginePool.MAX_IDLE);
    }

    private static String verdict(BioHeaders reader, byte[] file) {
        VerifyResult result = reader.verify(file, Kind.FASTA);
        return result.status() + " " + result.computedChecksum();
    }
}
