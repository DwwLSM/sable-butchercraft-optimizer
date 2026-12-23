package dev.ryanhcode.sable.api.sublevel;

import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Compile-only API stub matching sable 2.0.7 bytecode signatures.
 * Never packaged into the runtime mod JAR.
 */
public abstract class SubLevelContainer {
    public static SubLevelContainer getContainer(Level level) {
        throw new AssertionError("Compile-only stub");
    }

    public int getLoadedCount() {
        throw new AssertionError("Compile-only stub");
    }

    public LevelPlot getPlot(int chunkX, int chunkZ) {
        throw new AssertionError("Compile-only stub");
    }

    public List<? extends SubLevel> getAllSubLevels() {
        throw new AssertionError("Compile-only stub");
    }
}
