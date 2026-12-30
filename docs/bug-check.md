# Bug check — full tree (updated 2026-12-28)

Scope: every Java file under `src/` plus the `injector/` subproject. Method: the
original 51-item audit was re-checked against the current source after the fix
passes; every remaining item was either fixed or is listed under residuals below.

Verification:

```
.\gradlew.bat compileClientJava compileRegressionJava regressionCheck --offline --console=plain
BUILD SUCCESSFUL
.\gradlew.bat -p injector build --offline --console=plain
BUILD SUCCESSFUL
```

The regression suite exercises the real module code with vanilla item components
and a packet-capturing connection; the `AssertionError` failures fixed along the
way were stale expectations for behavior the fixes intentionally changed (see
"Regression expectations" below). Deliberate injected lifecycle failures and
"broken/duplicate custom JAR" warnings in the log are part of the fault-isolation
tests, not failures.

## 1. Packet ordering / anti-cheat fixes

- **`Stealth.attackDirected` is now a staged silent aim.** The old body sent
  `Rot(aim) -> attack -> Rot(restore)` in one 50 ms slice and bypassed the
  per-tick arbiter. The new state machine sends the aim rotation on tick T,
  returns, lets the arbiter's rotation-gap rule pass, fires the hit on a later
  tick, then schedules the visible-rotation restore for the next `beginTick()`.
  The local camera is never modified. A target that drifts more than 2° is
  re-aimed on a fresh rotation tick; an aim that cannot be delivered within 12
  ticks, or whose module stops driving it for more than 2 ticks, is abandoned and
  restored. `cancelDirected` lets a module tear down cleanly.
  - `AutoMace` and `AutoStunSlam` silent paths adapted; both use
    `Stealth.cancelDirected` on disable.
- **`Stealth.useItemSelected`** swaps on one tick and returns
  `InteractionResult.PASS`; the use happens on a later tick once the item is
  held. Callers updated: `ApexImpl.autoAlien` records the original slot on the
  swap tick and restores it after the consuming use; `AutoPearlCatch` retries
  its phase each tick while the swap is pending.
- **`Stealth.lungeAttack`** sends only the carried-item swap and returns false
  when the spear is not selected; the stab follows on a later tick. `LungeSwap`'s
  state machine was split accordingly.
- **`Stealth.attack(mc, target, swing, minimumCharge)`** floors the minimum at
  `0.95`; only `attackUncharged` skips the floor (no caller remains).
- **`blockReachLimit`** now includes `BLOCK_REACH_BUFFER`; the hard-coded `+ 0.5`
  literals in `inBlockReach`, `useItemOn`, `Placement` and `BucketActions` are
  gone.
- **`AutoClicker`**: no `resetAttackStrengthTicker`; charged attacks only; CPS cap
  20 and tick-quantised; first-hold tick deferred so the vanilla press is not
  duplicated; right-click empty-hand air produces no packet; one swing only when
  the result asks for the client swing; `playersOnly` now applies to right-click
  as well. `ownsAttack` / `ownsUse` are wired into `GameplayHooks.blockClick` and
  the new `GameplayHooks.blockUse` + `MinecraftMixin.startUseItem` cancellation
  so vanilla and the module do not both click.
- **`ShieldBreaker`**: every hit in the burst uses the charged `Stealth.attack`
  path; `attackUncharged` is no longer used. The SPAM timeout scales with
  `attacksPerBurst` so the burst can wait for the mace to recharge.
- **`AutoBreachSwap`** uses `Stealth.attack` (charged), retries its pending swing
  and only claims clicks when it can actually act.
- **`Triggerbot`**: charge floor `max(0.95, attackCooldown)`; jitter may only
  lengthen the interval above `1000 / cpsCap`; W-tap restore survives a screen or
  pause; first-hit timing unchanged.
- **`KillAura`** uses `AimPipeline.tickRotate` (wiring the previously dead
  `aimSpeed`) and attacks only when aimed; **`Aimbot`** rotates through
  `AimPipeline.tickRotate` from `onRenderFrame` (gated by `Stealth.canRotate` and
  at most once per tick); **`HitSelect`** targets only the crosshair entity and
  no longer cancels vanilla mining.
- **`AntiMiss`** only filters living entity attacks; miss/air/block clicks reach
  vanilla so mining is not cancelled.
- **`AutoJumpReset`** holds the real `keyJump` for `holdTicks` through the input
  pass and releases it on the following tick instead of calling
  `jumpFromGround` directly.
- **ApexImpl**: bow release, cleanup and screen paths use
  `Stealth.releaseUsingItem`; sprint start/stop uses `Stealth.setSprinting`;
  `AutoSprint` no longer sends manual duplicate sprint packets; `MaceShieldDrain`
  targets only blocking players inside `Stealth.reachLimit` and waits for charge.
- **`AutoWalk.holdSprint`** uses `Stealth.setSprinting` rather than a bare
  `player.setSprinting(true)`.

## 2. Gameplay / correctness fixes

- **AutoMine**: start/continue/stop all pass `Stealth.canInteract`; a blocked
  stop is queued as `pendingAbort` and retried, and `onDisable` still ends the
  destroy action so mining cannot stay stuck.
- **AutoEat**: a stop that is phase-blocked keeps ownership and retries next
  tick, releases via `Stealth.releaseUsingItem`, waits if the player is using
  another item, restores the owned slot exactly once, and stops on input
  suspension. Slot is recorded only after a successful swap.
- **AutoInstacart**: `autoSwap=false` waits for the player to scroll to the
  stage item instead of aborting; a cycle the module never swapped for does not
  steal the player's selection on reset.
- **AutoBucket**: candidate water sources are filtered by an eye-ray clip that
  must reach that source cell first; an obstructed first candidate no longer
  stalls the module and the dead clip result was removed.
- **FastCart / Placement ownership (ApexImpl)**: all Placement calls go through a
  `usePlacement` wrapper that records the original/selected slot; FastCart
  restores via `finishOwned` after USED/FAILED and cleanup handles the rest.
- **AutoHitCrystal (ApexImpl)**: state machine keeps the chosen base, places the
  crystal and attacks only a crystal at that exact spawn cell, charge-gated.
- **AutoElytra (ApexImpl)**: only drops the elytra while AutoMace is ready to
  hit; restores it when AutoMace is no longer click-ready and on cleanup.
- **PlateWeb (ApexImpl)**: only acts on a target standing on a pressure plate (or
  already webbed); `Placement.useOnFace` places into `support.above()`, so
  passing `webCell.below()` fills the head cell, and the call retries on WAITING.
- **AutoTool (ApexImpl)** picks the fastest tool by `getDestroySpeed`; SafeAnchor
  skips the Nether; SpearAssist requires a spear in use; SwordHit requires a
  valid crosshair entity; AutoHeal falls back to the main inventory; AntiBot uses
  the real `§` prefix.
- **AutoAnchor**: owner/ownerSlot/ownedSlot tracked across placement, charge and
  BOOM swaps; manual scroll hands ownership back; reset restores once when the
  module still owns the selection; `onInputSuspended` resets.
- **AutoXbow / AutoCrossbow**: item release goes through
  `Stealth.releaseUsingItem`; a blocked release is retained as pending ownership
  and retried; `AutoCrossbow.restoreAimAndDisable` restores the saved yaw/pitch
  in one step because disabled modules do not tick; a miss selection marks
  `rotationDirty` immediately.
- **WaterWalk**: `isSource()` requires `fluidState.isSource()`; the old per-tick
  `setPos` + `setOnGround(true)` pinning is replaced with a bounded upward
  velocity nudge while at/below the held surface; `fallDistance` reset only while
  held; sprint is applied on the transition through `Stealth.setSprinting`.
- **MouseTweaks**: right-drag no longer sends a `PICKUP` per hovered slot. It
  collects eligible slots and emits vanilla's `QUICK_CRAFT` start/add/end slots
  on release (one item per slot), matching `AbstractContainerMenu`'s drag rules.
- **ShareCode.applyPrepared** is transactional: module and friends snapshots are
  captured before applying, and a failure while applying either half restores
  both.
- **FriendsManager.load** no longer clears the in-memory lists before parsing; a
  corrupt read keeps the previous data. **HudMixin** reports a failing HUD layer
  once per session. **UtilityClient**'s dead custom-`KeyEvent` subscription was
  removed (`LateBridge.onKeyPress` is the live key path).

## 3. Regression expectations updated (intentional contract changes)

The suite was updated where it encoded the old buggy behaviour:

- AutoMace: equip tick → aim-only `Rot` tick (camera unchanged) → arbiter gap →
  hit → restore-`Rot` tick → slot restore; `packetsAtAttack == 2`.
- AutoStunSlam: 13 ticks for the two staged hits (axe then mace), camera unchanged
  and hand restored.
- AutoBreachSwap / AutoClicker: an uncharged click is refused by the shared 0.95
  floor; the hit goes through once charged.
- AntiMiss: miss and block clicks are left to vanilla; only entity clicks are
  filtered.
