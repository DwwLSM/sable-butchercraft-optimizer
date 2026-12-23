package io.github.dwwlsm.sablebutcheropt.compat;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.github.dwwlsm.sablebutcheropt.diagnostics.SableButcherOptStats;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Isolated Sable 2.0.7 bridge class. Only loaded when Sable is present at runtime.
 *
 * <p>Provides a zero-allocation check proving whether a query AABB can safely bypass
 * Sable's {@code SubLevelInclusiveLevelEntityGetter} transform/allocation path.</p>
 */
public final class SableFastPathBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("sablebutcheropt");

    public static final int FALLTHROUGH = 0;
    public static final int BYPASS_EMPTY = 1;
    public static final int BYPASS_NON_INTERSECTING = 2;

    /**
     * Matches {@code SubLevelInclusiveLevelEntityGetter.MAX_GET_SIDE_LENGTH} (100000.0).
     */
    private static final double MAX_GET_SIDE_LENGTH = 100000.0d;

    private static final AtomicBoolean LOGGED_FAILURE = new AtomicBoolean(false);
    private static volatile boolean disabledDueToError = false;

    private SableFastPathBridge() {
    }

    /**
     * Checks whether {@code aabb} in {@code level} provably has no containing or intersecting
     * Sable sub-levels, with zero heap allocations.
     *
     * @return {@link #BYPASS_EMPTY}, {@link #BYPASS_NON_INTERSECTING}, or {@link #FALLTHROUGH}
     */
    public static int checkBypass(Level level, AABB aabb) {
        if (disabledDueToError || level == null || aabb == null) {
            return FALLTHROUGH;
        }
        // Preserve Sable's abnormally-large AABB error log & early abort.
        if (aabb.getSize() > MAX_GET_SIDE_LENGTH) {
            return FALLTHROUGH;
        }
        try {
            SubLevelContainer container = SubLevelContainer.getContainer(level);
            return checkBypassWithContainer(container, aabb);
        } catch (LinkageError | RuntimeException t) {
            tripCircuitBreaker(t);
            return FALLTHROUGH;
        }
    }

    /**
     * Package-visible helper enabling unit tests to exercise container edge cases directly.
     */
    static int checkBypassWithContainer(SubLevelContainer container, AABB aabb) {
        if (container == null || container.getLoadedCount() == 0) {
            return BYPASS_EMPTY;
        }
        // Exact center calculation matching AABB.getCenter() without allocating a Vec3.
        int centerChunkX = Mth.floor(Mth.lerp(0.5d, aabb.minX, aabb.maxX)) >> 4;
        int centerChunkZ = Mth.floor(Mth.lerp(0.5d, aabb.minZ, aabb.maxZ)) >> 4;
        if (container.getPlot(centerChunkX, centerChunkZ) != null) {
            return FALLTHROUGH;
        }
        List<? extends SubLevel> subLevels = container.getAllSubLevels();
        if (subLevels == null) {
            return FALLTHROUGH;
        }
        for (int i = 0, size = subLevels.size(); i < size; i++) {
            SubLevel subLevel = subLevels.get(i);
            if (subLevel == null) {
                continue;
            }
            BoundingBox3dc bounds = subLevel.boundingBox();
            if (bounds == null || bounds.intersects(aabb)) {
                return FALLTHROUGH;
            }
        }
        return BYPASS_NON_INTERSECTING;
    }

    /**
     * Returns {@code true} if Sable sub-levels might contain or intersect {@code aabb}
     * (or if Sable compatibility fell back due to an unexpected error).
     */
    public static boolean mightTouchSubLevel(Level level, AABB aabb) {
        return checkBypass(level, aabb) == FALLTHROUGH;
    }

    private static void tripCircuitBreaker(Throwable t) {
        disabledDueToError = true;
        SableButcherOptStats.markSableRuntimeDisabled();
        if (LOGGED_FAILURE.compareAndSet(false, true)) {
            LOGGER.warn(
                    "[sablebutcheropt] Disabling Sable entity-getter fast path due to unexpected Sable API mismatch; falling back safely to Sable original implementation.",
                    t
            );
        }
    }

    static void resetForTesting() {
        disabledDueToError = false;
        LOGGED_FAILURE.set(false);
    }
}
