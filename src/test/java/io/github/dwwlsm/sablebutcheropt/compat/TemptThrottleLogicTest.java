package io.github.dwwlsm.sablebutcheropt.compat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemptThrottleLogicTest {

    @Test
    void intervalOneNeverSkips() {
        long next = TemptThrottleLogic.computeNextScanTick(100L, TemptThrottleLogic.UNSCHEDULED, 42, 1);
        assertEquals(TemptThrottleLogic.UNSCHEDULED, next);
        assertFalse(TemptThrottleLogic.shouldSkip(100L, next, 1));
        assertFalse(TemptThrottleLogic.shouldSkip(101L, 105L, 1));
    }

    @Test
    void zeroParityLockAcrossAllMobIdsAndSpawnParities() {
        int interval = 10;
        // Simulate vanilla Mob.serverAiStep(): goalSelector.tick() runs only when (tickCount + mobId) % 2 == 0.
        for (int spawnTime = 1000; spawnTime <= 1001; spawnTime++) {
            for (int mobId = 0; mobId < 40; mobId++) {
                long nextScan = TemptThrottleLogic.UNSCHEDULED;
                int scansExecuted = 0;
                long lastScanTick = -1;
                long maxSteadyGap = 0;

                for (int tickCount = 2; tickCount <= 200; tickCount++) {
                    if ((tickCount + mobId) % 2 != 0) {
                        continue;
                    }
                    long gameTime = spawnTime + tickCount;
                    if (TemptThrottleLogic.shouldSkip(gameTime, nextScan, interval)) {
                        continue;
                    }
                    if (lastScanTick != -1 && scansExecuted >= 2) {
                        maxSteadyGap = Math.max(maxSteadyGap, gameTime - lastScanTick);
                    }
                    lastScanTick = gameTime;
                    scansExecuted++;
                    nextScan = TemptThrottleLogic.computeNextScanTick(gameTime, nextScan, mobId, interval);
                }

                // Over ~200 ticks at interval=10, every mob MUST scan ~20 times regardless of parity.
                assertTrue(scansExecuted >= 18 && scansExecuted <= 22,
                        "Expected ~20 scans for spawnTime=" + spawnTime + ", mobId=" + mobId + ", got " + scansExecuted);
                assertTrue(maxSteadyGap <= interval,
                        "Steady-state scan gap exceeded interval=" + interval + " (got " + maxSteadyGap + ")");
            }
        }
    }

    @Test
    void herdScansAreUniformlyStaggeredAcrossTicks() {
        int herdSize = 200;
        int interval = 10;
        long[] nextScan = new long[herdSize];
        for (int i = 0; i < herdSize; i++) {
            nextScan[i] = TemptThrottleLogic.UNSCHEDULED;
        }

        // Warm up past initial chunk-load tick (ticks 1000..1020)
        for (int t = 1000; t < 1020; t++) {
            for (int id = 0; id < herdSize; id++) {
                int tickCount = t - 998;
                if ((tickCount + id) % 2 != 0) {
                    continue;
                }
                if (!TemptThrottleLogic.shouldSkip(t, nextScan[id], interval)) {
                    nextScan[id] = TemptThrottleLogic.computeNextScanTick(t, nextScan[id], id, interval);
                }
            }
        }

        // Measure steady-state scans per tick over 40 ticks
        int maxScansInAnySingleTick = 0;
        int totalScans = 0;
        for (int t = 1020; t < 1060; t++) {
            int scansThisTick = 0;
            for (int id = 0; id < herdSize; id++) {
                int tickCount = t - 998;
                if ((tickCount + id) % 2 != 0) {
                    continue;
                }
                if (!TemptThrottleLogic.shouldSkip(t, nextScan[id], interval)) {
                    scansThisTick++;
                    nextScan[id] = TemptThrottleLogic.computeNextScanTick(t, nextScan[id], id, interval);
                }
            }
            totalScans += scansThisTick;
            maxScansInAnySingleTick = Math.max(maxScansInAnySingleTick, scansThisTick);
        }

        // Expected average: 200 / 10 = 20 scans/tick (not 200 on one tick!)
        assertTrue(totalScans >= 750 && totalScans <= 850, "Unexpected total steady scans: " + totalScans);
        assertTrue(maxScansInAnySingleTick <= 30,
                "Expected staggered scans <= 30/tick for 200 herd at interval 10, got peak " + maxScansInAnySingleTick);
    }

    @Test
    void loweringIntervalMidCooldownExpiresStaleWindowImmediately() {
        long nextScan = TemptThrottleLogic.computeNextScanTick(1000L, 1000L, 5, 40);
        assertEquals(1040L, nextScan);
        assertTrue(TemptThrottleLogic.shouldSkip(1005L, nextScan, 40));
        // Remaining = 35 > new interval 5 -> must NOT skip!
        assertFalse(TemptThrottleLogic.shouldSkip(1005L, nextScan, 5));
    }
}
