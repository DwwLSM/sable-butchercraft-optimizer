package io.github.dwwlsm.sablebutcheropt.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Common/server configuration backed by {@code config/sablebutcheropt-common.toml}.
 * Hot-path reads use cached volatile primitives updated on config load/reload.
 */
public final class SableButcherOptConfig {
    public static final String CONFIG_FILE_NAME = "sablebutcheropt-common.toml";
    public static final String KEY_EXPERIMENTAL_DIM_THREADING = "enable_experimental_dim_threading";

    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ENABLE_BUTCHERCRAFT_TEMPT_THROTTLE;
    public static final ModConfigSpec.IntValue TEMPT_SCAN_INTERVAL_TICKS;
    public static final ModConfigSpec.BooleanValue ENABLE_SABLE_ENTITY_GETTER_FASTPATH;
    public static final ModConfigSpec.BooleanValue ENABLE_EXPERIMENTAL_DIM_THREADING;
    public static final ModConfigSpec.BooleanValue DEBUG_LOG;

    private static volatile boolean butchercraftTemptThrottle = true;
    private static volatile int temptScanIntervalTicks = 10;
    private static volatile boolean sableEntityGetterFastpath = true;
    private static volatile boolean experimentalDimThreading = false;
    private static volatile boolean debugLog = false;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        ENABLE_BUTCHERCRAFT_TEMPT_THROTTLE = builder
                .comment(
                        "Enable entity-ID-staggered throttling and narrowed ClothingTemptGoal scanning for Butchercraft LivingTemptGoal.canUse().",
                        "Eliminates redundant per-tick entity-box scans across dense farm populations while keeping reaction latency <= tempt_scan_interval_ticks."
                )
                .define("enable_butchercraft_tempt_throttle", true);

        TEMPT_SCAN_INTERVAL_TICKS = builder
                .comment(
                        "Interval in game ticks between negative LivingTemptGoal scans (1-40). Default 10 ticks = 0.5 seconds.",
                        "Setting this to 1 disables negative throttling while keeping the toggle state intact."
                )
                .defineInRange("tempt_scan_interval_ticks", 10, 1, 40);

        ENABLE_SABLE_ENTITY_GETTER_FASTPATH = builder
                .comment(
                        "Enable zero-allocation fast path in Sable's SubLevelInclusiveLevelEntityGetter when a level has no active sub-levels",
                        "or when no sub-level contains or intersects the query AABB. Falls back to Sable untouched near any sub-level."
                )
                .define("enable_sable_entity_getter_fastpath", true);

        ENABLE_EXPERIMENTAL_DIM_THREADING = builder
                .comment(
                        "Boot-time gated (restart required). Multi-dimension threading is permanently HELD / unimplemented in this release line",
                        "due to verified upstream concurrency hazards (Sable/Rapier3D static stepping state, Catnip WeakHashMap, Create cross-dim managers).",
                        "Zero threading mixins, worker threads, or synchronization locks are injected."
                )
                .define(KEY_EXPERIMENTAL_DIM_THREADING, false);

        DEBUG_LOG = builder
                .comment("Enable verbose diagnostic logging during startup and runtime fallbacks.")
                .define("debug_log", false);

        SPEC = builder.build();
    }

    private SableButcherOptConfig() {
    }

    public static void syncFromSpec() {
        butchercraftTemptThrottle = ENABLE_BUTCHERCRAFT_TEMPT_THROTTLE.get();
        temptScanIntervalTicks = TEMPT_SCAN_INTERVAL_TICKS.get();
        sableEntityGetterFastpath = ENABLE_SABLE_ENTITY_GETTER_FASTPATH.get();
        experimentalDimThreading = ENABLE_EXPERIMENTAL_DIM_THREADING.get();
        debugLog = DEBUG_LOG.get();
    }

    public static boolean isButchercraftTemptThrottleEnabled() {
        return butchercraftTemptThrottle;
    }

    public static int getTemptScanIntervalTicks() {
        return temptScanIntervalTicks;
    }

    public static boolean isSableEntityGetterFastpathEnabled() {
        return sableEntityGetterFastpath;
    }

    public static boolean isExperimentalDimThreadingConfigured() {
        return experimentalDimThreading;
    }

    public static boolean isDebugLogEnabled() {
        return debugLog;
    }

    // Package-private / test override hooks
    public static void overrideForTesting(
            boolean temptThrottle,
            int scanInterval,
            boolean sableFastpath,
            boolean dimThreading,
            boolean debug
    ) {
        butchercraftTemptThrottle = temptThrottle;
        temptScanIntervalTicks = Math.max(1, Math.min(40, scanInterval));
        sableEntityGetterFastpath = sableFastpath;
        experimentalDimThreading = dimThreading;
        debugLog = debug;
    }
}
