package io.github.dwwlsm.cpopt.mixin;

import io.github.dwwlsm.cpopt.config.BootConfigReader;
import io.github.dwwlsm.cpopt.config.CpoptConfig;
import io.github.dwwlsm.cpopt.diagnostics.CpoptStats;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Set;

/**
 * Gates optional mod mixins ({@code butchercraft}, {@code sable}) and any boot-time-gated
 * experimental threading mixins without hard {@code .class} references to optional mods.
 */
public final class CpoptMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger("cpopt");

    private static final String MIXIN_BUTCHERCRAFT_TEMPT = "butchercraft.LivingTemptGoalMixin";
    private static final String MIXIN_SABLE_ENTITY_GETTER = "sable.SubLevelInclusiveLevelEntityGetterMixin";
    private static final String SABLE_CONTAINER_CLASS = "dev.ryanhcode.sable.api.sublevel.SubLevelContainer";

    private boolean butchercraftLoaded;
    private boolean sableLoaded;
    private boolean experimentalDimThreadingEnabled;

    @Override
    public void onLoad(String mixinPackage) {
        this.butchercraftLoaded = isModPresent("butchercraft");
        this.sableLoaded = isModPresent("sable");
        this.experimentalDimThreadingEnabled = readExperimentalThreadingBootFlag();

        CpoptStats.setButchercraftPresent(this.butchercraftLoaded);
        CpoptStats.setSablePresent(this.sableLoaded);
        CpoptStats.setDimThreadingBootFlag(this.experimentalDimThreadingEnabled);

        if (!this.butchercraftLoaded) {
            LOGGER.info("[cpopt] Optional mod 'butchercraft' not found; Mechanism A (LivingTemptGoal throttle) disabled gracefully.");
        }
        if (!this.sableLoaded) {
            LOGGER.info("[cpopt] Optional mod 'sable' not found; Mechanism B (SubLevelInclusiveLevelEntityGetter fast path) disabled gracefully.");
        }
        if (this.experimentalDimThreadingEnabled) {
            LOGGER.info("[cpopt] Boot config flag enable_experimental_dim_threading=true detected (Phase 2 threading is not included in v0.1.0; zero threading mixins loaded).");
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(MIXIN_BUTCHERCRAFT_TEMPT)) {
            if (!this.butchercraftLoaded) {
                return false;
            }
            if (!hasTargetBytecode(targetClassName)) {
                LOGGER.warn("[cpopt] Mod 'butchercraft' is loaded, but target class {} was not found; skipping Mechanism A mixin.", targetClassName);
                return false;
            }
            CpoptStats.markButchercraftMixinApplied();
            LOGGER.info("[cpopt] Enabling Mechanism A mixin on {}", targetClassName);
            return true;
        }

        if (mixinClassName.endsWith(MIXIN_SABLE_ENTITY_GETTER)) {
            if (!this.sableLoaded) {
                return false;
            }
            if (!hasTargetBytecode(targetClassName) || !hasTargetBytecode(SABLE_CONTAINER_CLASS)) {
                LOGGER.warn("[cpopt] Mod 'sable' is loaded, but expected Sable 2.x classes ({} / {}) were not found; skipping Mechanism B mixin.",
                        targetClassName, SABLE_CONTAINER_CLASS);
                return false;
            }
            CpoptStats.markSableMixinApplied();
            LOGGER.info("[cpopt] Enabling Mechanism B mixin on {}", targetClassName);
            return true;
        }

        if (mixinClassName.contains(".threading.")) {
            return this.experimentalDimThreadingEnabled;
        }

        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    private static boolean isModPresent(String modId) {
        try {
            LoadingModList modList = LoadingModList.get();
            return modList != null && modList.getModFileById(modId) != null;
        } catch (Throwable t) {
            LOGGER.warn("[cpopt] Unable to query LoadingModList for '{}': {}", modId, t.toString());
            return false;
        }
    }

    private static boolean hasTargetBytecode(String className) {
        try {
            return MixinService.getService().getBytecodeProvider().getClassNode(className) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean readExperimentalThreadingBootFlag() {
        Path configPath;
        try {
            configPath = FMLPaths.CONFIGDIR.get().resolve(CpoptConfig.CONFIG_FILE_NAME);
        } catch (Throwable ignored) {
            configPath = Paths.get("config", CpoptConfig.CONFIG_FILE_NAME);
        }
        return BootConfigReader.readBoolean(configPath, CpoptConfig.KEY_EXPERIMENTAL_DIM_THREADING, false);
    }
}
