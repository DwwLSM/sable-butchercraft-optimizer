# Sable & Butchercraft Optimizer

A focused, zero-cost **NeoForge 1.21.1** server-tick performance patch specifically targeting verified server-thread bottlenecks in **Butchercraft** and **Sable** — without altering gameplay mechanics, physics accuracy, world saves, or client visuals.

- **Minecraft**: `1.21.1`
- **Mod Loader**: NeoForge `21.1.268+` (FML `4.0.45`, Java 21 bytecode, tested on JDK 21 & JDK 25)
- **Mod ID**: `sablebutcheropt`
- **Side**: Server-first (works on dedicated servers and integrated singleplayer servers; safe on clients with zero rendering or visual changes)
- **License**: [`DwwLSM-NC`](LICENSE)

---

## Why This Mod Exists

This mod was born purely out of personal frustration. While playing a heavily customized ~170-mod NeoForge 1.21.1 survival pack, the world still felt painfully sluggish (~48 ms MSPT, constantly flirting with TPS drops) *even after* installing every mainstream optimizer (Lithium, ModernFix, FerriteCore, Sodium, EntityCulling, MoreCulling, ImmediatelyFast, BadOptimizations, Noisium, Alternate Current) and upgrading the entire loader stack.

Running Spark exposed that a surprising chunk of the remaining server tick budget wasn't coming from giant factories or complex worldgen — it was being burned inside just two mods (**Butchercraft** and **Sable**) doing completely avoidable per-tick work. Rather than living with the lag, I wrote this small, surgical patch to fix my own playthrough and published it here for anyone else stuck running these two mods.

---

## Who Needs This — and Who Doesn't

- **Vanilla-only worlds gain 0% benefit.** This mod does not touch vanilla tick loops, chunk loading, or general entity AI. Its mixins are gated at bootstrap via `IMixinConfigPlugin` and only activate when `butchercraft` and/or `sable` are installed.
- **If you run `butchercraft` (2.x)** — especially with animal farms or livestock near your base — Mechanism A eliminates its brute-force entity-scanning tax.
- **If you run `sable` (2.x)** — e.g., as the physics library underneath Create Aeronautics or other sub-level mods — Mechanism B eliminates Sable's per-query allocation overhead on the ~98% of queries nowhere near a sub-level, which **indirectly accelerates *every* entity query server-wide** (`Level.getEntities` / `getNearestEntity`, mob AI, collisions, projectiles, hoppers, etc.) that Sable otherwise intercepts.
- **Zero save risk**: Makes zero modifications to chunks, blocks, entity NBT, or `level.dat`. Adding or removing the mod leaves existing worlds completely untouched.

---

## What Butchercraft & Sable Got Wrong (Bytecode & Spark Postmortem)

Both optimizations are grounded in direct bytecode disassembly (`javap -p -c`) and live Spark call-tree profiling:

### 1. Butchercraft (`LivingTemptGoal.canUse`) — Brute-Force Entity Scanning for Gimmick Armor
Butchercraft attaches `ClothingTemptGoal` (a subclass of `LivingTemptGoal`) to every Cow, Pig, Sheep, Goat, Chicken, and Rabbit in the world so livestock react to novelty animal-hide clothing or tempt items.

Instead of doing something sensible, every single farm animal runs an **unthrottled `Level.getNearestEntity(LivingEntity.class, ...)` box scan** across a 10×10×10 volume on every goal evaluation — iterating through `EntitySectionStorage` and checking *every neighboring cow, pig, sheep, and chicken* ($O(N^2)$ in crowded pens) just to see if someone nearby is wearing a cow hood.

- On a modest survival base, that single lazily written predicate burned **5.39% of the entire server thread** (and up to **7.10%** on earlier captures) — an order of magnitude slower than vanilla `TemptGoal`.
- Once patched with entity-ID-staggered evaluation and an exact narrowed `Player` + `Monster` check, a real survival benchmark recorded **8.21M skipped scans, 2.05M fast-path scans, and `0` full scans**, collapsing `LivingTemptGoal.canUse` from **5.39% → 0.18%** (**−96.7%**) with zero gameplay difference.

### 2. Sable (`SubLevelInclusiveLevelEntityGetter` & `SubLevelPhysicsSystem`) — Paying the Sub-Level Tax on Everything, Everywhere
Sable wraps the entire world's `LevelEntityGetter` in `SubLevelInclusiveLevelEntityGetter`. On **every single entity AABB query** anywhere in the server, it eagerly allocates `Vec3`, two `BoundingBox3d` instances, a `Matrix4d`, and a `ListBackedFilterIterator` to check sub-level transforms — even when the dimension has **zero sub-levels** or the query box is hundreds of blocks away from any contraption.

