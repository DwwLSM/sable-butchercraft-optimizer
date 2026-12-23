package io.github.dwwlsm.sablebutcheropt.diagnostics;

import java.util.concurrent.atomic.LongAdder;

/**
 * Lock-free runtime diagnostic counters and mixin activation status for {@code /sablebutcheropt status}.
 */
public final class SableButcherOptStats {
    private static final LongAdder TEMPT_SKIPS = new LongAdder();
    private static final LongAdder TEMPT_FULL_SCANS = new LongAdder();
    private static final LongAdder TEMPT_CLOTHING_FAST_SCANS = new LongAdder();

    private static final LongAdder SABLE_FASTPATH_EMPTY_HITS = new LongAdder();
    private static final LongAdder SABLE_FASTPATH_NON_INTERSECTING_HITS = new LongAdder();
    private static final LongAdder SABLE_FALLTHROUGHS = new LongAdder();

    private static volatile boolean butchercraftPresent = false;
    private static volatile boolean butchercraftMixinApplied = false;

    private static volatile boolean sablePresent = false;
    private static volatile boolean sableMixinApplied = false;
    private static volatile boolean sableRuntimeDisabled = false;

    private static volatile boolean dimThreadingBootFlag = false;
    private static volatile boolean dimThreadingMixinApplied = false;

    private SableButcherOptStats() {
    }

    public static void recordTemptSkip() {
        TEMPT_SKIPS.increment();
    }

    public static void recordTemptFullScan() {
        TEMPT_FULL_SCANS.increment();
    }

    public static void recordTemptClothingFastScan() {
        TEMPT_CLOTHING_FAST_SCANS.increment();
    }

    public static void recordSableFastPathHit(boolean emptyLevel) {
        if (emptyLevel) {
            SABLE_FASTPATH_EMPTY_HITS.increment();
        } else {
            SABLE_FASTPATH_NON_INTERSECTING_HITS.increment();
        }
    }

    public static void recordSableFallthrough() {
        SABLE_FALLTHROUGHS.increment();
    }

    public static long getTemptSkips() {
        return TEMPT_SKIPS.sum();
    }

    public static long getTemptFullScans() {
        return TEMPT_FULL_SCANS.sum();
    }

    public static long getTemptClothingFastScans() {
        return TEMPT_CLOTHING_FAST_SCANS.sum();
    }

    public static long getSableFastPathEmptyHits() {
        return SABLE_FASTPATH_EMPTY_HITS.sum();
    }

    public static long getSableFastPathNonIntersectingHits() {
        return SABLE_FASTPATH_NON_INTERSECTING_HITS.sum();
    }

    public static long getSableFallthroughs() {
        return SABLE_FALLTHROUGHS.sum();
    }

    public static void resetCounters() {
        TEMPT_SKIPS.reset();
        TEMPT_FULL_SCANS.reset();
        TEMPT_CLOTHING_FAST_SCANS.reset();
        SABLE_FASTPATH_EMPTY_HITS.reset();
        SABLE_FASTPATH_NON_INTERSECTING_HITS.reset();
        SABLE_FALLTHROUGHS.reset();
    }

    public static void setButchercraftPresent(boolean present) {
        butchercraftPresent = present;
    }

    public static boolean isButchercraftPresent() {
        return butchercraftPresent;
    }

    public static void markButchercraftMixinApplied() {
        butchercraftMixinApplied = true;
    }

    public static boolean isButchercraftMixinApplied() {
        return butchercraftMixinApplied;
    }

    public static void setSablePresent(boolean present) {
        sablePresent = present;
    }

    public static boolean isSablePresent() {
        return sablePresent;
    }

    public static void markSableMixinApplied() {
        sableMixinApplied = true;
    }

    public static boolean isSableMixinApplied() {
        return sableMixinApplied;
    }

    public static void markSableRuntimeDisabled() {
        sableRuntimeDisabled = true;
    }

    public static boolean isSableRuntimeDisabled() {
        return sableRuntimeDisabled;
    }

    public static void setDimThreadingBootFlag(boolean enabled) {
        dimThreadingBootFlag = enabled;
    }

    public static boolean isDimThreadingBootFlag() {
        return dimThreadingBootFlag;
    }

    public static void markDimThreadingMixinApplied() {
        dimThreadingMixinApplied = true;
    }

    public static boolean isDimThreadingMixinApplied() {
        return dimThreadingMixinApplied;
    }
}
