package io.github.dwwlsm.sablebutcheropt.compat;

/**
 * Pure scheduling logic for entity-ID-staggered negative scan throttling.
 *
 * <p>Uses a monotonic {@code nextScanTick} inequality rather than exact modulo equality so mobs
 * whose {@code (tickCount + mobId) % 2 == 0} GoalSelector cadence has opposite parity to
 * {@code (gameTime + mobId) % interval == 0} can never suffer parity lock.</p>
 */
public final class TemptThrottleLogic {
    public static final long UNSCHEDULED = Long.MIN_VALUE;

    private TemptThrottleLogic() {
    }

    /**
     * Returns {@code true} if the current evaluation at {@code gameTime} falls inside an active
     * negative-result cooldown window bounded by {@code interval}.
     */
    public static boolean shouldSkip(long gameTime, long nextScanTick, int interval) {
        if (interval <= 1 || nextScanTick == UNSCHEDULED) {
            return false;
        }
        long remaining = nextScanTick - gameTime;
        // Bounding remaining <= interval guarantees that lowering interval via live config reload
        // takes effect immediately without waiting out a stale longer window.
        return remaining > 0L && remaining <= interval;
    }

    /**
     * Computes the next allowed scan tick after a negative scan at {@code gameTime}.
     *
     * <p>The first negative scan for a goal schedules at a deterministic entity-ID-staggered offset
     * in {@code [1, interval]} so hundreds of simultaneously loaded animals spread evenly across
     * ticks; subsequent negative scans advance by {@code interval} ticks.</p>
     */
    public static long computeNextScanTick(long gameTime, long previousNextScanTick, int entityId, int interval) {
        if (interval <= 1) {
            return UNSCHEDULED;
        }
        if (previousNextScanTick == UNSCHEDULED) {
            int stagger = 1 + Math.floorMod(entityId, interval);
            return gameTime + stagger;
        }
        return gameTime + interval;
    }
}