- AutoJumpReset: real `keyJump` hold across the input pass, release next tick,
  no `jumpFromGround`.
- AutoAlienWC: swap tick (empty `USES`) then use tick (pitch 90 recorded), then
  view restore.
- Earlier in the same pass: pearl-catch two-tick timing for a non-selected pearl
  slot, `atomicItemUse` swap-then-use contract, and LungeSwap's swap/stab split.

## 4. Residual limits (not regressions)

- `Stealth.releaseUsingItem` and `restoreSlot` are phase-gated. If a module is
  disabled while a screen is open or the tick is phase-blocked, the release or
  restore is retried on the next legal tick (or re-enable for modules whose
  state is kept). Forcing it through would re-introduce the packet collision the
  arbiter exists to prevent.
- Apex cleanup's armor-slot restore and `releaseUsingItem` are single phase-gated
  attempts (hotbar restore has the Stealth retry queue).
- `ShieldBreaker` bursts are now charge-limited by design; `attacksPerBurst` is
  an upper bound that the weapon cooldown can stretch out.
- `ApexImpl.target()` still uses squared distance for its own candidate gate,
  then the attack paths re-check `Stealth.inEntityReach`; unreachable candidates
  are rejected rather than hit.
- `WaterWalk` is a velocity nudge now; whether a server accepts it depends on its
  own prediction checks, not on a position spoof.
- The vendored `kaptainwutax/seedcrackerX` notes from the earlier revision still
  apply (non-daemon pools fixed to daemon; raw types and off-thread reads remain
  in vendored code).

## 5. Round-3 audit pass (same day, later)

A second full sweep (Stealth/combat regression review, util/config/GUI/core audit,
injector/native/tooling audit) produced and fixed the following:

### Stealth arbiter
- `attackDirected` livelock: timeout is measured from `directedStartTick` (first
  staging tick), so target drift refreshes the aim without resetting the 12-tick
  budget.
- Passenger handling: vanilla resends the camera rotation every tick while riding,
  so a staged aim is abandoned on boarding and no new staging is allowed there.
- Per-owner restore queue: `restoreQueue` (FIFO, 16 entries) replaces the single
  global restore slot; a second module's restore no longer clobbers the first.
- Disable-time releases: `releaseUsingItemOrQueue` + `pendingReleasePlayer` are
  retried from `beginTick` (before the restore queue), so AutoEat / AutoXbow /
  AutoCrossbow cannot leave an item in use when disabled by hotkey or screen.
- `useItemSelected` spends the tick's interaction budget only when the use result
  is not FAIL.
- `reachLimit` no longer stacks the latency buffer on an active Reach setting and
  never drops below the inactive baseline; `Reach.effectiveRange` records the
  un-hooked value for that comparison.
- `swapSlot` refuses while a screen/pause/unfocused; `HitSelect.shouldBlock(mc,
  Entity)` withholds only the crosshair entity actually being attacked.
- Silent aim ownership: `attackDirected(owner, ...)` / `cancelDirected(mc, owner)`;
  `ShieldBreaker.abort()` now cancels its staged aim. AutoCrystal, ShieldBreaker
  and AutoBreachSwap also use the staged aim.

### Combat / automation
- AutoClicker: a quick physical tap is no longer swallowed (`pressOwed` retry is
  bounded to 12 ticks after release); due-time accumulator keeps 1-20 CPS honest;
  `mc.options` null guard.
- AutoMace / AutoStunSlam `ownsClick` mirror every tick gate (`canInteract` incl.
  focus/swap/pause, charge floor / `strengthReady`) so vanilla clicks are only
  suppressed when the module will actually act.
- AutoCrystal / ShieldBreaker / AutoPot / AutoWeb: hotbar ownership tracking and
  restore on abort/disable; `autoSwap=false` waits for the player to select cobweb.
- AutoAnchor charges the anchor to `MAX_CHARGES` before detonating; same-tick block
  state reads no longer reset the cycle.
- Triggerbot sends STOP_SPRINTING before the attack packet and restores sprint only
  when the attack goes out.
- AutoMine / AutoBreachSwap / ShieldBreaker `mc.options` guards.
- ApexImpl: `autoAlien` restores the hotbar when a post-swap precondition fails;
  `hitCrystal` phase 2 is bounded unconditionally (~20 ticks); `maceShieldDrain`
  returns the pre-mace slot when it has no target / is not falling.

### Config, GUI, persistence, helpers
- Click GUI saves on every close path (`removed()` override + `toggleGui()` save);
  Escape still saves through `onClose()`.
- `UtilityClient.unload()` saves the running enabled state before teardown and
  disables Apex entries first so auto-enabled delegates are not persisted as
  user-enabled; `CLIENT_STOPPING` no longer overwrites that snapshot; `saveConfig`
  catches runtime snapshot failures.
- `FriendsManager.save()` returns success; add/remove roll back memory when the
  write fails; `size()` matches `entries()`; cheap `isEmpty()` for the render path.
- `ConfigManager.save()` returns success; `ShareCode.applyPrepared` propagates write
  failures and re-saves both restored halves after rollback.
- `PresetSwitch` persists the loaded preset + current name and reports failure.
- `KitManager`: a restore job cannot wedge forever on an unplaceable carried stack
  (bounded cleanup); `importCode` stages to a temp file then does a no-clobber move.
- `PlayerSnapshots`: 512-entry bounded cache; `isOnline` matches players only.
- `BaritoneSideload`: malformed per-jar metadata cannot abort the scan.

### Injector / native / tooling
- HookTransformer commits `installed` keys only after the rewritten class bytes
  exist; RuntimePatcher checks presence per callback (an older `blockAttack` no
  longer suppresses `afterAttack`) and adds the late-attach `startUseItem` /
  `blockUse` hook with its linkage contract entry and regression coverage.
- AutoInjectController filters attempted sessions before selecting the newest;
  JvmScanner auto-inject matcher is parenthesised, rejects launcher wrappers and
  needs an explicit client marker for substring matches.
- ModLoader timeout guard prevents a cancelled initializer from running later;
  nested jars and the hook payload are content-addressed (one cached file per
  digest) instead of a new temp file per attach.
- ModMerger path matching is case-insensitive only on Windows; StartupModInstaller
  stages/verifies the client before committing Baritone and rolls back on failure;
  InjectorFrame prefers a strictly newer fetched client and warns for other builds.
- Native: `LastError()` returns a per-thread copy; `Uninstall()` releases GL objects
  across contexts and clears the original function pointers.
- `tools/release.sh` + `linux/build.sh` + `linux/dist/build-bootstrapper.ps1` derive
  the version from gradle.properties; the Linux bundle uses `linux/injector`;
  the Windows installer validates SHA256SUMS and refuses plaintext HTTP;
  MCP `audit_run` caps output (2 MB tail) and enforces a 15-minute kill timeout.

### Round-3 regression updates
- `ContainerDragChecks`: right-drag discharge exercises the QUICK_CRAFT
  start/add/end sequence (masks 4/5/6, slot -999, `QUICK_CRAFT` input).
- `RuntimePatchChecks`: startUseItem fixtures/frames and per-callback re-attach test.
- `HookLinkageChecks`: `blockUse` added to the helper contract; the packaged-jar
  check resolves the version from gradle.properties and skips stale prebuilt jars.
- `LaunchOptionsChecks`: auto-inject matcher negatives/positives and the
  failed-newest-attempt fallthrough.

### Residuals after round 3
- `linux/src` and `linux/injector` are a separate copy of the root trees and do not
  yet contain all round-2/round-3 fixes; sync them (or build Linux from the root
  sources) before publishing a Linux bundle.
- `ApexImpl.target()` still uses squared distance for its own candidate gate, with
  `inEntityReach` re-checks on the attack paths.
- AutoClicker jitter remains an additive delay ("Random extra delay (ms)"), so high
  jitter lowers the average CPS below the configured rate.
- Native `Uninstall()` cleanup for non-current GL contexts uses `wglMakeCurrent`
  best effort; it was not runtime-tested here (native build needs MSVC).

## 6. Round-4 follow-up (verification pass on the round-3 fixes)

Two read-only reviewers re-checked the round-3 changes; the confirmed items were
fixed:

- **AutoClicker**: `pressOwed` was being re-armed on every `ownsClick` call,
  producing an extra click when releasing between scheduled CPS clicks. It is now
  armed only on the rising edge of the physical hold (`wasHeld`), and cleared on a
  successful module click, on timeout, on screen/pause and on enable/disable.
- **AutoMace / AutoStunSlam**: `ownsClick` was returning false while charging or
  when the arbiter was phase-busy, which let vanilla `startAttack` fire its own
  click outside the charge floor and packet-phase gates. `ownsClick` is now an
  engagement gate only (enabled, target, weapon/swap available, optional gates);
  cooldown and return phases yield to vanilla.
- **ApexImpl.hitCrystal**: every terminal path (no target, invalid base, placement
  failure, phase-2 timeout, unreachable crystal, successful attack) now calls
  `finishOwned`, so the obsidian/end-crystal slot is returned between cycles
  instead of only on disable.
