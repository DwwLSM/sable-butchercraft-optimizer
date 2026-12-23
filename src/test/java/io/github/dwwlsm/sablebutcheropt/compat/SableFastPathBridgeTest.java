package io.github.dwwlsm.sablebutcheropt.compat;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SableFastPathBridgeTest {

    @BeforeEach
    void setUp() {
        SableFastPathBridge.resetForTesting();
    }

    @Test
    void nullOrEmptyContainerReturnsBypassEmpty() {
        AABB query = new AABB(0, 64, 0, 10, 74, 10);
        assertEquals(SableFastPathBridge.BYPASS_EMPTY, SableFastPathBridge.checkBypassWithContainer(null, query));

        SubLevelContainer emptyContainer = fakeContainer(Collections.emptyList(), false);
        assertEquals(SableFastPathBridge.BYPASS_EMPTY, SableFastPathBridge.checkBypassWithContainer(emptyContainer, query));
    }

    @Test
    void nonIntersectingActiveSubLevelReturnsBypassNonIntersecting() {
        AABB query = new AABB(0, 64, 0, 10, 74, 10);
        SubLevel distantShip = fakeSubLevel(fakeBounds(500, 60, 500, 540, 90, 540));
        SubLevelContainer container = fakeContainer(List.of(distantShip), false);

        assertEquals(SableFastPathBridge.BYPASS_NON_INTERSECTING,
                SableFastPathBridge.checkBypassWithContainer(container, query));
    }

    @Test
    void intersectingOrBoundaryTouchingSubLevelReturnsFallthrough() {
        AABB query = new AABB(0, 64, 0, 10, 74, 10);
        // Exact boundary contact at X=10.0 must fall through (BoundingBox3dc.intersects is inclusive)
        SubLevel touchingShip = fakeSubLevel(fakeBounds(10, 64, 0, 30, 80, 20));
        SubLevelContainer container = fakeContainer(List.of(touchingShip), false);

        assertEquals(SableFastPathBridge.FALLTHROUGH,
                SableFastPathBridge.checkBypassWithContainer(container, query));
    }

    @Test
    void centerInsidePlotReturnsFallthrough() {
        AABB query = new AABB(0, 64, 0, 10, 74, 10);
        SubLevel distantShip = fakeSubLevel(fakeBounds(500, 60, 500, 540, 90, 540));
        SubLevelContainer container = fakeContainer(List.of(distantShip), true);

        assertEquals(SableFastPathBridge.FALLTHROUGH,
                SableFastPathBridge.checkBypassWithContainer(container, query));
    }

    @Test
    void nullSubLevelBoundsReturnsFallthrough() {
        AABB query = new AABB(0, 64, 0, 10, 74, 10);
        SubLevel uninitializedShip = fakeSubLevel(null);
        SubLevelContainer container = fakeContainer(List.of(uninitializedShip), false);

        assertEquals(SableFastPathBridge.FALLTHROUGH,
                SableFastPathBridge.checkBypassWithContainer(container, query));
    }

    private static SubLevelContainer fakeContainer(List<SubLevel> subLevels, boolean plotHit) {
        LevelPlot dummyPlot = new LevelPlot() { };
        return new SubLevelContainer() {
            @Override
            public int getLoadedCount() {
                return subLevels.size();
            }

            @Override
            public LevelPlot getPlot(int chunkX, int chunkZ) {
                return plotHit ? dummyPlot : null;
            }

            @Override
            public List<? extends SubLevel> getAllSubLevels() {
                return subLevels;
            }
        };
    }

    private static SubLevel fakeSubLevel(BoundingBox3dc bounds) {
        return new SubLevel() {
            @Override
            public BoundingBox3dc boundingBox() {
                return bounds;
            }
        };
    }

    private static BoundingBox3dc fakeBounds(
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ
    ) {
        return new BoundingBox3dc() {
            @Override public double minX() { return minX; }
            @Override public double minY() { return minY; }
            @Override public double minZ() { return minZ; }
            @Override public double maxX() { return maxX; }
            @Override public double maxY() { return maxY; }
            @Override public double maxZ() { return maxZ; }
        };
    }
}
