package io.github.dwwlsm.sablebutcheropt.mixin.butchercraft;

import io.github.dwwlsm.sablebutcheropt.compat.SableFastPathBridge;
import io.github.dwwlsm.sablebutcheropt.compat.TemptThrottleLogic;
import io.github.dwwlsm.sablebutcheropt.config.SableButcherOptConfig;
import io.github.dwwlsm.sablebutcheropt.diagnostics.SableButcherOptStats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Mechanism A: Entity-ID-staggered negative scan throttling for Butchercraft's
 * {@code LivingTemptGoal} (and its {@code ClothingTemptGoal} subclass), paired with an exact
 * narrowed {@code Player} + {@code Monster} scan for {@code ClothingTemptGoal} that avoids
 * O(N^2) farm-animal iteration in dense pens while preserving {@code BLOODLUST} and sub-level parity.
 */
@Mixin(targets = "com.lance5057.butchercraft.entity.ai.LivingTemptGoal", remap = false)
public abstract class LivingTemptGoalMixin {
    @Unique
    private static final String sablebutcheropt$CLOTHING_TEMPT_GOAL_NAME =
            "com.lance5057.butchercraft.entity.ai.ClothingTemptGoal";

    @Unique
    private static volatile int sablebutcheropt$clothingClassState = 0; // 0=unresolved, 1=resolved, -1=absent
    @Unique
    private static Class<?> sablebutcheropt$clothingTemptGoalClass = null;

    @Shadow
    @Final
    private TargetingConditions targetingConditions;

    @Shadow
    protected PathfinderMob mob;

    @Shadow
    protected LivingEntity entity;

    @Shadow
    private int calmDown;

    @Shadow
    private boolean isRunning;

    @Unique
    private long sablebutcheropt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;

    @Unique
    private boolean sablebutcheropt$scanning = false;

    @Inject(method = "canUse()Z", at = @At("HEAD"), cancellable = true)
    private void sablebutcheropt$throttleCanUse(CallbackInfoReturnable<Boolean> cir) {
        this.sablebutcheropt$scanning = false;
        if (!SableButcherOptConfig.isButchercraftTemptThrottleEnabled()) {
            return;
        }
        // Preserve exact calmDown countdown, active running state, and canContinueToUse() target re-checks.
        if (this.calmDown > 0 || this.isRunning || this.entity != null) {
            if (this.calmDown > 0) {
                this.sablebutcheropt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
            }
            return;
        }

        PathfinderMob mob = this.mob;
        if (mob == null) {
            return;
        }
        Level level = mob.level();
        if (level == null) {
            return;
        }

        int interval = SableButcherOptConfig.getTemptScanIntervalTicks();
        long gameTime = level.getGameTime();
        if (TemptThrottleLogic.shouldSkip(gameTime, this.sablebutcheropt$nextScanTick, interval)) {
            SableButcherOptStats.recordTemptSkip();
            cir.setReturnValue(false);
            return;
        }

        // Exact ClothingTemptGoal fast path: ClothingTemptGoal.shouldFollow only ever matches
        // Player or Monster entities, so scanning LivingEntity.class across crowded animal pens
        // wastes O(N^2) work iterating neighboring livestock.
        if (sablebutcheropt$isExactClothingTemptGoal(this)) {
            LivingEntity found = sablebutcheropt$findClothingTarget(level, mob, this.targetingConditions);
            this.entity = found;
            SableButcherOptStats.recordTemptClothingFastScan();
            if (found != null) {
                this.sablebutcheropt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
                cir.setReturnValue(true);
            } else {
                this.sablebutcheropt$nextScanTick = TemptThrottleLogic.computeNextScanTick(
                        gameTime, this.sablebutcheropt$nextScanTick, mob.getId(), interval
                );
                cir.setReturnValue(false);
            }
            return;
        }

        // Generic LivingTemptGoal or third-party subclass: execute original method and schedule on negative result.
        SableButcherOptStats.recordTemptFullScan();
        this.sablebutcheropt$scanning = true;
    }