- **AutoEat.onDisable**: the disable-time slot restore is skipped while a foreign
  item is in use (it would cancel that use); ownership is kept for a later
  restore. Our own queued release still runs first through `Stealth.beginTick`.
- **Stealth restore queue**: the queue now unwinds newest-first (LIFO), so chained
  swaps (A: 0->1, B: 1->2) walk back to the original slot instead of dropping the
  older restore when B changed the selection.
- **Injector follow-ups**: `AutoInjectController` filters attempted sessions before
  the multiple-games pause (one failed game no longer blocks the other);
  `ClientAgent`/`ModLoader` verify cached payload bytes against the SHA-256 in the
  cache filename and replace a mismatched file; `RuntimePatcher` skips the early
  `RETURN` of an existing `blockAttack` guard when installing `afterAttack` and only
  sets `changed` when an insertion actually happened; `ModMerger` rejects a
  self-merge via `Files.isSameFile`; `HookTransformer` logs "instrumented" lines
  only after the rewritten bytes exist.
- **Regression**: `RuntimePatchChecks.perCallbackHooks` now also covers a
  guard-shaped `blockAttack` (asserts `afterAttack` is emitted once, on the real
  body return only).

Verification after round 4:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r4a.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector jar regressionCheck                         -> BUILD SUCCESSFUL (injector-r4.log)
```

## 7. Round-5 verification and Linux sync

- **ApexImpl.hitCrystal**: `finishOwned` was guaranteed to fail on the attack tick
  (Stealth marks the tick attacked, so the swap is phase-blocked), and the cleared
  cycle state let the next tick start a new cycle instead of retrying the return
  swap. Added `Owned.pendingFinish` + `endCrystalCycle`: a refused return swap is
  retried on the following tick before anything new starts. `selectSlot` and
  `usePlacement` now abandon prior ownership when the player's current selection
  is no longer the one the module set, so a later `finishOwned` never restores
  over a manual hotbar change.
- **AutoClicker**: the deferred-press counter is checked before the click (at most
  12 retries over 12 ticks, no off-by-one 13th attempt), and the press-edge state
  (`pressOwed`, `wasHeld`, timer) resets when the player/level/options disappear
  or the player changes, so a stale tap cannot fire across a world switch.
- **AutoMace**: `onTick` guards `mc.options == null` before the `onlyWhileClicking`
  read.
- **Stealth restore queue**: enqueueing a restore whose expected selection is
  already claimed by a queued entry with a different target is ignored, keeping
  the earlier owner's original slot instead of stacking conflicting restores.
- **Injector**: `ClientAgent.installPayload` re-verifies the cached payload digest
  after the write/move (including the concurrent-creation path) before opening it.
- **Render / misc**:
  - `HudOverlay.paint()` returns when `mc.player`/`mc.level` is null (disconnect
    while the overlay is visible); `show/hide/visible/render/reassert` are
    synchronized on the class like `shutdown()` (GDI handle race); `applyRegion`
    deletes the region handle when `SetWindowRgn` fails.
  - `StreamProof`: a refused window affinity is retried on a 5 s timer instead of
    every tick, and the outcome log only fires when the result or window changes.
  - `Zoom`: `multiplier`/`lastFrame` reset on enable/disable so a re-enable never
    starts from a stale partial zoom.
  - `ModuleUtils.matches` ignores empty/null names in the substring pass.
  - Noted false positives (no change): ApexRender trail length / obsidian radius
    are clamped by `IntSetting` bounds (2-120, 1-16); HudOverlay potion bounds use
    the same `widgetScale` convention as `HudRenderer.setBounds`.
- **Linux tree sync**: `linux/src` and `linux/injector/src` were brought to the
  current root sources (56 stale files + 13 injector files; backup at
  `%TEMP%\uc-linux-sync-backup.zip`). Linux-only legacy `AutoXBowCart.java`
  remains untouched/unregistered.

Verification after round 5:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r5a.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector jar regressionCheck                         -> BUILD SUCCESSFUL (injector-r5b.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r5a.log)
```

## 8. Round-6 fixes (verification of round-5 changes)

- **ApexImpl.hitCrystal**: `pendingFinish` is now bounded: after 20 refused retries
  the owed restore is abandoned (clearing `originalSlot/selectedSlot/phase`) so a
  constantly busy arbiter cannot park the module forever.
- **AutoMace**: the `mc.options == null` guard moved to the top of `onTick` (before
  `isPaused()` / `restoreSlotIfReady`) and mirrored in `ownsClick`/`onDisable`.
- **HudOverlay.applyRegion**: null-checks `CreateRectRgn` results, ignores failed
  `CombineRgn` merges, and falls back to the empty-region path instead of passing a
  NULL region to `SetWindowRgn` (which would remove the clip entirely).
- **Stealth.restoreSlot**: a conflicting restore with the same expected selection
  but a different target is no longer silently discarded; LIFO ordering then
  applies the newest request and lets older ones go stale when their expectation
  no longer matches.
- **Regression coverage**: `LaunchOptionsChecks` now also covers
  `removeIf`-before-multi-game-pause (allowMultiple off, newest already attempted,
  other candidate still eligible).

Final verification after round 6:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r6a.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r6a.log)
gradlew -p linux/injector regressionCheck                       -> BUILD SUCCESSFUL
```

## 9. Round-7 fixes (verification of round-6 changes)

- **Stealth.restoreSlot**: a refresh of an already-queued target slot now removes the
  old entry and appends the new one at the tail, so the LIFO drain applies the
  newest restore request first (previously an in-place update left it below newer
  entries and it was dropped as stale).
- **ApexImpl.hitCrystal**: when `pendingFinish` exhausts its 20 retries, the restore
  is handed to `Stealth.restoreSlot` (which drains from `beginTick`) and
  `crystalBase` is cleared, so a long-blocked arbiter neither strands the hotbar nor
  keeps a stale base.
- **AutoMace**: the `mc.options == null` branch in `onTick` returns without clearing
  ownership, and `onDisable` restores regardless of `mc.options`, so an owed hotbar
  swap is never lost when options are unavailable.

Final verification after round 7:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r7a.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r7a.log)
```

## 10. Round-8/9/10 audit follow-ups (util, testing bridge, stealth, settings)

### Util and test bridge
- `AbilityLease.apply` re-snapshots the owner's flight state on a fresh lease, so a
  second lease cycle never restores values from before the first.
- `ComboRegressionChecks`: a failing `setup()` is cleaned up (no half-live run), and
  `finish()` always clears `active`/`running` in a `finally`; `restore()` null-guards
  the world/player/server and isolates every restore step.
- `LiveRegressionChecks` finally-block isolates each restore so one failure cannot
  skip the rest.
- `TestBridge`: the HTTP executor is retained and shut down in `stop()`; a client
  task exception surfaces its real cause (unwrapped from `CompletionException`) in
  the HTTP response instead of "timed out"; `/reset?name=` reports cleared=0 and
  does not create `ModuleStats` entries for unknown names (`ModuleStats.reset` no
  longer creates counters).

### Settings
- Every `fromJson` is type-strict and never throws on malformed JSON: Choice only
  accepts a known string, Int/Double only a JSON number, Keybind needs numeric
  `key` / boolean `held`, Bool/String require matching primitives, Color needs a
  number. Bad values keep the previous setting instead of aborting config load.
- `IntSetting` clamps via `BigDecimal` so huge numbers saturate at min/max instead
  of wrapping through `intValue()`.
- `DoubleSetting` rejects non-finite or inverted bounds in the constructor and
  falls back to an in-range value for a non-finite default.

### Stealth / render
- `StealthNative`: a stale or truncated DLL on disk is compared against the bundled
  resource and re-extracted; the `.part` staging file is always removed; `uninstall()`
  returns success and keeps `lib`/`attempted` (so overlay calls still reach the
  hook and `ensureLoaded` cannot re-install) when the native call fails.
- `ScreenBypass.releaseStealth`: the overlay/target teardown and "native removed"
  log only run after `uninstall()` actually succeeded; the non-Windows process
  scan closes its `ProcessHandle` stream (try-with-resources).
- `StealthInitializer.restoreVisibility`: a stale window exclusion is released at
  startup too (removed the `!startup` gate); the ScreenBypass ownership guard stays.
- `PanicHandler`: hold timing uses `System.nanoTime()`; `tick()` verifies the key is
  still physically down before firing; a release after the hold no longer consumes
  the GLFW release event (key state cannot stick).
- `StealthConfig`: `hideClientScreens` defaults to `true` as documented; panic /
  release keys are range-checked and forced distinct on load and in setters;
  affinity getters are synchronized.
- `LogManager`: the shutdown wipe runs under `WRITE_LOCK` with a `stopped` flag that
  makes `appendLine` a no-op afterwards.
- `Hud`: parsed layout coordinates are clamped to `>= 0`; `getBounds` returns a copy.

