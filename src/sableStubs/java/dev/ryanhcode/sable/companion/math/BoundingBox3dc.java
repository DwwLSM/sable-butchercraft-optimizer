package dev.ryanhcode.sable.companion.math;

import net.minecraft.world.phys.AABB;

/**
 * Compile-only API stub matching sable-companion-common 1.6.0 bytecode signatures.
 * Never packaged into the runtime mod JAR.
 */
public interface BoundingBox3dc {
    double minX();
    double minY();
    double minZ();
    double maxX();
    double maxY();
    double maxZ();

    default boolean intersects(AABB aabb) {
        return intersects(aabb.minX, aabb.minY, aabb.minZ, aabb.maxX, aabb.maxY, aabb.maxZ);
    }

    default boolean intersects(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return this.maxX() >= minX && this.maxY() >= minY && this.maxZ() >= minZ
                && this.minX() <= maxX && this.minY() <= maxY && this.minZ() <= maxZ;
    }
}
