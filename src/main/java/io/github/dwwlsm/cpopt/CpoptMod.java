package io.github.dwwlsm.cpopt;

import io.github.dwwlsm.cpopt.config.CpoptConfig;
import io.github.dwwlsm.cpopt.diagnostics.CpoptCommand;
import io.github.dwwlsm.cpopt.diagnostics.CpoptStats;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(CpoptMod.MOD_ID)
public final class CpoptMod {
    public static final String MOD_ID = "cpopt";
    public static final String VERSION = "0.1.0";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public CpoptMod(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, CpoptConfig.SPEC, CpoptConfig.CONFIG_FILE_NAME);
        modEventBus.addListener(this::onConfigLoad);
        modEventBus.addListener(this::onConfigReload);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);

        LOGGER.info(
                "[cpopt {}] Initialized (butchercraftMixin={}, sableMixin={}, dimThreadingBoot={})",
                VERSION,
                CpoptStats.isButchercraftMixinApplied(),
                CpoptStats.isSableMixinApplied(),
                CpoptStats.isDimThreadingMixinApplied()
        );
    }

    private void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == CpoptConfig.SPEC) {
            CpoptConfig.syncFromSpec();
            if (CpoptConfig.isDebugLogEnabled()) {
                logActiveConfig("loaded");
            }
        }
    }

    private void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == CpoptConfig.SPEC) {
            CpoptConfig.syncFromSpec();
            if (CpoptConfig.isDebugLogEnabled()) {
                logActiveConfig("reloaded");
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        CpoptCommand.register(event.getDispatcher());
    }

    private static void logActiveConfig(String stage) {
        LOGGER.info(
                "[cpopt] Config {}: temptThrottle={} (interval={}), sableFastPath={}, experimentalDimThreading={}",
                stage,
                CpoptConfig.isButchercraftTemptThrottleEnabled(),
                CpoptConfig.getTemptScanIntervalTicks(),
                CpoptConfig.isSableEntityGetterFastpathEnabled(),
                CpoptConfig.isExperimentalDimThreadingConfigured()
        );
    }
}