Verification after round 10:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r10a.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r10a.log)
```

## 11. Round-11 fixes (verification of round-10 changes)

- **Panic release ordering**: `PanicHandler.fireRelease` now calls
  `ScreenBypass.releaseStealth()` first and only calls `UtilityClient.unload()`
  when `ScreenBypass.released()` is true. Previously `unload()` ran first and
  unconditionally shut down `HudOverlay` and set `unloaded=true` (blocking all
  later key input), so a failed native uninstall could not keep the overlay alive
  or be retried with the release key.
- **Panic/release key collision**: `StealthConfig` now picks a fallback release key
  that can never equal `panicKey` (END -> HOME -> PAGE_DOWN), in both `load()` and
  `setPanicKey()`.
- **Native uninstall status**: `SwapHook::Uninstall()` / `RemoveOwnedHooks()` now
  check `MH_DisableHook` / `MH_RemoveHook` / `MH_Uninitialize` results and return
  `bool`; `uc_uninstall` returns 0/1. `StealthNative.uninstall()` treats nonzero
  as failure only when `uc_is_installed()` is still nonzero (so a DLL built before
  the status-returning export, whose void return is undefined, is still accepted).
  On failure the native side keeps `g_installed` true and the GL/overlay resources
  alive for a retry.
- **`/log` line endings**: `TestBridge.log` splits with `\\R`, so CRLF logs no
  longer return lines with a trailing `\\r`.
- **`StealthInitializer.restoreVisibility`**: when `ScreenBypass` owns the current
  exclusion (`gameExclusionRequested()`), it returns without clearing
  `affinityActive`/`applied` or logging a release; only a real release path clears
  state and logs.
- Note: the native DLL could not be rebuilt here (no MSVC C++ toolset); the C++
  changes are source-level and the Java side is compatible with the existing
  prebuilt DLL.
- **Native retry (round-11 review)**: `RemoveOwnedHooks` now keeps only hooks whose
  removal actually failed and treats `MH_ERROR_NOT_CREATED` as already removed, so
  a partial failure can still complete on retry instead of failing forever.

Verification after round 11:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r11a.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r11a.log)
```

## 12. Round-12 audit follow-ups (movement, player, render, misc modules)

### Render
- `AntiVanish`: refreshing a live ghost's position keeps the original
  detection timestamp (`old.goneAtTick()`), so the ghost timeout now expires for
  players whose entity is still loaded.
- `IndicatorExtractor`: icons are drawn as one quad per run of same-kind pixels
  (edge / interior) instead of one quad per pixel (heart 25->15 runs, armor 29->17),
  and only the nearest 24 entities in range get indicators per frame. The
  `ActivationChecks` count threshold was updated from >250 to >=150 (same icon,
  fewer gizmo submissions; the golden absorption color check is unchanged).
- `BlockESP`: the parsed `Set<Block>` is cached by filter text (no registry parse or
  unknown-id warnings on every frame); `BlockEspExtractor` short-circuits when the
  target set is empty (no per-frame Scan rebuild) and uses the cached set.
- `ArrayListModule`: sorts by rendered pixel width (as documented) instead of
  character count.

### Movement / player
- `NoFall`: removed the 0.05 look-ahead slack; the onGround claim is only made when
  ground lies within the tick's actual vertical travel (`max(step, GROUND_EPSILON)`).
- `WaterWalk`: the sprint latch resets on every early exit (passenger/flying/no
  fluid/teleport/overhang); the latch is set only when the module issues the sprint,
  `sprintOwned` tracks a module-issued sprint and `onDisable` stops it; the overhang
  guard tests the player's own bounding box at the target height via
  `Level.noCollision` instead of sampling the fluid cell.
- `Speed`: tracks the owning player/level; on player or world change the direction
  and accumulated speed are cleared before any velocity write; `mc.options` guard.
- `InvManager`: only runs with no screen or the player's `InventoryScreen` open.
- `AbilityLease.restoreOwned()` added; `Flight` uses it to restore a previous lease
  through its stored owner before replacing it on an owner change, and in
  `restoreAbilities`.
- `AutoJumpReset`: tracks the owning player and resets health/pending jump on
  respawn/dimension change; `releaseJump` does not clear `keyJump` while the key is
  physically down (`PhysicalInput.down`, guarded for fixtures without a window).
- `AutoTotem` / `CartGrabber`: cooldown reset on enable/disable and on player change.
- `SmartWTap`: `mc.options != null` guard before reading `keyUp` in the restore path.
- `AutoPearlCatch`: reviewer suggestion to clear `predictions` in `clear()` was
  rejected: the regression suite explicitly requires a delivered server pearl after
  a finished catch sequence not to trigger a second charge (FIFO prediction
  absorption); left as designed and documented in `clear()`.
- `AutoTotem` rotation guard: no change needed — `Stealth.swapBlocked()` already
  includes `rotatedThisTick`.

Verification after round 12:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r12d.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r12a.log)
```

## 13. Round-13 gap audit (remaining render/misc files)

- `StorageEspExtractor`: cache is invalidated on module disable, null world and
  level change (`reset()` called from `StorageESP` onEnable/onDisable too); scans
  are incremental (48 chunks/frame) with a 1000-entry cap instead of a synchronous
  1089-chunk walk on every chunk crossing; entries store the block type and the
  colour/enabled flag is resolved at draw time so setting changes apply at once.
- `Fullbright`: `previousGamma == null` (unreadable `OptionInstance.value`) now
  skips the gamma store write entirely instead of writing gamma() every tick with
  nothing to restore; a `pushed` flag means one write attempt per enable and drift
  only triggers on a readable changed value (no per-tick retry loop on an
  unreadable store or refused write).
- `Notifications`: fade fraction/alpha clamped to [0,255] and `now` sampled inside
  the queue lock; a backward wall-clock step can no longer overflow the alpha byte.
- `Panic`: counts only modules whose disable actually succeeded, and leaves
  `Notifications` enabled during the pass so the "panic: N off" banner can render.
- `ESP` / `EspExtractor`: entity filter set cached by filter text; crosshair pick
  only computed when tracers are on; boxes use the interpolated entity position
  (matching the tracer endpoint).

Verification after round 13:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r13a.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r13a.log)
```

## 14. Round-14 fixes (verification of round-12/13 changes)

- **StorageEspExtractor**: results are collected into a `pending` list and swapped
  into `found` only when the incremental scan completes, so the boxes do not
  flicker every scan interval; `reset()` clears both lists.
- **Fullbright**: `previousGamma` is only cleared after a successful restore (an
  unavailable `mc.options` or a rejected `set` keeps it for the next attempt); the
  restore value is clamped to the option's 0..1 range before `set()` (an out-of-range
  legacy raw value would otherwise be rejected, leaving 1.0 behind).
- **Panic / Notifications**: Panic again disables Notifications with everything
  else (so the saved config is truly all-off) and pushes its banner through a new
  `Notifications.pushUrgent` one-shot overlay that renders regardless of module
  state and uses the same clamped alpha fade.
- **AutoJumpReset**: `pressJump`'s ground guard is now conditioned on
  `onlyOnGround`, so `onlyOnGround=false` actually allows airborne presses.
- **EspExtractor**: the 128-block crosshair pick is resolved lazily on the first
  drawn tracer (not whenever tracers are enabled with no matching entity).
- **WaterWalk**: the raised-box occupancy guard uses `noBlockCollision` (block
  only), so another entity overlapping the raised box no longer cancels the hold.
- **Source layout**: `BlockEspExtractor.java` and `StorageEspExtractor.java` both
  declare `package com.baggute.cheatclient.render` but lived under `module/render/`;
  they were moved to `render/` (root and Linux trees) so sourcepath-based builds
  and IDE lookups resolve them. Callers already imported `...render.StorageEspExtractor`,
  so no code changed.

