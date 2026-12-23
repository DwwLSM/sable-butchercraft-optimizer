package io.github.dwwlsm.cpopt.diagnostics;

import com.mojang.brigadier.CommandDispatcher;
import io.github.dwwlsm.cpopt.CpoptMod;
import io.github.dwwlsm.cpopt.config.CpoptConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Registers {@code /cpopt status} and {@code /cpopt reset}.
 */
public final class CpoptCommand {
    private CpoptCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("cpopt")
                        .then(Commands.literal("status")
                                .executes(ctx -> sendStatus(ctx.getSource())))
                        .then(Commands.literal("reset")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> resetCounters(ctx.getSource())))
        );
    }

    private static int sendStatus(CommandSourceStack source) {
        long temptSkips = CpoptStats.getTemptSkips();
        long temptClothing = CpoptStats.getTemptClothingFastScans();
        long temptFull = CpoptStats.getTemptFullScans();
        long temptTotal = temptSkips + temptClothing + temptFull;
        double temptSkipPct = temptTotal > 0 ? (temptSkips * 100.0d) / temptTotal : 0.0d;

        long sableEmpty = CpoptStats.getSableFastPathEmptyHits();
        long sableNonInt = CpoptStats.getSableFastPathNonIntersectingHits();
        long sableFall = CpoptStats.getSableFallthroughs();
        long sableHits = sableEmpty + sableNonInt;
        long sableTotal = sableHits + sableFall;
        double sableHitPct = sableTotal > 0 ? (sableHits * 100.0d) / sableTotal : 0.0d;

        String msg = String.format(
                Locale.ROOT,
                "[cpopt %s] Status:\n"
                        + "  Mechanism A (Butchercraft LivingTemptGoal): config=%s, mixin=%s (mod=%s), interval=%d ticks\n"
                        + "    skips=%d (%.1f%%), clothingFastScans=%d, fullScans=%d\n"
                        + "  Mechanism B (Sable EntityGetter FastPath): config=%s, mixin=%s (mod=%s)%s\n"
                        + "    fastPathHits=%d (%.1f%%: empty=%d, nonIntersecting=%d), fallthroughs=%d\n"
                        + "  Mechanism C (Experimental Dim Threading): config=%s, bootActive=%s (zero threading mixins loaded)",
                CpoptMod.VERSION,
                CpoptConfig.isButchercraftTemptThrottleEnabled(),
                CpoptStats.isButchercraftMixinApplied(),
                CpoptStats.isButchercraftPresent(),
                CpoptConfig.getTemptScanIntervalTicks(),
                temptSkips,
                temptSkipPct,
                temptClothing,
                temptFull,
                CpoptConfig.isSableEntityGetterFastpathEnabled(),
                CpoptStats.isSableMixinApplied(),
                CpoptStats.isSablePresent(),
                CpoptStats.isSableRuntimeDisabled() ? " [FALLBACK DISABLED]" : "",
                sableHits,
                sableHitPct,
                sableEmpty,
                sableNonInt,
                sableFall,
                CpoptConfig.isExperimentalDimThreadingConfigured(),
                CpoptStats.isDimThreadingMixinApplied()
        );

        source.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int resetCounters(CommandSourceStack source) {
        CpoptStats.resetCounters();
        source.sendSuccess(() -> Component.literal("[cpopt] Diagnostic counters reset."), false);
        return 1;
    }
}