- In a real modded survival world with active physics contraptions in the Overworld, **97.8% of all entity queries (`52.54M` out of `53.71M` calls)** occurred either in a dimension with zero sub-levels or completely outside any sub-level's bounding box.
- Worse, bytecode inspection during our concurrency audit revealed that `SubLevelPhysicsSystem.tick()` runs **unconditionally on every dimension every tick** — even empty dimensions with `0` sub-levels — while mutating two process-wide, non-`ThreadLocal` static fields (`IN_PHYSICS_STEP` and `currentlySteppingSystem`) around native Rust `Rapier3D.step()` calls. That textbook thread-unsafety anti-pattern makes safe multi-dimension server ticking impossible without risking `IllegalStateException` or native JVM crashes (see the concurrency audit below).

---

## How the Patch Works (`v1.0.0`)

### Mechanism A — Staggered Throttling & Narrowed Scanning for Butchercraft `LivingTemptGoal`
- **Zero-Parity-Lock Entity-ID Staggering**: Vanilla `Mob.serverAiStep()` evaluates `goalSelector.tick()` only when `(tickCount + mobId) % 2 == 0`, so a naive `(gameTime + mobId) % 10 == 0` check would permanently parity-lock ~50% of animals. Instead, negative scan results schedule a monotonic `nextScanTick` with one-time initial stagger (`1 + floorMod(mob.getId(), interval)`), spreading herd scans uniformly across ticks while guaranteeing worst-case reaction latency ≤ `tempt_scan_interval_ticks` (default `10` ticks = `0.5 s`).
- **Exact Narrowed `ClothingTemptGoal` Query**: Because `ClothingTemptGoal.shouldFollow` only ever matches `Player` or `Monster` entities, scheduled scans query `Player` (via a zero-allocation `level.players()` loop when no Sable sub-level touches `searchBox`, falling back to `getNearestEntity(Player.class, ...)` near sub-levels) and `Monster` (hitting the empty `Monster` bucket in lit pens while preserving `butchercraft:blood_lust` and exact nearest-target parity).
- **Full Mechanics Parity**: Active/running goals (`isRunning || entity != null`) and `calmDown > 0` countdowns are never throttled; cached state resets cleanly on `start()` and `stop()`.

### Mechanism B — Zero-Allocation Fast Path for Sable `SubLevelInclusiveLevelEntityGetter`
- Preserves Sable's `MAX_GET_SIDE_LENGTH` (`100000.0`) guard unchanged.
- Performs a pure zero-allocation $O(1)$ empty-dimension check via `SubLevelContainer.getContainer(level).getLoadedCount() == 0`.
- Even when physics sub-levels are active elsewhere in the dimension, checks `container.getPlot(centerChunkX, centerChunkZ)` (without allocating `Vec3`) and `subLevel.boundingBox().intersects(aabb)` via an indexed loop. Whenever provably no sub-level contains or intersects the query box, delegates straight to `delegate.get(...)`; near or inside any sub-level, falls through to Sable's original implementation untouched.
- Wrapped in a log-once circuit-breaker (`try/catch (LinkageError | RuntimeException)`) so future Sable API changes degrade safely without crashing.

### Optional Dependency Resilience
Both mixins are gated in `SableButcherOptMixinPlugin` (`IMixinConfigPlugin`) via `LoadingModList` + bytecode verification with zero hard `.class` references to optional mods. Removing `butchercraft` or `sable` disables only the corresponding mechanism with a single startup log entry and zero crashes.

---

## Verified Benchmarks (Public Spark Profiles)

### 1. Full ~170-Mod Survival Pack A/B Verification (NeoForge `21.1.268`)
**Test setup**: Same-machine controlled A/B comparison on a full ~170-mod NeoForge `21.1.268` survival pack (Butchercraft `2.6.5`, Sable `2.0.7`, Create `6.0.10`, Create Aeronautics `1.3.3`, Lithium `0.15.4`, identical standing spot and visual settings), **2× 60 s** Spark captures after **≥ 2 min** JIT warm-up.