Verification after round 14:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r14b.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r14b.log)
```

## 15. Round-16/17 audit (stealth, combat aim, lifecycle, GUI, injector, movement/player)

### Stealth / mixins
- `PacketDelayMixin`: the three-packet `@Inject` with only `CallbackInfo` was split into three
  handlers matching the 26.2 `ClientPacketListener` descriptors
  (`handleEntityPositionSync`, `handleTeleportEntity`, `handleRemoveEntities`).
- `MouseMixin`: the `@WrapOperation` on `OptionInstance.get()` now passes through
  `original.call(option)` via a new `GameplayHooks.lightmapOption(Object, Object)` overload; the
  one-arg entry point used by `GammaMixin`/`RuntimePatcher` is unchanged.
- `ScreenBypass`: exclusion retries are time-gated only (a refusal no longer retried every tick);
  whole-window mode releases a menu-only affinity before clearing `screenExcluded`; `togglePanic`
  is a no-op after release; the dead off-screen framebuffer path (never called, `framebuffer`
  always 0) and its unused imports/fields were removed, `deferralUsable()` now reports false.
- `HudOverlay`: one `static final` WndProc registered once, `UnregisterClassW` on shutdown,
  previous bitmap restored and `Graphics2D` disposed on resize/clear/shutdown, affinity-failure
  backoff applies when the HWND already exists, `hwndValue()`/`affinity()` synchronized.
- `StealthNative`: a mismatched bundled DLL that fails extraction now always refuses to load
  instead of falling back to a stale file. `StreamProof`: unloaded/released early return,
  ownership retained until release is verified or live affinity is `WDA_NONE`, fallback latch
  cleared on success, null `Minecraft` guard. `StealthInitializer`: same ownership retention.
  `UtilityClient.unload()` now calls `ScreenBypass.releaseStealth()` before teardown.
  `PanicHandler` docs aligned to the Right Ctrl default (code already matched `StealthConfig`).

### Combat aim
- `LungeSwap`: armed while already holding the Lunge spear now runs the fast-hand stage first,
  restores the original selected slot afterwards, and throttles missing-item notices on the
  auto path (manual key press still immediate).
- `AimPipeline`: pitch drift/jitter is skipped when the pitch delta is zero (`vertical=false`);
  `rotateTo`/`tickRotate` return on a zero-length delta instead of steering to yaw -90.
- `AimAssist`/`Aimbot`: miss/tracked state resets on world or player change.
- `HitSelect.shouldBlock(Minecraft, Entity)`: null `mc` guard.

### Lifecycle
- `AutoEat`/`Stealth`: `onDisable` never swaps during an active item use; owed restores are
  queued through `Stealth.restoreSlot`, and the restore queue now waits while `isUsingItem()`.
- `ModuleManager.disableCategories` iterates the raw category list so unlisted modules are
  disabled too; `Module.changeState` runs `ActionTiming.forget(this)` in a finally;
  `GamemodeDetector.onPlayerInfoPacket` wraps its body in try/catch and reports via `ClientErrors`.

### GUI
- `TerminalScreen`: `moduleManager` null guards on setModule/bind/hud/panic/status; backspace is
  codepoint-safe. `HudEditorScreen`: picker clicks bound to visible rows; the remove button's
  hit area matches its drawn rect outside the widget band.

### Movement / player
- `WaterWalk`: sprint ownership tied to player/level/contact and cleared on contact loss;
  `AutoTotem` waits on `Stealth.rotatedThisTick()`; `CartGrabber` cooldown skips exactly N ticks;
  `NoFall` ground probe includes this tick's horizontal delta; `InvManager` resets its cooldown
  on player/world change and disable.

### Injector
- `InjectorFrame`: `InvalidPathException`-safe path parsing (prefs fall back to the default jar),
  worker bodies wrapped so `busy`/`fetching` always reset, early `attachTarget` returns finish the
  operation, ESC in the process filter is consumed, staleness check moved into the worker,
  `CaptureHider` released before window disposal.
- `RemoteClient`/`ClientJar`: malformed `update.json` rejected with `IOException`; bounded
  metadata reads (1 MiB) and bounded inner-jar copy (64 MiB).
- `injector/agent`: `HookTransformer` probes the target loader only (no system-loader fallback);
  `RuntimePatcher.patch()` returns a `PatchSummary` and `ClientAgent` reports partial installs;
  `Relay` closes sockets/writers on failure; `JarFile` handles closed on append failure;
  interruption/cancellation cancels the initializer; direct `URLClassLoader` only; nested jar
  collection is bounded (size/count/depth/seen digests) and validated before the main jar is
  appended.

Verification after round 16:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r16e.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL (injector-r16a.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r16a.log)
```

Known residual (design note, not changed): `Speed` and the survival `Flight` branch run at
`Minecraft.tick` TAIL, so the written velocity is consumed next tick alongside vanilla WASD
acceleration; effective speed can exceed the module ceiling. `WaterWalk` still lifts only to
the surface of the fluid block at the feet in multi-block water. `Flight` reads `mc.options`
without a null guard in its key path.

## 16. Round-21 follow-up audit (core, render budgets, stealth, combat, settings)

### Core / config
- `LateBridge`: `explosionImpulse` validates the packet type and player, and `scaleMotion`,
  `applyKnockback`, `delayMovement`, seed hooks and `flushMovement` guard unloaded state and
  contain `Throwable`; `onHudRender`/`onSubmitFeatures` return early when unloaded and run
  their visibility checks inside the try.
- `GameplayHooks`: `OptionInstance` casts use `instanceof`; reflective input/camera hooks catch
  `Throwable` and return the original value without re-entering `get()`.
- `UtilityClient.unload()` is `synchronized` and every teardown step (config save,
  `ContainerMouseHooks.clear`, `closeCustomModules`, `HudOverlay.shutdown`) is isolated so a
  failure cannot skip later cleanup.
- `ConfigManager`: a single streaming `readBounded` enforces the 2 MiB cap for presets,
  descriptions and `load`; rollback catches `Throwable`. `ClientErrors.REPORTED` is bounded
  (synchronized 256-entry map). `ModuleManager.registerCustom` validates names, duplicate
  settings and the 64-setting cap (including the auto keybind) before mutating any module.

### Render budgets / robustness
- `IndicatorExtractor`: per-frame 2048-quad budget, no partial icon emission (conservative
  `runs.length * 2` bound for half-heart splits), early return when both modules are off,
  precomputed run spans with direct corner math.
- `EspExtractor`: nearest-64 entity cap, 50 ms crosshair-pick cache keyed on eye, look and
  level identity. `StorageEspExtractor`: nearest-256 drawn entries per frame. `HudRenderer`
  NAMETAGS uses a bounded max-heap top-N instead of sorting every nearby player.
- `HudOverlay`: `show()` respects `panicHidden` (no 20 Hz show/hide churn); per-widget paint
  isolation; watermark/ArrayList transforms restored in `finally`; potion row width derived
  from count text. `StealthInitializer`: no overlay fallback off-Windows, unsupported
  platforms skip the retry ladder. `StealthNative`: `attempted` resets on failure paths.
  `PanicHandler`: un-panic no longer closes an open screen.

### Combat / movement
- `ShieldBreaker`: owns its state through a `Player` field (cleared on player change or null)
  and re-arms `ownedSlot` when a RETURN swap is refused so the next tick retries.
- `Reach`: the vanilla-range cache is only recorded for the local player on the client thread
  and reads the interaction-range attribute directly instead of re-entering the hooked method.
- `Triggerbot`: teardown passes `bypassScreen=true` to `restoreSprint`, restoring sprint when
  disabled from ClickGUI during a W-tap while still requiring W held and no item use.
- `WaterWalk`: a 3-block `MAX_LIFT_DEPTH` caps the raised-surface lift so deep ocean columns
  are not elevators; `Flight` restores its leases before touching `mc.options` when null.

### Settings / util
- `KeybindSetting.fromJson` wraps numeric reads (overflow literals no longer abort config
  load); `IntSetting` rejects `min > max`; `VersionInfo.isBareRelease` rejects `+` build
  metadata; `Stealth.markInteraction` only runs when `useItem` did not return `FAIL`;
  `InventoryCommands` matches items by `isSameItemSameComponents`.

Verification after round 21:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r17c.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL (injector-r17a.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r17a.log)
```

Accepted residual (not changed): `StealthNative.ensureLoaded` resetting `attempted` does not
by itself retry native load because `ScreenBypass.init()` is one-shot; `ClientErrors` uses
insertion-order eviction so a very large set of distinct failures could re-log. Both are
rate-limited/observability only and do not leak or corrupt state.

## 17. Round-23 audit (packaging, native, automation, GUI, logging)

### Build / native
- `build.gradle`: `releaseZip` includes only `cheatclient-${project.version}.jar` (multiple
  versioned jars in `build/libs` no longer collide under the same archive name). `buildNative`
  deletes a previously staged `ucstealth.dll` in `doFirst`, and `processResources` bundles
  `assets/x/r.bin` only when `-Pnative` is requested, so a stale local staging file cannot
  silently ship. (The shipped jar no longer contains the stale Nov 13 DLL.)
- `native/swap_hook.cpp`: `Uninstall` keeps GL resource entries whose `ReleaseGlObjects`
  could not run (null DC / failed `wglMakeCurrent`) and returns false with `g_installed`
  still set for a retry; `rollback()` returns bool and only uninitializes MinHook / clears
  trampolines after a complete `RemoveOwnedHooks` success. Source-only change (no C++
  toolchain in this workspace; prebuilt DLL unchanged).
- `injector/src/hooks/.../AgentLog.java`: `log()` now only formats and offers to a bounded
  queue (1024, drop-on-full); one daemon writer drains it, so a stalled log reader can never
  block the game thread. Reconnect backoff, checkError disconnect and endpoint-change
  handling preserved; compiles standalone with `javac -Xlint:all`.

### Automation / misc
- `AutoEat`: checks the `Stealth.useItem` result and returns on `FAIL`/null instead of
  unconditionally marking interaction.
- `AutoPot`: resets cooldown when the player/level is null; captures the pre-aim pitch and
  restores it in `tickReturn`/`abort` under the same rotation gate as the throw.
- `Baritone`: restores the underlying logger on disable, passes messages through while the
  module is off, and guards `cancelEverything()` against `RuntimeException | LinkageError`.
- `AutoMine`: after aborting a target for a block switch it returns and lets the next tick
  start the new block (no same-tick `canInteract` self-block).
- `Hud.loadLayout` clears stale bounds; `StreamProof` clears `moduleEnabled` on the
  unloaded/released early return.

### GUI
- `ClickGuiScreen`: double formatting uses `Locale.ROOT`; string edit values commit when
  focus moves to another setting/module (Enter delegates to the same commit, Escape still
  cancels); numeric entry capped at 32 characters.
- `ThemesScreen`: preset popup top is clamped so the popup never exceeds the footer; empty
  preset list guard prevents `floorMod(..., 0)`.
- `PotionRecipeScreen`: click hit-test matches the drawn cell (hidden rows and the gutter
  rejected). `ProfileReviewScreen`: constructor and APPLY refresh are exception-safe with a
  notice. `CustomModulesScreen`: null-safe error fallback and 4096-char clipboard cap.
- `Flight`: `VANILLA_FLY_BLOCKS_PER_SECOND` corrected from 10.9 to the true creative steady
  state 0.05/0.09 = 11.111, so the 1.05 ceiling lever lands just above vanilla rather than
  1.9% beyond the ceiling.

Verification after round 23:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r17e.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r17b.log)
```

