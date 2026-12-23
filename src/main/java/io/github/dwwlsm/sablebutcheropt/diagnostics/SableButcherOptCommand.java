package io.github.dwwlsm.sablebutcheropt.diagnostics;

import com.mojang.brigadier.CommandDispatcher;
import io.github.dwwlsm.sablebutcheropt.SableButcherOptMod;
import io.github.dwwlsm.sablebutcheropt.config.SableButcherOptConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Registers {@code /sablebutcheropt status} and {@code /sablebutcheropt reset}.
 */
public final class SableButcherOptCommand {
    private SableButcherOptCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("sablebutcheropt")
                        .then(Commands.literal("status")
                                .executes(ctx -> sendStatus(ctx.getSource())))
                        .then(Commands.literal("reset")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> resetCounters(ctx.getSource())))
        );
    }

    private static int sendStatus(CommandSourceStack source) {
        long temptSkips = SableButcherOptStats.getTemptSkips();
        long temptClothing = SableButcherOptStats.getTemptClothingFastScans();
        long temptFull = SableButcherOptStats.getTemptFullScans();
        long temptTotal = temptSkips + temptClothing + temptFull;
        double temptSkipPct = temptTotal > 0 ? (temptSkips * 100.0d) / temptTotal : 0.0d;

        long sableEmpty = SableButcherOptStats.getSableFastPathEmptyHits();
        long sableNonInt = SableButcherOptStats.getSableFastPathNonIntersectingHits();
        long sableFall = SableButcherOptStats.getSableFallthroughs();
        long sableHits = sableEmpty + sableNonInt;
        long sableTotal = sableHits + sableFall;
        double sableHitPct = sableTotal > 0 ? (sableHits * 100.0d) / sableTotal : 0.0d;

        String msg = String.format(
                Locale.ROOT,
                "[sablebutcheropt %s] Status:\n"
                        + "  Mechanism A (Butchercraft LivingTemptGoal): config=%s, mixin=%s (mod=%s), interval=%d ticks\n"
                        + "    skips=%d (%.1f%%), clothingFastScans=%d, fullScans=%d\n"
                        + "  Mechanism B (Sable EntityGetter FastPath): config=%s, mixin=%s (mod=%s)%s\n"
                        + "    fastPathHits=%d (%.1f%%: empty=%d, nonIntersecting=%d), fallthroughs=%d\n"
                        + "  Mechanism C (Multi-Dimension Threading): held (config=%s, bootActive=%s; zero threading mixins loaded)",
                SableButcherOptMod.VERSION,
                SableButcherOptConfig.isButchercraftTemptThrottleEnabled(),
                SableButcherOptStats.isButchercraftMixinApplied(),
                SableButcherOptStats.isButchercraftPresent(),
                SableButcherOptConfig.getTemptScanIntervalTicks(),
                temptSkips,
                temptSkipPct,
                temptClothing,
                temptFull,
                SableButcherOptConfig.isSableEntityGetterFastpathEnabled(),
                SableButcherOptStats.isSableMixinApplied(),
                SableButcherOptStats.isSablePresent(),
                SableButcherOptStats.isSableRuntimeDisabled() ? " [FALLBACK DISABLED]" : "",
                sableHits,
                sableHitPct,
                sableEmpty,
                sableNonInt,
                sableFall,
                SableButcherOptConfig.isExperimentalDimThreadingConfigured(),
                SableButcherOptStats.isDimThreadingMixinApplied()
        );

        source.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int resetCounters(CommandSourceStack source) {
        SableButcherOptStats.resetCounters();
        source.sendSuccess(() -> Component.literal("[sablebutcheropt] Diagnostic counters reset."), false);
        return 1;
    }
}