| Metric | Control (no optimizer) | With `sablebutcheropt` | Delta |
|---|---|---|---|
| **Public Spark Profiles (60 s)** | [Control #1](https://spark.lucko.me/xx67SGuV3y) · [Control #2](https://spark.lucko.me/naFG7RuwQj) | [Optimized #1](https://spark.lucko.me/QjLsYMUMfE) · [Optimized #2](https://spark.lucko.me/zzsdw34xIg) | — |
| **MSPT 1m Mean** | `41.38 ms` | **`38.45 ms`** | **−7.08% (−2.93 ms/tick)** |
| **MSPT 1m P95** | `64.01 ms` | **`60.48 ms`** | **−5.53% (−3.53 ms/tick)** |
| **5m TPS** | — | **`19.99996`** | Full 20 TPS |
| **G1 Old GC count** | — | **`0`** | Zero Old GC |
| **`LivingTemptGoal.canUse` share** | `5.39%` | **`0.18%`** | **−96.7%** |
| **`SubLevelInclusiveLevelEntityGetter.get` share** | `8.12%` | **`6.65%`** | **−18.1%** |

Diagnostic counters from the signed-off run:
- **Mechanism A**: `8,213,553` skips, `2,055,230` clothing fast scans, `0` full scans.
- **Mechanism B**: `52,542,792` zero-allocation fast-path hits (`97.8%`), `1,165,633` safe sub-level fallthroughs.
- **Stability**: `0` warnings/errors, `0` crashes, animal tempt response verified within ≤ 0.5 s, active Create Aeronautics contraptions/sub-levels stable.

### 2. Controlled Dedicated-Server A/B Benchmark (NeoForge `21.1.268`, JDK `25.0.2`, `6144 MB` G1GC)
**Test setup**: Dedicated NeoForge `21.1.268` server loaded with `butchercraft-2.6.5`, `sable-2.0.7` (with bundled Veil `4.6.0` & Rapier), `create-6.0.10`, `create-aeronautics-bundled-1.3.3`, `lithium-0.15.4`, and `spark-1.10.124` on an identical world snapshot containing **402 farm animals** + **1 active Sable physics sub-level** (2-minute JIT warm-up + 2× 60 s captures):

| Metric (2-capture average) | Baseline (toggles `false`) | Optimized (toggles `true`) | Delta |
|---|---|---|---|
| **Public Spark Profiles (60 s)** | [Capture 1](https://spark.lucko.me/vB7xNJTTDF) · [Capture 2](https://spark.lucko.me/Dq3IeMvRcB) | [Capture 1](https://spark.lucko.me/GXONMbzWMI) · [Capture 2](https://spark.lucko.me/ESxIORoryK) | — |
| **MSPT 1m Mean** | `10.93 ms` | **`7.77 ms`** | **−28.9% (−3.17 ms/tick)** |
| **MSPT 1m Median** | `9.40 ms` | **`6.82 ms`** | **−27.4% (−2.58 ms/tick)** |
| **MSPT 1m P95** | `21.51 ms` | **`15.28 ms`** | **−29.0% (−6.24 ms/tick)** |
| **G1 Young GC avg pause** | `11.67 ms` | **`7.09 ms`** | **−39.2%** |
| **`LivingTemptGoal.canUse` (% of `tickServer`)** | `9.42%` (`1,594 ms/min`) | **`0.42%`** (`74 ms/min`) | **−95.4% (21.5× faster)** |
| **`SubLevelInclusiveLevelEntityGetter.get` (% of `tickServer`)** | `11.57%` (`1,940 ms/min`) | **`3.95%`** (`700 ms/min`) | **−63.9%** |
| **`EntitySectionStorage.forEachAccessibleNonEmptySection`** | `11.83%` (`1,984 ms/min`) | **`4.25%`** (`752 ms/min`) | **−62.1%** |
| **Optimizer self-time** | `0.00%` | **`0.00%`** (`0.0 ms`) | Zero overhead |

---

## Why Multi-Dimension Threading Is Explicitly Held

During development, we also audited **Zero-Cost Adaptive Multi-Dimension Threading** (a clean replacement for DimThread) by disassembling NeoForge `21.1.268`, Sable `2.0.7` (+ Rapier), Create `6.0.10` (+ Catnip), and Create Aeronautics `1.3.3`. The audit hit a **hard circuit-breaker**, and multi-dimension threading is **permanently held for this release line** (`enable_experimental_dim_threading = false`; zero threading mixins, worker threads, or locks exist):

1. **Sable `2.0.7` / `Rapier3D`**: `SubLevelPhysicsSystem.tick()` runs unconditionally on every dimension (even dimensions with `0` sub-levels) and mutates two process-wide non-`ThreadLocal` statics (`IN_PHYSICS_STEP` and `currentlySteppingSystem`). Concurrent ticks across two dimensions race on both fields, risking `IllegalStateException` in `getCurrentlySteppingSystem()` or re-entrant native `Rapier3D.wakeUpObject()` calls during `Rapier3D.step()`.
2. **Catnip `WorldAttached<T>` (`WeakHashMap`)**: Called every tick by Create (`ContraptionHandler`, `CapabilityMinecartController`, `CouplingPhysics`, `LinkedControllerServerHandler`, `ControlsServerHandler`), Create Aeronautics (`BalloonMap.MAP`), and Simulated (`ServerLevelRopeManager`, `LaunchedPlungerServerHandler`). Even `WeakHashMap.get()` mutates internal buckets via `expungeStaleEntries()`, making concurrent cross-dimension lookups fundamentally unsafe.
3. **Create `6.0.10` Cross-Dimension Managers**: `TorquePropagator.networks` (`HashMap`), `GlobalLogisticsManager` (`HashMap` + `HashSet` + promise queues), `RedstoneLinkNetworkHandler.connections` (`IdentityHashMap` of unsynchronized maps/sets iterated across all dimensions), and `GlobalRailwayManager.tick()` (querying other `ServerLevel`s from Overworld's `LevelTickEvent.Post`) risk `ConcurrentModificationException` and silent logistics/train save corruption.
4. **Create Aeronautics `1.3.3`**: `LevititeCrystallizerManager` mutates a static `HashMap` (`tickers`) and a single dimension-less `ArrayList` (`queuedTickers`) on every dimension's `LevelTickEvent.Post`.
5. **NeoForge `21.1.268` `ServerChunkCache` & Mod `EventBus` Surface**: While `EventBus.post()` dispatch plumbing itself is thread-safe, `ServerChunkCache` (`mainThreadProcessor` blocking deadlocks / unsynchronized `lastChunkPos[4]` / `ChunkMap` lock tax), `ServerScoreboard`, shared Overworld `DimensionDataStorage`, `Entity`/`ServerPlayer.changeDimension`, and ~170 unsynchronized mod tick listeners assume strict single-threaded server-tick serialization.

---

## Installation

1. Download `sablebutcheropt-1.21.1-1.0.0.jar` from [Releases](https://github.com/DwwLSM/sable-butchercraft-optimizer/releases).
2. Drop it into your server (or client/singleplayer) `mods/` folder alongside NeoForge `21.1.268+` (Minecraft `1.21.1`).
3. Start the server/game; `config/sablebutcheropt-common.toml` is generated automatically with recommended defaults.

---

## Configuration (`config/sablebutcheropt-common.toml`)

| Key | Default | Range / Type | Description |
|---|---|---|---|
| `enable_butchercraft_tempt_throttle` | `true` | `boolean` | Enables Mechanism A (`LivingTemptGoal` staggered throttling & narrowed `ClothingTemptGoal` scan). |
| `tempt_scan_interval_ticks` | `10` | `1..40` | Ticks between negative tempt scans (`10` ticks = `0.5 s`; `1` disables negative throttling). |
| `enable_sable_entity_getter_fastpath` | `true` | `boolean` | Enables Mechanism B (zero-allocation Sable entity-getter fast path). |
| `enable_experimental_dim_threading` | `false` | `boolean` | Boot-time gated (restart required). **Permanently held** for this release line after concurrency audit; injects zero threading mixins, threads, or locks. |
| `debug_log` | `false` | `boolean` | Enables verbose config load/reload diagnostic logging. |

All active optimization toggles support live hot-reload.

### Commands
- `/sablebutcheropt status` — Displays active config toggles, mixin status, Mechanism A skip/scan counts, Mechanism B empty-level vs. non-intersecting fast-path hits and sub-level fallthroughs, and Mechanism C hold status.
- `/sablebutcheropt reset` (OP level 2) — Resets runtime diagnostic counters for clean benchmark windows.

---

## Building from Source

Requires **JDK 21** (zero private jars or credentials required):

```bash
./gradlew build
```

Output JAR: `build/libs/sablebutcheropt-1.21.1-1.0.0.jar`

---

## License

Licensed under the [**DwwLSM Non-Commercial License (`DwwLSM-NC`)**](LICENSE).
- Non-commercial use, modification, and non-commercial modpack inclusion are permitted.
- Third-party commercial use is prohibited without explicit written permission from DwwLSM.
- AI/ML model training is permitted **except** by Anthropic / for Anthropic Claude models.
- The Author (DwwLSM) retains full commercial and advertising rights.