## 18. Speed input-acceleration correction (deep tick-order analysis)

`fix-speed-flight-order` re-checked the tick ordering against the mapped 26.2 bytecode:
modules tick at `Minecraft.tick` TAIL, the written delta is consumed next tick by
`LocalPlayer.aiStep -> travel -> moveRelative`, where vanilla **adds** the input
acceleration before `move()` and applies friction afterwards. A raw write therefore lands
`v + A` blocks in the next tick (sprinting on stone: `A = getSpeed() * 0.216 / f^3`,
about 0.13 b/t on top of the 0.294 target, i.e. ~8.5 b/s against a 5.89 b/s ceiling).

`Speed.onTick` now subtracts that vanilla acceleration from the configured per-tick speed
before writing (`onGround`: attribute speed scaled by the block friction at `getOnPos()`;
`abilities.flying`: `getFlyingSpeed()`; airborne: 0.02), clamped at zero, so the reported
displacement matches the slider target instead of stacking on top of vanilla input.
No regression test asserts Speed velocities; the direct-write contract of `Flight`
(tested in `ActivationChecks`) is left unchanged, and the conservative 11.111 creative
constant already discussed stays.

Note: this correction is compile/regression-verified only; movement arithmetic was validated
against the 26.2 bytecode rather than a live server, so it should be confirmed in a real
session before being considered final.

Verification after round 18:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r17f.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector regressionCheck                             -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r17c.log)
```

## 19. Round-24 audit (mixin guard, Speed refinements, injector, release tooling)

### Mixins / movement
- `ContainerMouseHooks`: a right-drag revoked mid-way (`cancelled` set when Shift is released,
  the module disabled or the button disallowed) no longer sends the `QUICK_CRAFT`
  start/add/end sequence on release.
- `StepHeightMixin`: the `getByName("StepUp")` result uses an `instanceof StepUp` pattern
  instead of an unchecked cast.
- `Speed`: the subtracted vanilla acceleration now matches 26.2 exactly:
  - friction block read from `getBlockPosBelowThatAffectsMyMovement()` (slab-over-ice case);
  - `friction > 0.6 ? getSpeed() * 0.216 / f^3 : getSpeed()` (soul sand no longer stalls);
  - flying: `abilities.getFlyingSpeed() * (sprinting ? 2 : 1)`; airborne: `sprinting ? 0.026 : 0.02`;
  - the whole input vector is scaled by `0.98` as `LocalPlayer` does;
  - `mc.level == null` guard added.
  Caveat (noted, not changed): on jump ticks vanilla `jumpFromGround` adds its own forward
  impulse which the subtraction does not cancel; that impulse is server-predicted.

### Injector
- `ModMerger`: temp jar parent is `hostJar.toAbsolutePath().getParent()` (relative CLI paths
  no longer NPE); backup is written to a temp file then atomically moved; `remove()` refuses
  to restore when the host jar no longer carries the `utilityclient_merge` marker;
  `adoptLegacy` rolls the moved backup back if `saveIndex` fails; `bytes()` throws a clear
  `IOException` for a missing zip entry.
- `JvmScanner.shortDescription` truncates whenever `text.length() > 40`.
- `InstallPaths` migration copies to a temp file then atomically moves it into place.
- `ProcessInfo` heap parsing stops at the `Metaspace` line so non-heap lines are excluded.

### Release / install tooling
- `tools/release.sh`: release id parsed with Python `json.load(sys.stdin)["id"]` instead of
  a greedy regex; `git add` uses an explicit source allowlist with `*.log`/`linux/logs`
  excludes; unknown `-*` options are rejected.
- `dist/install.ps1`: a multi-file bundle without `SHA256SUMS` is rejected.
- `dist/install.sh` + `install-artifacts.py`: an adjacent `cheatclient.jar`/`injector.jar`
  pair is staged into a checksum-manifested zip (and the validator accepts the pair).
- `dist/release.ps1`: `gradle.properties` is restored when the bump/build/publish fails.
- `dist/publish-release.py`: already-published check also compares the SHA-256 digest when
  GitHub provides it.
- `DeepRepairChecks`: the bow test independently tick-simulates 120 ticks at 0.99 drag /
  0.05 gravity and asserts the full impact position.

Verification after round 24:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r18b.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector compileJava regressionCheck                 -> BUILD SUCCESSFUL (injector-r18a.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r18a.log)
python py_compile dist/*.py                                     -> OK
PowerShell Parser on dist/*.ps1                                 -> 0 errors
```

## 20. Round-25 audit (combat state, autocomplete, tooling, render, misc, verification)

### Combat / movement
- `AutoCrystal`: target range capped at `Math.min(range, Stealth.reachLimit(player))` with
  `validTarget` + eye-to-hitbox validation (no more out-of-reach cycles); `onInputSuspended`
  resets; player/level tracked and state reset on disconnect/world change.
- `AutoCrossbow`: GUI/pause gate resets `pendingFire`/`requested`, restores the saved aim and
  clears `rotationDirty`.
- `Placement.findCrystalBase`: occupancy AABB covers the base and crystal cell (`y .. y+2`).
- `Speed`: input acceleration scale now mirrors `LocalPlayer.modifyInput`: 0.98 base,
  `UseEffects.speedMultiplier()` while using an item and not riding, and the
  `Attributes.SNEAKING_SPEED` value (0.3 default) while moving slowly; scaled by the raw
  input magnitude.
- `ContainerMouseHooks`: release also re-checks module enabled / button allowed / Shift
  requirement (`allows`) before discharging a right-drag.

### Util / render / misc
- `CommandAutocomplete`: suggestion builder spans to the end of the current token so the
  insertion replaces the whole token (`.ver|sion` no longer becomes `.versionsion`);
  reflection catches `RuntimeException | LinkageError` and reports via `ClientErrors`.
- `InventoryCommands` reuses one static `HttpClient`. `CaptureGuard.isWindows()` uses
  `startsWith("windows")` (macOS no longer matches); `release` requires the read-back
  confirmation. `StorageEspExtractor` uses `System.nanoTime()` for scan intervals.
- `ApexRender`: trail cleared on null level/player and level change; obsidian glow clamped
  (radius <=16, vertical <=8, total scanned positions bounded); mace segments clamped [3,64].
  `WatermarkRenderer` shows `--ms` for the -1 ping sentinel; `NametagRenderer` caps examined
  entities, not only emitted ones.
- `StreamProof`: non-Windows never enables the overlay fallback / hiding latch (HUD stays
  visible on Linux). `Hud.resetSettings()` reloads the layout cache.

### Tooling / injector
- `audit.mjs`: hunger/health excluded while draining hunger; held-attack diff excludes
  entities/inventory/hotbar; `--keep-open` closes only on `!keepOpen || fatal`.
- `dist/java-runtime.py`: streamed tar iteration with 20,000-member cap and per-entry
  validation; rename race accepts an installed `bin/java`. `dist/bundle-checksums.gradle`
  reuses the streaming ZIP hash instead of reading whole bytes.
- `HookSpec`: leading `#` parsed (`hash >= 0`) and modifier flags (`abstract|native|synthetic|bridge`)
  checked. `BridgePatcher`: transformer cache keyed on loader and exact class match.
- `ModMerger.remove`: byte-identical host/backup cleanup no longer blocked by the marker guard;
  `publish-release.py` resumes a matching draft from the release list when the tag endpoint
  returns 404; `release.sh` allowlist now includes `vendor` and refuses to tag when tracked
  changes remain outside it.

