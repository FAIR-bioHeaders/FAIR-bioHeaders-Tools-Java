/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.fairbioheaders;

import java.lang.management.ManagementFactory;
import java.lang.ref.SoftReference;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;

import io.github.fairbioheaders.core.FhCore;
import io.github.fairbioheaders.core.FhEngine;

/**
 * Idle shared engines, kept for the next call: making one takes about 100 ms, a small file on one
 * already made a few.
 *
 * <p>An engine is not thread-safe, so each is lent to one caller at a time. Only one whose call
 * ended normally ({@link Lease#keep}) comes back: after any exception or {@code engine} issue it is discarded, so no call
 * runs on an engine another call may have broken. The garbage collector may take idle engines.
 *
 * <p>At most {@link #MAX_LIVE} engines are on loan at once; further callers wait. A caller must not
 * borrow a second engine while it holds one.
 */
final class EnginePool {

    /**
     * Engines on loan at once: one for each processor (at least 4), but only one for every 16 MiB of
     * heap, as an engine holds 6 MiB or more. More would run no faster and could exhaust the heap.
     */
    static final int MAX_LIVE = maxLive(
        ManagementFactory.getOperatingSystemMXBean().getAvailableProcessors(),
        ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getMax());

    private static final Semaphore LIVE = new Semaphore(MAX_LIVE);

    /** {@code heapBytes} is negative when the JVM states no maximum. */
    static int maxLive(int processors, long heapBytes) {
        int most = Math.max(4, processors);
        return heapBytes < 0 ? most : (int) Math.max(1, Math.min(most, heapBytes >> 24));
    }

    /** Idle engines kept for each set of options. */
    static final int MAX_IDLE = 4;

    /** An engine whose memory grew past this is not kept: WebAssembly memory never shrinks. */
    static final long MAX_IDLE_BYTES = 32L << 20;

    private static final Map<String, Deque<SoftReference<Slot>>> IDLE = new HashMap<>();

    private record Slot(FhCore core, FhEngine engine) { }

    private EnginePool() {
    }

    /**
     * An engine made with {@code options}, idle or new, for the caller alone until closed. Waits
     * while {@link #MAX_LIVE} are on loan.
     */
    static Lease borrow(String options) {
        LIVE.acquireUninterruptibly();
        Lease lease = null;
        try {
            lease = take(options);
            return lease;
        } finally {
            if (lease == null) {
                LIVE.release();
            }
        }
    }

    private static Lease take(String options) {
        synchronized (IDLE) {
            Deque<SoftReference<Slot>> idle = IDLE.get(options);
            while (idle != null && !idle.isEmpty()) {
                Slot slot = idle.pop().get();
                if (slot != null) {
                    return new Lease(options, slot);
                }
            }
        }
        FhCore core = FhCore.load();
        return new Lease(options, new Slot(core, core.engine(options)));
    }

    /** How many engines made with {@code options} are idle. */
    static int idle(String options) {
        synchronized (IDLE) {
            Deque<SoftReference<Slot>> idle = IDLE.get(options);
            return idle == null ? 0 : (int) idle.stream().filter(slot -> slot.get() != null).count();
        }
    }

    /** Forget every idle engine. */
    static void clear() {
        synchronized (IDLE) {
            IDLE.clear();
        }
    }

    /** One engine on loan. */
    static final class Lease implements AutoCloseable {
        private final String options;
        private Slot slot;
        private boolean keep;

        private Lease(String options, Slot slot) {
            this.options = options;
            this.slot = slot;
        }

        FhEngine engine() {
            return slot.engine();
        }

        /** The call ended normally: the engine may serve another. */
        void keep() {
            keep = true;
        }

        /** Give the engine back, or drop it with its whole WebAssembly instance. */
        @Override
        public void close() {
            Slot returned = slot;
            slot = null;
            if (returned == null) {
                return;
            }
            try {
                giveBack(returned);
            } finally {
                LIVE.release();
            }
        }

        private void giveBack(Slot returned) {
            if (!keep || returned.core().poisoned()
                    || returned.core().memoryBytes() > MAX_IDLE_BYTES) {
                return;
            }
            synchronized (IDLE) {
                Deque<SoftReference<Slot>> idle = IDLE.computeIfAbsent(options, o -> new ArrayDeque<>());
                idle.removeIf(kept -> kept.get() == null);
                if (idle.size() < MAX_IDLE) {
                    idle.push(new SoftReference<>(returned));
                }
            }
        }
    }
}
