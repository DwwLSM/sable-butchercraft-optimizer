# Create+ 1.21.1 Tick Optimizer (`cpopt`)

Lightweight, server-first **NeoForge 1.21.1** tick optimizer designed to eliminate mod-internal server-thread bottlenecks in Create+ / Create Aeronautics modpacks without altering gameplay mechanics, world saves, or client visuals.

- **Minecraft**: `1.21.1`
- **Mod Loader**: NeoForge `21.1.268+` (FML `4.0.45`, Java 21 bytecode, tested on JDK 21 & JDK 25)
- **Mod ID**: `cpopt`
- **Side**: Server-first (works on dedicated servers and integrated singleplayer servers; safe to install on clients with zero rendering or visual changes)
- **License**: [`DwwLSM-NC`](LICENSE)

---

## Optimizations (`v0.1.0`)

### Mechanism A — Staggered Throttling & Narrowed Scanning for Butchercraft `LivingTemptGoal`
- **Target**: `com.lance5057.butchercraft.entity.ai.LivingTemptGoal.canUse()` (and its `ClothingTemptGoal` subclass, attached by Butchercraft to every Cow, Pig, Sheep, Goat, Chicken, and Rabbit).
- **Root cause**: On every `GoalSelector` evaluation cycle, each livestock mob calls `Level.getNearestEntity(LivingEntity.class, ...)` across a 10×10×10 box, iterating every neighboring farm animal ($O(N^2)$ in dense pens) through Sable's entity getter and `EntitySectionStorage`.
- **Optimization**:
  1. **Zero-Parity-Lock Entity-ID Staggering**: Negative scan results are cached using a monotonic `nextScanTick` schedule with initial per-entity stagger (`1 + floorMod(mob.getId(), interval)`), distributing scans uniformly across ticks while avoiding parity lock against `Mob.serverAiStep()`'s 2-tick cadence. Worst-case reaction latency stays ≤ `tempt_scan_interval_ticks` (default `10` ticks = 0.5 s).
  2. **Exact Narrowed `ClothingTemptGoal` Query**: On scheduled scan ticks for `ClothingTemptGoal`, scans only `Player` (zero-allocation `level.players()` loop when no Sable sub-level touches the search box, falling back to `getNearestEntity(Player.class, ...)` near sub-levels) and `Monster` (hitting the empty `Monster` bucket in lit farm pens while preserving `BLOODLUST` and exact nearest-target parity).
  3. **Full Mechanics Parity**: Active/running goals (`isRunning || entity != null`) and `calmDown > 0` ticks are never throttled; cache state resets on `start()` and `stop()`.

### Mechanism B — Zero-Allocation Fast Path for Sable `SubLevelInclusiveLevelEntityGetter`
- **Target**: `dev.ryanhcode.sable.util.SubLevelInclusiveLevelEntityGetter.get(AABB, Consumer)` and `get(EntityTypeTest, AABB, AbortableIterationConsumer)`.
- **Root cause**: Every entity AABB query allocates `Vec3`, two `BoundingBox3d` instances, `Matrix4d`, and a filtered iterator even when a dimension has zero loaded sub-levels or when no sub-level is anywhere near the query box.
- **Optimization**:
  1. Preserves Sable's `MAX_GET_SIDE_LENGTH` (`100000.0`) guard unchanged.
  2. Performs a pure zero-allocation $O(1)$ check via `SubLevelContainer.getContainer(level).getLoadedCount() == 0`.
  3. Even when Create Aeronautics ships / Sable sub-levels are active elsewhere in the dimension, checks `container.getPlot(centerChunkX, centerChunkZ)` (without allocating `Vec3`) and `subLevel.boundingBox().intersects(aabb)` via an indexed loop. Whenever provably no sub-level contains or intersects the query box, delegates directly to `delegate.get(...)`; near or inside any sub-level, falls through to Sable's original implementation untouched.
  4. Guarded by a log-once circuit-breaker fallback (`try/catch (LinkageError | RuntimeException)`) for resilience across future Sable updates.

### Optional Dependency Resilience
Both mixins are gated at bootstrap in `CpoptMixinPlugin` (`IMixinConfigPlugin`) via `LoadingModList` + bytecode verification with no hard `.class` references. Removing `butchercraft` or `sable` disables only the corresponding mechanism with a single startup log entry and zero crashes.

---

## Installation

