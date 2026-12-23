package io.github.dwwlsm.sablebutcheropt.mixin.sable;

import io.github.dwwlsm.sablebutcheropt.compat.SableFastPathBridge;
import io.github.dwwlsm.sablebutcheropt.config.SableButcherOptConfig;
import io.github.dwwlsm.sablebutcheropt.diagnostics.SableButcherOptStats;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/**
 * Mechanism B: Zero-allocation fast path for Sable's {@code SubLevelInclusiveLevelEntityGetter}.
 *
 * <p>When a level has zero loaded sub-levels—or when no sub-level contains the query center or
 * intersects the query AABB—delegates straight to {@code delegate.get(...)} and skips allocating
 * {@code Vec3}, {@code BoundingBox3d} (x2), {@code Matrix4d}, and {@code ListBackedFilterIterator}.</p>
 */
@Mixin(targets = "dev.ryanhcode.sable.util.SubLevelInclusiveLevelEntityGetter", remap = false)
public abstract class SubLevelInclusiveLevelEntityGetterMixin<T extends EntityAccess> {
    @Shadow
    @Final
    private Level level;

    @Shadow
    @Final
    private LevelEntityGetter<T> delegate;

    @Inject(
            method = "get(Lnet/minecraft/world/phys/AABB;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void sablebutcheropt$fastGetConsumer(AABB aabb, Consumer<T> consumer, CallbackInfo ci) {
        if (!SableButcherOptConfig.isSableEntityGetterFastpathEnabled()) {
            return;
        }
        int bypass = SableFastPathBridge.checkBypass(this.level, aabb);
        if (bypass != SableFastPathBridge.FALLTHROUGH) {
            SableButcherOptStats.recordSableFastPathHit(bypass == SableFastPathBridge.BYPASS_EMPTY);
            this.delegate.get(aabb, consumer);
            ci.cancel();
        } else {
            SableButcherOptStats.recordSableFallthrough();
        }
    }

    @Inject(
            method = "get(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private <U extends T> void sablebutcheropt$fastGetTyped(
            EntityTypeTest<T, U> filter,
            AABB aabb,
            AbortableIterationConsumer<U> consumer,
            CallbackInfo ci
    ) {
        if (!SableButcherOptConfig.isSableEntityGetterFastpathEnabled()) {
            return;
        }
        int bypass = SableFastPathBridge.checkBypass(this.level, aabb);
        if (bypass != SableFastPathBridge.FALLTHROUGH) {
            SableButcherOptStats.recordSableFastPathHit(bypass == SableFastPathBridge.BYPASS_EMPTY);
            this.delegate.get(filter, aabb, consumer);
            ci.cancel();
        } else {
            SableButcherOptStats.recordSableFallthrough();
        }
    }
}
