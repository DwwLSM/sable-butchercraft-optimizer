package io.github.dwwlsm.cpopt.mixin.butchercraft;

import io.github.dwwlsm.cpopt.compat.SableFastPathBridge;
import io.github.dwwlsm.cpopt.compat.TemptThrottleLogic;
import io.github.dwwlsm.cpopt.config.CpoptConfig;
import io.github.dwwlsm.cpopt.diagnostics.CpoptStats;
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
    private static final String CLOTHING_TEMPT_GOAL_NAME =
            "com.lance5057.butchercraft.entity.ai.ClothingTemptGoal";

    @Unique
    private static volatile int cpopt$clothingClassState = 0; // 0=unresolved, 1=resolved, -1=absent
    @Unique
    private static Class<?> cpopt$clothingTemptGoalClass = null;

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
    private long cpopt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;

    @Unique
    private boolean cpopt$scanning = false;

    @Inject(method = "canUse()Z", at = @At("HEAD"), cancellable = true)
    private void cpopt$throttleCanUse(CallbackInfoReturnable<Boolean> cir) {
        this.cpopt$scanning = false;
        if (!CpoptConfig.isButchercraftTemptThrottleEnabled()) {
            return;
        }
        // Preserve exact calmDown countdown, active running state, and canContinueToUse() target re-checks.
        if (this.calmDown > 0 || this.isRunning || this.entity != null) {
            if (this.calmDown > 0) {
                this.cpopt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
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

        int interval = CpoptConfig.getTemptScanIntervalTicks();
        long gameTime = level.getGameTime();
        if (TemptThrottleLogic.shouldSkip(gameTime, this.cpopt$nextScanTick, interval)) {
            CpoptStats.recordTemptSkip();
            cir.setReturnValue(false);
            return;
        }

        // Exact ClothingTemptGoal fast path: ClothingTemptGoal.shouldFollow only ever matches
        // Player or Monster entities, so scanning LivingEntity.class across crowded animal pens
        // wastes O(N^2) work iterating neighboring livestock.
        if (cpopt$isExactClothingTemptGoal(this)) {
            LivingEntity found = cpopt$findClothingTarget(level, mob, this.targetingConditions);
            this.entity = found;
            CpoptStats.recordTemptClothingFastScan();
            if (found != null) {
                this.cpopt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
                cir.setReturnValue(true);
            } else {
                this.cpopt$nextScanTick = TemptThrottleLogic.computeNextScanTick(
                        gameTime, this.cpopt$nextScanTick, mob.getId(), interval
                );
                cir.setReturnValue(false);
            }
            return;
        }

        // Generic LivingTemptGoal or third-party subclass: execute original method and schedule on negative result.
        CpoptStats.recordTemptFullScan();
        this.cpopt$scanning = true;
    }

    @Inject(method = "canUse()Z", at = @At("RETURN"))
    private void cpopt$afterCanUse(CallbackInfoReturnable<Boolean> cir) {
        if (!this.cpopt$scanning) {
            return;
        }
        this.cpopt$scanning = false;
        if (cir.getReturnValueZ()) {
            this.cpopt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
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
        int interval = CpoptConfig.getTemptScanIntervalTicks();
        this.cpopt$nextScanTick = TemptThrottleLogic.computeNextScanTick(
                level.getGameTime(), this.cpopt$nextScanTick, mob.getId(), interval
        );
    }

    @Inject(method = "start()V", at = @At("TAIL"))
    private void cpopt$onStart(CallbackInfo ci) {
        this.cpopt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
        this.cpopt$scanning = false;
    }

    @Inject(method = "stop()V", at = @At("TAIL"))
    private void cpopt$onStop(CallbackInfo ci) {
        this.cpopt$nextScanTick = TemptThrottleLogic.UNSCHEDULED;
        this.cpopt$scanning = false;
    }

    @Unique
    private static boolean cpopt$isExactClothingTemptGoal(Object self) {
        int state = cpopt$clothingClassState;
        if (state == 0) {
            try {
                cpopt$clothingTemptGoalClass = Class.forName(
                        CLOTHING_TEMPT_GOAL_NAME, false, self.getClass().getClassLoader()
                );
                cpopt$clothingClassState = 1;
                state = 1;
            } catch (ClassNotFoundException ignored) {
                cpopt$clothingClassState = -1;
                return false;
            }
        }
        return state == 1 && self.getClass() == cpopt$clothingTemptGoalClass;
    }

    @Unique
    private static LivingEntity cpopt$findClothingTarget(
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
        boolean useSubLevelSafePlayerQuery = CpoptStats.isSableMixinApplied()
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
