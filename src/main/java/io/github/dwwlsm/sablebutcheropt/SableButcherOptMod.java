package io.github.dwwlsm.sablebutcheropt;

import io.github.dwwlsm.sablebutcheropt.config.SableButcherOptConfig;
import io.github.dwwlsm.sablebutcheropt.diagnostics.SableButcherOptCommand;
import io.github.dwwlsm.sablebutcheropt.diagnostics.SableButcherOptStats;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(SableButcherOptMod.MOD_ID)
public final class SableButcherOptMod {
    public static final String MOD_ID = "sablebutcheropt";
    public static final String VERSION = "1.0.0";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public SableButcherOptMod(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(
                ModConfig.Type.COMMON,
                SableButcherOptConfig.SPEC,
                SableButcherOptConfig.CONFIG_FILE_NAME
        );
        modEventBus.addListener(this::onConfigLoad);
        modEventBus.addListener(this::onConfigReload);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);

        LOGGER.info(
                "[sablebutcheropt {}] Initialized (butchercraftMixin={}, sableMixin={}, dimThreadingBoot={})",
                VERSION,
                SableButcherOptStats.isButchercraftMixinApplied(),
                SableButcherOptStats.isSableMixinApplied(),
                SableButcherOptStats.isDimThreadingMixinApplied()
        );
    }

    private void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == SableButcherOptConfig.SPEC) {
            SableButcherOptConfig.syncFromSpec();
            if (SableButcherOptConfig.isDebugLogEnabled()) {
                logActiveConfig("loaded");
            }
        }
    }

    private void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == SableButcherOptConfig.SPEC) {
            SableButcherOptConfig.syncFromSpec();
            if (SableButcherOptConfig.isDebugLogEnabled()) {
                logActiveConfig("reloaded");
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        SableButcherOptCommand.register(event.getDispatcher());
    }

    private static void logActiveConfig(String stage) {
        LOGGER.info(
                "[sablebutcheropt] Config {}: temptThrottle={} (interval={}), sableFastPath={}, experimentalDimThreading={} (held)",
                stage,
                SableButcherOptConfig.isButchercraftTemptThrottleEnabled(),
                SableButcherOptConfig.getTemptScanIntervalTicks(),
                SableButcherOptConfig.isSableEntityGetterFastpathEnabled(),
                SableButcherOptConfig.isExperimentalDimThreadingConfigured()
        );
    }
}