1. Download `cpopt-1.21.1-0.1.0.jar` from [Releases](https://github.com/DwwLSM/create-plus-tick-optimizer/releases).
2. Drop it into your server (or client/singleplayer) `mods/` directory alongside NeoForge `21.1.268+` (MC `1.21.1`).
3. Start the game/server; `config/cpopt-common.toml` is generated automatically with recommended defaults.

Adding or removing `cpopt` makes **zero** modifications to chunks, blocks, entity NBT, or `level.dat`.

---

## Configuration (`config/cpopt-common.toml`)

| Key | Default | Range / Type | Description |
|---|---|---|---|
| `enable_butchercraft_tempt_throttle` | `true` | `boolean` | Enables Mechanism A (`LivingTemptGoal` staggered throttling & narrowed `ClothingTemptGoal` scan). |
| `tempt_scan_interval_ticks` | `10` | `1..40` | Ticks between negative tempt scans (`10` ticks = `0.5 s`; `1` disables negative throttling). |
| `enable_sable_entity_getter_fastpath` | `true` | `boolean` | Enables Mechanism B (zero-allocation Sable entity-getter fast path). |
| `enable_experimental_dim_threading` | `false` | `boolean` | Boot-time gated via `IMixinConfigPlugin` (restart required). **Held** after Phase 2 concurrency safety audit (see below); when `false`, zero threading mixins, threads, or locks exist. |
| `debug_log` | `false` | `boolean` | Enables verbose config load/reload diagnostic logging. |

Config toggles support live hot-reload (except `enable_experimental_dim_threading`, which is strictly boot-time gated).

### Commands
- `/cpopt status` — Displays active config toggles, mixin status, Mechanism A skip/scan counts, Mechanism B empty-level vs. non-intersecting fast-path hits and sub-level fallthroughs, and Mechanism C boot status.
- `/cpopt reset` (OP level 2) — Resets runtime diagnostic counters for clean benchmark windows.

---

## Benchmarks (Public Spark Profiles)

### Full Modpack A/B Verification (NeoForge `21.1.268`, ~170-Mod Create+ Stack)
**Test setup**: Same-machine controlled A/B comparison on the full ~170-mod Create+ `1.21.1` stack (NeoForge `21.1.268`, Create `6.0.10`, Create Aeronautics `1.3.3`, Sable `2.0.7`, Butchercraft `2.6.5`, Lithium `0.15.4`, identical visual settings and standing position), **2× 60 s** Spark server captures after **≥ 2 min** JIT warm-up.

| Metric | Control (no `cpopt`) | Optimized (`cpopt v0.1.0`) | Delta |
|---|---|---|---|
| **Public Spark Profiles (60 s)** | [Run A #1](https://spark.lucko.me/xx67SGuV3y) · [Run A #2](https://spark.lucko.me/naFG7RuwQj) | [Run B #1](https://spark.lucko.me/QjLsYMUMfE) · [Run B #2](https://spark.lucko.me/zzsdw34xIg) | — |
| **MSPT 1m Mean** | `41.38 ms` | **`38.45 ms`** | **−7.08% (−2.93 ms/tick)** |
| **MSPT 1m P95** | `64.01 ms` | **`60.48 ms`** | **−5.53% (−3.53 ms/tick)** |
| **5m TPS** | — | **`19.99996`** | Full 20 TPS |
| **G1 Old GC count** | — | **`0`** | Zero Old GC |
| **`LivingTemptGoal.canUse` share** | `5.39%` | **`0.18%`** | **−96.7%** |
| **`SubLevelInclusiveLevelEntityGetter.get` share** | `8.12%` | **`6.65%`** | **−18.1%** |

During the signed-off Run B session, `/cpopt status` recorded:
- **Mechanism A**: `8,213,553` skips, `2,055,230` narrowed clothing scans, `0` full scans.
- **Mechanism B**: `52,542,792` zero-allocation fast-path hits (`97.8%`), `1,165,633` safe sub-level fallthroughs.
- **Stability & parity**: `0` cpopt/Mixin warnings or errors, `0` crashes, animal tempt reactivity verified within ≤ 0.5 s, Create Aeronautics contraptions and sub-levels stable.

### Controlled Dedicated-Server A/B Benchmark (NeoForge `21.1.268`, JDK `25.0.2`, `6144 MB` G1GC)
**Test setup**: Dedicated NeoForge `21.1.268` server loaded with `butchercraft-2.6.5`, `sable-2.0.7` (with bundled Veil `4.6.0` & Rapier), `create-6.0.10`, `create-aeronautics-bundled-1.3.3`, `lithium-0.15.4`, `spark-1.10.124`, and `cpopt-0.1.0` on an identical world snapshot containing **402 farm animals** (100 Cows, 100 Pigs, 100 Sheep, 100 Chickens in walled pens + 2 Cows on/near **1 active Sable physics sub-level**). Each session ran a **2-minute JIT warm-up** followed by **2× 60 s** `/spark profiler --thread * --timeout 60` captures.

| Metric (2-capture average) | Baseline (`cpopt` toggles `false`) | Optimized (`cpopt` v0.1.0 enabled) | Delta |
|---|---|---|---|
| **Public Spark Profiles (60 s)** | [Capture 1](https://spark.lucko.me/vB7xNJTTDF) · [Capture 2](https://spark.lucko.me/Dq3IeMvRcB) | [Capture 1](https://spark.lucko.me/GXONMbzWMI) · [Capture 2](https://spark.lucko.me/ESxIORoryK) | — |
| **MSPT 1m Mean** | `10.93 ms` (`12.06` / `9.80`) | **`7.77 ms`** (`7.99` / `7.54`) | **−28.9% (−3.17 ms/tick)** |
| **MSPT 1m Median** | `9.40 ms` (`9.92` / `8.87`) | **`6.82 ms`** (`6.82` / `6.82`) | **−27.4% (−2.58 ms/tick)** |
| **MSPT 1m P95** | `21.51 ms` (`25.72` / `17.30`) | **`15.28 ms`** (`18.70` / `11.85`) | **−29.0% (−6.24 ms/tick)** |
| **G1 Young GC avg pause** | `11.67 ms` (`12.85` / `10.48`) | **`7.09 ms`** (`7.75` / `6.43`) | **−39.2%** |
| **G1 Old GC count** | `0` | **`0`** | `0` |
| **`LivingTemptGoal.canUse` (% of `tickServer`)** | `9.42%` (`1,594 ms/min`) | **`0.42%`** (`74 ms/min`) | **−95.4% (21.5× faster)** |
| **`GoalSelector.tick` (% of `tickServer`)** | `13.44%` (`2,280 ms/min`) | **`3.88%`** (`686 ms/min`) | **−69.9%** |
| **`SubLevelInclusiveLevelEntityGetter.get` (% of `tickServer`)** | `11.57%` (`1,940 ms/min`) | **`3.95%`** (`700 ms/min`) | **−63.9%** |
| **`EntitySectionStorage.forEachAccessibleNonEmptySection`** | `11.83%` (`1,984 ms/min`) | **`4.25%`** (`752 ms/min`) | **−62.1%** |
| **`cpopt` own self-time** | `0.00%` | **`0.00%`** (`0.0 ms`) | Zero overhead |

During the 5-minute Optimized session, `/cpopt status` recorded:
- **Mechanism A**: `950,293` skips (`80.0%`), `237,976` narrowed `ClothingTemptGoal` scans, `0` errors.
- **Mechanism B**: `2,604,909` zero-allocation fast-path hits (`99.5%` non-intersecting alongside an active Sable sub-level) and `14,341` active sub-level fallthroughs.

### Target Modpack Reference Profiles (Before `cpopt`)
- Full Create+ 1.21.1 `opt-round2` reference (NeoForge `21.1.268`, Create Aeronautics `1.3.3`, Sable `2.0.7`, integrated server, `simulationDistance: 12`):
  - Server all-threads reference: https://spark.lucko.me/dU2Q6PkpDi (MSPT 1m mean `42.68 ms`, median `40.04 ms`, P95 `64.71 ms`, TPS 1m/5m/15m `20.08 / 19.33 / 19.77`)
  - Detailed server hotspot breakdown: https://spark.lucko.me/19arm6v9yt (`LivingTemptGoal.canUse` ~7.1% server-thread share; `EntitySectionStorage` 11.19%; `GoalSelector.tick` 9.99%)

### Functional Verification Checklist
- [x] JUnit 5 unit tests (`12/12` passing): zero parity lock across all entity IDs and spawn parities, uniform herd staggering, runtime interval reload, `BootConfigReader`, and `SableFastPathBridge` edge cases.
- [x] Butchercraft reactivity: livestock detect a `butchercraft:cow_hood` target and acquire `butchercraft:blood_lust` within ≤ 0.5 s.
- [x] Active Sable sub-level parity: entities standing on/near an assembled Sable physics sub-level fall through to Sable untouched and are resolved accurately by entity selectors.
- [x] Optional dependency resilience: verified clean server startup with `butchercraft` absent (Mechanism B active, single notice) and with `sable` absent (Mechanism A active, zero `NoClassDefFoundError`, single notice).
- [x] Config-off baseline parity: disabling both toggles reproduces baseline behavior with zero skips/fast-path hits.
- [x] Full ~170-mod Create+ pack A/B verification signed off (`xx67SGuV3y` / `naFG7RuwQj` vs. `QjLsYMUMfE` / `zzsdw34xIg`).

---

## Experimental Multi-Dimension Threading (Held)

A planned Phase 2 mechanism (**Zero-Cost Adaptive Multi-Dimension Threading**, gated behind `enable_experimental_dim_threading = false`) underwent a bytecode concurrency safety audit across NeoForge `21.1.268`, Create `6.0.10` (and Catnip), Sable `2.0.7` (and Rapier), Create Aeronautics `1.3.3`, and the target ~170-mod stack, and is **explicitly held** to protect save integrity and zero-cost stability:

- **Sable `2.0.7` (`SubLevelPhysicsSystem`)**: `ServerLevel.tick()` unconditionally executes `SubLevelPhysicsSystem.tick()` even in dimensions with zero sub-levels, writing two process-wide non-`ThreadLocal` static fields (`IN_PHYSICS_STEP` and `currentlySteppingSystem`). Concurrent dimension ticks race on both fields, risking `IllegalStateException` in `getCurrentlySteppingSystem()` or re-entrant native `Rapier3D.wakeUpObject()` calls during `Rapier3D.step()`.
- **Catnip `WorldAttached<T>` (`WeakHashMap`)**: Used every tick across Create (`ContraptionHandler`, `CapabilityMinecartController`, `CouplingPhysics`, `LinkedControllerServerHandler`, `ControlsServerHandler`), Create Aeronautics (`BalloonMap.MAP`), and Simulated (`ServerLevelRopeManager`, `LaunchedPlungerServerHandler`). Because `WeakHashMap.get()` mutates internal buckets via `expungeStaleEntries()`, concurrent cross-dimension ticks are inherently unsafe.
- **Create `6.0.10` Cross-Dimension Managers**: `TorquePropagator.networks` (`HashMap`), `GlobalLogisticsManager` (`HashMap` + `HashSet` + promise queues), `RedstoneLinkNetworkHandler.connections` (`IdentityHashMap` of unsynchronized maps/sets iterated across all dimensions), and `GlobalRailwayManager.tick()` (iterating cross-dimension trains and querying other `ServerLevel`s from Overworld's `LevelTickEvent.Post`) risk `ConcurrentModificationException` and silent logistics/train save corruption.
- **Create Aeronautics `1.3.3`**: `LevititeCrystallizerManager` shares a single static `ArrayList` (`queuedTickers`) and unsynchronized `HashMap` (`tickers`) mutated on every dimension's `LevelTickEvent.Post`.
- **NeoForge `21.1.268` & ~170-Mod `EventBus` Surface**: While `EventBus.post()` dispatch plumbing is thread-safe, `ServerChunkCache` (`mainThreadProcessor` blocking / `lastChunkPos[4]` / `ChunkMap`), `ServerScoreboard`, `DimensionDataStorage` (shared Overworld store), `Entity`/`ServerPlayer.changeDimension`, and ~170 mod tick listeners assume single-threaded server-tick serialization.

Consequently, `v0.1.0` remains the stable release, and `enable_experimental_dim_threading = false` injects **zero** threading mixins, threads, or locks.

---

## Building from Source

Requires **JDK 21** (no private jars or credentials required):

```bash
./gradlew build
```

Output JAR: `build/libs/cpopt-1.21.1-0.1.0.jar`

---

## License

Licensed under the [**DwwLSM Non-Commercial License (`DwwLSM-NC`)**](LICENSE).
- Non-commercial use, modification, and non-commercial modpack inclusion are permitted.
- Third-party commercial use is prohibited without explicit written permission from DwwLSM.
- AI/ML model training is permitted **except** by Anthropic / for Anthropic Claude models.
- The Author (DwwLSM) retains full commercial and advertising rights.