    @Inject(method = "canUse()Z", at = @At("RETURN"))
    private void sablebutcheropt$afterCanUse(CallbackInfoReturnable<Boolean> cir) {
        if (!this.sablebutcheropt$scanning) {
            return;
        }
        this.sablebutcheropt$scanning = false;
        if (cir.getReturnValueZ()) {
            this.sablebutcheropt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
            return;
        }
        PathfinderMob mob = this.mob;
        if (mob == null) {
            return;
        }
        Level level = mob.level();
        if (level == null) {
            return;
        }
        int interval = SableButcherOptConfig.getTemptScanIntervalTicks();
        this.sablebutcheropt$nextScanTick = TemptThrottleLogic.computeNextScanTick(
                level.getGameTime(), this.sablebutcheropt$nextScanTick, mob.getId(), interval
        );
    }

    @Inject(method = "start()V", at = @At("TAIL"))
    private void sablebutcheropt$onStart(CallbackInfo ci) {
        this.sablebutcheropt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
        this.sablebutcheropt$scanning = false;
    }

    @Inject(method = "stop()V", at = @At("TAIL"))
    private void sablebutcheropt$onStop(CallbackInfo ci) {
        this.sablebutcheropt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
        this.sablebutcheropt$scanning = false;
    }

    @Unique
    private static boolean sablebutcheropt$isExactClothingTemptGoal(Object self) {
        int state = sablebutcheropt$clothingClassState;
        if (state == 0) {
            try {
                sablebutcheropt$clothingTemptGoalClass = Class.forName(
                        sablebutcheropt$CLOTHING_TEMPT_GOAL_NAME, false, self.getClass().getClassLoader()
                );
                sablebutcheropt$clothingClassState = 1;
                state = 1;
            } catch (ClassNotFoundException ignored) {
                sablebutcheropt$clothingClassState = -1;
                return false;
            }
        }
        return state == 1 && self.getClass() == sablebutcheropt$clothingTemptGoalClass;
    }

    @Unique
    private static LivingEntity sablebutcheropt$findClothingTarget(
            Level level,
            PathfinderMob mob,
            TargetingConditions conditions
    ) {
        AABB searchBox = mob.getBoundingBox().inflate(5.0d);
        double x = mob.getX();
        double y = mob.getY();
        double z = mob.getZ();

        // 1. Evaluate Players: zero-allocation level.players() loop unless Sable sub-levels touch searchBox.
        Player bestPlayer = null;
        double bestPlayerDistSqr = -1.0d;
        boolean useSubLevelSafePlayerQuery = SableButcherOptStats.isSableMixinApplied()
                && SableFastPathBridge.mightTouchSubLevel(level, searchBox);
        if (useSubLevelSafePlayerQuery) {
            bestPlayer = level.getNearestEntity(Player.class, conditions, mob, x, y, z, searchBox);
            if (bestPlayer != null) {
                bestPlayerDistSqr = bestPlayer.distanceToSqr(x, y, z);
            }
        } else {
            List<? extends Player> players = level.players();
            for (int i = 0, size = players.size(); i < size; i++) {
                Player player = players.get(i);
                if (!player.isRemoved()
                        && player.getBoundingBox().intersects(searchBox)
                        && conditions.test(mob, player)) {
                    double distSqr = player.distanceToSqr(x, y, z);
                    if (bestPlayerDistSqr == -1.0d || distSqr < bestPlayerDistSqr) {
                        bestPlayerDistSqr = distSqr;
                        bestPlayer = player;
                    }
                }
            }
        }

        // 2. Always evaluate Monsters (hits empty Monster bucket in lit farm pens; preserves BLOODLUST side effect).
        Monster bestMonster = level.getNearestEntity(Monster.class, conditions, mob, x, y, z, searchBox);
        if (bestMonster == null) {
            return bestPlayer;
        }
        if (bestPlayer == null) {
            return bestMonster;
        }
        double bestMonsterDistSqr = bestMonster.distanceToSqr(x, y, z);
        return bestPlayerDistSqr <= bestMonsterDistSqr ? bestPlayer : bestMonster;
    }
}