Verification after round 25:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r18c.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector compileJava regressionCheck                 -> BUILD SUCCESSFUL (injector-r18b.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r18b.log)
node --check tools/mcp/minecraft-headless/audit.mjs             -> OK
python -m py_compile dist/java-runtime.py dist/publish-release.py -> OK
```

Follow-up: `Speed` multiplies the input scale by the raw keyboard magnitude and clamps it
with `Math.min(1.0, inputScale * inputMag)` to mirror `Entity.getInputVector`'s
normalise-only-above-unit-length rule (verified by javap against 26.2; regression-r18d.log,
linux-r18c.log).

## 21. Round-27 audit (injector blocking, merger consistency, block ESP, commands, click GUI)

- `InjectorMain`: the `--wait 0` streaming paths (inject and unload) now wait on a loop
  that checks interruption instead of `Thread.currentThread().join()`, and register a
  shutdown hook that closes `LogServer` (removed in `finally`); a duplicate `ready`
  message was checked and is not reproducible because the candidate is marked attempted
  before the next poll.
- `ModMerger`: `remove()` deletes the backup before dropping/saving the index entry so a
  deletion failure keeps the entry; `install()` deletes the newly created backup when
  `saveIndex` fails (host untouched, original exception rethrown with suppressed cleanup);
  `adoptLegacy` refuses an existing destination backup and no longer uses
  `REPLACE_EXISTING`; `remove()` returns a clear failure when the host has no parent.
- `BlockEspExtractor`: radius clamped to 0..256 and the chunk list pre-sized/capped
  (33x33 = 1089 columns at the allowed maximum) before any allocation/sort.
- `VersionCommand`: `AtomicBoolean REGISTERED` makes `init()` idempotent (no duplicate
  Brigadier `version` literal on repeat calls).
- `LookupCommand`: `printList` caps at 32 names and appends `(+N more)`; `isOperator`
  catches `RuntimeException` instead of swallowing `OOM`/`StackOverflow`/linkage errors.
- `ClickGuiScreen`: numeric entry commits then falls through to normal click routing;
  wheel over the hidden settings list is blocked while the colour picker is open; colour
  picker "done" uses one shared `inPickerDone` rect (40x14 at `SETTINGS_W-52`); wheel
  outside the body returns false; horizontal-only wheel steps fold into the vertical
  scroll.
- `BacktrackBuffer.intercept` guards a null `moduleManager`; `AutoAnchor` uses
  `isWithinBlockInteractionRange(candidate, 0.5)` instead of a hard-coded squared delta
  of 30; `AutoWeb` requires `getKey() >= 0` so the unbound -1 sentinel cannot arm it.

Verification after round 27:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r19a.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector compileJava regressionCheck                 -> BUILD SUCCESSFUL (injector-r19a.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r19a.log)
```

## 22. Round-28 audit (apex, config, testing, injector capture/remote, combat)

### Apex
- `SafeAnchor`: the hard-coded `dimension() != Level.NETHER` skip was wrong — 26.2
  `RespawnAnchorBlock.useWithoutItem` explodes when `RESPAWN_ANCHOR_WORKS` is false (Overworld
  and End; true in the Nether) and `BlockBehaviour.attack` has no detonation path. The fix now
  reads the authoritative environment attribute at the anchor (also honouring custom dimension
  types) instead of a dimension constant.
- `ApexImpl` item release uses `Stealth.releaseUsingItemOrQueue` in cleanup and pause/screen
  branches and clears `state.use`. `AutoElytra` records the displaced chest stack, restores
  only if the chest/hotbar still match, retries refused swaps via a bounded pending list.
  `AutoHeal` records the source/hotbar slot and displaced stack for its inventory fallback and
  queues owed restores. InstaCatch/PearlCatch require both wind charge and ender pearl before
  starting, `finishOwned` on timeout, and only reset phase on success. `ChestSteal` whitelists
  storage-backed menus (Chest/Shulker/Dispenser/Hopper/Crafter). `answeredPearls` is a bounded
  LRU (64).

### Config / testing
- `ShareCode`: `applySnapshot` moved inside the rollback try (false now throws so both snapshots
  roll back); `loadFromFile` uses the bounded `prepareFile` path; Base64 strict decoder.
  `KitManager`: per-row decode skips malformed rows with numeric slot/itemId/count checks;
  `sanitize` rejects names that change under sanitisation and Windows reserved device names.
- `ComboRegressionChecks`: stage-0 wait uses `Math.abs(y-301.0) > 0.1`; module/setting restore
  runs in `finally` even without a player; Run construction inside try. `TestBridge`: port range
  validation and pool/server cleanup on start failure; loopback Host/peer and no-Origin checks
  (403 otherwise), `/shutdown` POST-only. `ModuleStats`: immutable error snapshot in an
  `AtomicReference`.

### Injector / combat
- `CaptureHider`: handles are removed from `MARKED` only after a confirmed release; failed
  releases retained for retry; `setEnabled`/`applyTo`/`releaseFrom` synchronised with
  `revealNow`/`hideNow`.
- `RemoteClient`: metadata reads throw when the cap is exceeded; cleanup `IOException`s no
  longer mask a committed install. `ClientJar`: unreadable manifest falls back to
  `fabric.mod.json`; `describe(null)` returns an "unavailable" record instead of NPE.
- `AutoBreachSwap`/`AutoStunSlam`/`AutoMace`: player/world ownership tracking and full state
  reset on null/identity change; `AutoStunSlam` holds the mace for the full swap window.
  `AutoPearlCatch`: unseen pearls are matched to the active prediction by owner/level/tick and
  stale heads discarded while delayed-pearl absorption is preserved.

Verification after round 28:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r19b.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector compileJava regressionCheck                 -> BUILD SUCCESSFUL (injector-r19b.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r19b.log)
```

## 23. Round-29 audit (apex follow-up, custom loader, settings, attach/scanner, combat follow-up)

### Apex follow-up
- InstaCatch/PearlCatch require `ender_pearl` only in the pearl phase while `wind_charge` is
  always required (throwing the last pearl no longer aborts the wind-charge phase).
- Outstanding fallback heal swaps retry `restoreHealSlot` instead of returning forever.
- `CrafterMenu` removed from `storageMenu` (its leading slots are a crafting grid); the pending
  restore queue evicts the oldest entry instead of dropping a fifth restore.

### Settings / custom modules
- `Setting.getDisplayName` null-safe comparisons; `defaultValue` read once into a local;
  `ColorSetting` parses integers exactly via `BigDecimal.intValueExact` (fractions/NaN/overflow
  leave the previous value intact).
- `CustomModules.load` filters `.jar` case-insensitively; `close()` disables and unregisters
  custom modules from `ModuleManager` before closing loaders so reload registers fresh
  instances; load failures are appended to diagnostics and the report is written in `finally`;
  `ModuleManager.hasSecondaryKey` iterates `getSettings()` consistently.

### Injector
- `ModLoader.onClientThread` uses an atomic queued/running/expired state: a running initializer
  timeout raises `StillRunningException` and `ClientAgent` reports the inconclusive
  `AGENT_LOADED` stage rather than claiming FAILED; existing-client reflection failure logs.
- `RuntimePatcher.PatchSummary` lists unloaded targets under `pending` and `complete()` now
  requires `verified > 0` (pending remains informational so a partial fixture/late-loaded class
  cannot turn a working install into FAILED).
- `ClientAgent.appendJar` memoizes canonical paths (no duplicate classpath entry / JarFile
  leak); `matchesDigest` streams SHA-256 under a 64 MiB cap.
- `AgentAttacher` tolerates null options and skips malformed Base64 pairs;
  `JvmScanner` takes the last non-empty `-Duser.dir=`, preserves drive-root separators, and
  corrects the launcher-first comment/dead check; `HookSpec.parse` validates dot-separated
  class segments and method names/`*`.

### Combat follow-up / misc
- `AutoXbow` stores `getUseItem().copy()` so in-place stack changes are detected;
  `ShieldBreaker` recaptures `previousSlot` immediately before the EQUIP swap, clears
  `firstBlockDetectedMs` when blocking ends and ends a spam-mace burst when the target stops
  blocking.
- `SeedCrackerX.sendChatFeedback` is not dead: `kaptainwutax.seedcrackerX.util.Log` consults
  `FeedbackPolicy.enabled("SeedCrackerX")`, which reads that persistent `BoolSetting`. No change.

Verification after round 29:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r19c.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector compileJava regressionCheck                 -> BUILD SUCCESSFUL (injector-r19c.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r19c.log)
```

## 24. Round-30 audit (render overlay, injector UI shutdown, GUI hit-testing, automation)

### Render
- `HudOverlay`: generic overlay widgets draw the same `hasWidgetBackground` fill as the
  in-game HUD; `visible()` is no longer synchronized on the hot path (volatile cached state,
  native `readAffinity` at most once per second); `lastError`/`lastPaint` are volatile,
  `show()` clears `lastError` on success and `shutdown()` resets `failed`/`lastError`.
- `CaptureGuard`: failed handle-accessor lookups are cached via a `lookupDone` sentinel;
  `PotionWidget.drawStackIcons` advances 18 px so 16 px icons no longer overlap.

### Injector UI
- `InjectorFrame`: a `closing || !isDisplayable()` guard protects every EDT completion and
  dialog callback after `windowClosed`; the startup Fabric install runs through the shared
  worker with `busy` tracking and completion finalisation instead of an untracked
  `SwingWorker`; `ProcessInfo.uptime` is taken from the worker snapshot instead of the EDT;
  terminal log events and worker callbacks share one atomic `operationDone` finalizer;
  `refreshTargets` rejects when closing, the timer stops and drops queued ticks, and submit
  paths catch `RejectedExecutionException`; `LogServer.close()` (up to 1 s reader join) runs
  on a daemon thread instead of the EDT.
- `RuntimePatcher`: startup-woven classes (`utilityclient$` handlers) are tracked again in
  `startupWoven`: their pre-woven handlers count as verified callbacks and they are skipped
  by the missing-hook check, so reattaching to a mixin-injected client is no longer reported
  as FAILED while `complete()` still requires `verified > 0` for fresh installs.

### GUI / automation
- `ThemesScreen`: preset-popup clicks are consumed inside the popup (invalid cells included,
  column by comparison) and Back commits a live edit before closing.
- `HudEditorScreen`: dragging snaps raw screen coordinates to the 10 px grid before dividing
  by the HUD scale; widget hit-testing iterates in reverse draw order.
- `CustomModulesScreen`: draw and hit-test share the label array and only drawn rects hit.
- `AutoWalk`: turning `onlyForward` off restores any suppressed strafe keys immediately
  instead of leaving them dead until disable. `AutoMine`: a forced stop now goes through the
  arbiter first; with `holdAttack=false` the module no longer calls start/continue while
  vanilla owns the mining (duplicate progress/packets removed).
- `AutoPot` abort ignoring `Stealth.restoreSlot` was checked and rejected: `restoreSlot` is
  `void` and already queues the restore in `Stealth` when a swap is deferred.

Verification after round 30:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r19d.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector compileJava regressionCheck                 -> BUILD SUCCESSFUL (injector-r19d.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r19d.log)
```

## 25. Round-31 verification follow-ups

- `RuntimePatcher.PatchSummary` now carries a separate `startup` count. Startup-woven
  `utilityclient$` handler names are no longer placed into the runtime `verified` map (they
  are not direct bridge callbacks), and `complete()` accepts `verified > 0 || startup > 0`
  with no failures/missing. A startup-woven class is skipped by the missing-hook check only
  when it has no direct runtime callbacks (`startupWoven && got.isEmpty()`); mixed classes
  still compare their runtime callbacks against the expected set.
- `AutoMine` with `holdAttack=false` and attack held now only clears its module bookkeeping
  without sending `stopDestroyBlock`, so switching modes no longer cancels vanilla's
  in-progress break; releasing the attack key still aborts through the arbiter.

Verification after round 31:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r19e.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector compileJava regressionCheck                 -> BUILD SUCCESSFUL (injector-r19e.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r19e.log)
```

## 26. Round-33/34 audit (crossbow targeting, instacart rails, WebDrain, LogServer/CaptureHider)

- `AutoXbow`: `findCartById` returns only the tracked cart when `cartId >= 0` (null if gone)
  instead of falling back to any nearby TNT minecart; `findCart` selects the candidate
  nearest the rail centre; `reset()` is a no-op while `IDLE` (after pending-release retry),
  stopping per-tick reset/Debug stage churn with a screen open.
- `AutoInstacart`: hand checks use `isRail(stack)` against the full `RAIL_ITEMS` set;
  `findRailSlot` iterates `RAIL_ITEMS` in priority order across all hotbar slots (plain rail
  wins wherever it sits); the crosshair-miss path calls `abortMessage`; dead `select()` removed.
- `WebDrain`: null-world branch restores the original slot when possible and clears
  `oldSlot/ownedSlot/owner/pouredCell/confirmTicks`; exhausted pickup confirmation sets the
  cooldown so it cannot immediately re-pour. `Velocity.scaleImpulse` null-guards base, result
  and the scaled vector.
- `LogServer`: reader caps lines at 64 KiB (excess discarded with a truncation marker);
  non-shutdown `accept()` `IOException` closes the listener and marks the server closed;
  the socket is closed when thread setup throws.
- `CaptureHider`: `revealNow()` reports `excluded = MARKED.size()` so retained exclusions are
  visible; `hideNow()` prunes destroyed handles with `IsWindow()` each pass.

Verification after round 34:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r19f.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector compileJava regressionCheck                 -> BUILD SUCCESSFUL (injector-r19f.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r19f.log)
```

## 27. Round-35 audit (friends integrity, combat state, MCP harness, LogServer/CaptureHider follow-ups)

- `FriendsManager`: `clear()` snapshots all collections and restores them when `save()` fails;
  `remove()` counts association-only removal as a change so it is saved/rolled back together;
  entry caps (4096) and a 4 MiB bounded strict-UTF-8 read guard loading; `validateJson`
  requires both `uuids` and `names` arrays for any non-empty friends object (an entirely empty
  `{}` remains the canonical empty snapshot used by profile comparison); `fromJson(null)`
  throws before touching live state.
- `ClientIntegrity`: nested-jar dependency validation resolves the zip entry and rejects
  missing or directory entries (a directory such as `META-INF/jars/` can no longer pass).
- `AutoBucket`: turning `autoSwap` off restores the saved slot and clears ownership; the
  null-context branch also restores and resets cooldown. `AutoJumpReset.hasKnockback` now uses
  `hypot(vx,vz) > 0.05 || vy > 0.08` instead of treating every downward-speed sample > 0.05 as
  knockback. `Velocity.scaleImpulse` treats a null base as `Vec3.ZERO` so percentages still apply.
- `LogServer` uses a per-connection `skipLF` flag instead of blocking on a peek after a bare
  CR (lines deliver immediately, matching `BufferedReader.readLine`); `CaptureHider` derives
  `excluded` and `lastError` from `MARKED` after pruning so hidden marked windows are counted.
- MCP harness: `Supervisor.launch` no longer stops a healthy running client when re-entry
  throws (`UC_ALREADY_RUNNING` code skipped by the cleanup catch); `taskkill` errors are
  surfaced when the child is still alive afterwards; log buckets are bounded by 64 KiB of
  bytes rather than chunk count; `Bridge` reads response bodies through a streamed 8 MiB cap;
  port validation covers 1..65535 and raw IPv6 hosts are bracketed.

Verification after round 35:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r19g.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p injector compileJava regressionCheck                 -> BUILD SUCCESSFUL (injector-r19g.log)
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r19g.log)
node --test tools/mcp/minecraft-headless/test/bridge.test.mjs   -> 3 pass (after bridge/supervisor changes)
node --test tools/mcp/minecraft-headless/lib/repair.test.mjs    -> 1 pass
```

## 28. Round-36 audit (install artifacts, Zoom, AutoJumpReset, AutoBucket)

- `dist/install-artifacts.py`: a 256 MiB `MAX_JAR_SIZE` cap is enforced before the
  manifest-less directory and top-level-`fabric.mod.json` ZIP branches return, and
  `read_artifact` reads through `read_jar()` (stat + read at most cap+1); Windows takes a real
  non-blocking lock on `.setup.lock` with `msvcrt.locking`; directory validation walks the
  bundle without following symlinks, rejects symlinks and compares the present file set
  (minus `SHA256SUMS`) against the expected set exactly like archive mode.
- `dist/bundle-checksums.gradle`: the `.sha256` sidecar is declared as a task output for
  `bundle` and `releaseZip`, so a missing/stale sidecar makes the task out-of-date and reruns
  `doLast`.
- `Zoom`: `sensitivity()` returns the derived factor unclamped (the mouse hook computes the
  vanilla rotation factor from it, so proportional scaling holds at low slider values);
  `notchLimit()` computes the notch count that actually reaches `minFov` from the last
  observed FOV; `onScroll` returns true only when notches changed or the module is still zoomed.
- `AutoJumpReset`: a `PhysicalInput.down` read failure now keeps the key state intact and
  retains synthetic ownership for a retry; `PhysicalInput.focused` is guarded and fails safe;
  knockback is detected from the velocity delta across the damage tick (horizontal impulse
  > 0.15 or upward impulse > 0.25 with resulting `y > 0.2`), which still satisfies the
  existing `ActivationChecks` case.
- `AutoBucket`: every use attempt after the interaction gate snapshots the target block
  position/state, always applies the cooldown, and holds off until the client block state at
  that position changes; dead/spectator players restore the saved slot and clear pending
  state before touching screens or slots.

Verification after round 36:

```
gradlew compileClientJava compileRegressionJava regressionCheck  -> BUILD SUCCESSFUL (regression-r19h.log)
gradlew jar                                                     -> BUILD SUCCESSFUL
gradlew -p linux compileClientJava compileRegressionJava regressionCheck jar
                                                                -> BUILD SUCCESSFUL (linux-r19h.log)
python -m py_compile dist/install-artifacts.py                  -> OK
```
