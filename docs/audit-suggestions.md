# Audit findings and suggestions — status (round 2 + round 3)

Every item below came from one of the read-only audit passes (packets/combat,
Apex, non-combat, GUI/IO, automation, injector/native/tooling, recent-changes
regression reviews). Status is `Fixed` when the change is in the tree and covered
by the regression suite, `Accepted` when it is intentional behavior, `Open` when
follow-up work remains.

| # | Suggestion | Area | Status |
|---|------------|------|--------|
| 1 | Measure the staged silent-aim timeout from the first staging tick so target drift refresh cannot livelock `attackDirected` | Stealth | Fixed |
| 2 | Abandon/reject staged silent aim while `player.isPassenger()` (vanilla resends camera Rot every tick while riding) | Stealth | Fixed |
| 3 | Replace the single global restore slot with a per-owner FIFO restore queue | Stealth | Fixed |
| 4 | Keep a bounded one-shot retry (12 ticks) so a quick physical tap cancelled by AutoClicker ownership is not swallowed | AutoClicker | Fixed |
| 5 | Mirror every AutoMace `onTick` gate (focused, `canInteract`, charge floor) in `ownsClick` | AutoMace | Fixed |
| 6 | Add `Stealth.canInteract` + `strengthReady` (when a combo is running) to AutoStunSlam `ownsClick` | AutoStunSlam | Fixed |
| 7 | Retry disable-time item releases through `Stealth.releaseUsingItemOrQueue` so AutoEat/AutoXbow/AutoCrossbow do not leak a use or slot | AutoEat/AutoXbow/AutoCrossbow | Fixed |
| 8 | Restore the hotbar when `autoAlien` post-swap preconditions fail, and clear ownership after a successful use | ApexImpl | Fixed |
| 9 | Bound ApexImpl `hitCrystal` phase 2 unconditionally (~20 ticks) so a refused attack/rotation cannot retry forever | ApexImpl | Fixed |
| 10 | Restore the pre-mace slot in `maceShieldDrain` when there is no blocking target or the fall requirement fails | ApexImpl | Fixed |
| 11 | Correct the `lungeAttack` javadoc (staged swap then stab, not atomic) | Stealth | Fixed |
| 12 | Guard `mc.options` reads in AutoClicker/AutoMine/AutoBreachSwap/ShieldBreaker tick paths | Combat/automation | Fixed |
| 13 | Make reviewed ShareCode import transactional on disk as well as in memory; propagate save failures | Config | Fixed |
| 14 | Only spend `useItemSelected`'s interaction budget when the use result is not FAIL | Stealth | Fixed |
| 15 | Extend `ContainerDragChecks` to exercise a right-drag QUICK_CRAFT discharge (masks 4/5/6, slot -999) | Regression | Fixed |
| 16 | Save ClickGuiScreen edits on every close path (`removed()` + hotkey toggle) | GUI | Fixed |
| 17 | Bound KitManager restore cleanup so an unplaceable carried stack cannot wedge `pending` forever | Config | Fixed |
| 18 | Catch per-jar runtime errors in BaritoneSideload so one malformed mod jar cannot abort the scan; hoist notifyRestart out of the catch | Util | Fixed |
| 19 | Match only `Player` entities in `PlayerSnapshots.isOnline` | Util | Fixed |
| 20 | Bound the PlayerSnapshots cache (512 entries, LRU by sighting) | Util | Fixed |
| 21 | Persist the loaded preset and current name in PresetSwitch and report save failure | Misc | Fixed |
| 22 | Save the running enabled state before `UtilityClient.unload()` disables modules | Core | Fixed |
| 23 | Make `FriendsManager.size()` match `entries()` (and add a cheap `isEmpty()` for the render path) | Friends | Fixed |
| 24 | Write KitManager.importCode via a staged temp file + no-clobber move (no silent overwrite) | Config | Fixed |
| 25 | Return disk-write success from `FriendsManager.add/remove` and roll memory back on failure | Friends | Fixed |
| 26 | Commit HookTransformer installed keys only after the rewritten class bytes exist | Injector | Fixed |
| 27 | Check runtime hook presence per callback instead of skipping a whole method with an older hook | Injector | Fixed |
| 28 | Derive version 1.0.5 from gradle.properties in tools/release.sh instead of uploading a stale 1.0.0 jar | Tooling | Fixed |
| 29 | Derive the client version from gradle.properties in linux/dist/build-bootstrapper.ps1 | Linux tooling | Fixed |
| 30 | Always use `linux/injector` (not the root injector) for the Linux bundle | Linux build | Fixed |
| 31 | Filter already-attempted sessions before picking the newest matching game in AutoInjectController | Injector | Fixed |
| 32 | Parenthesise the auto-inject matcher, reject launcher wrappers and require a client marker for substring matches | Injector | Fixed |
| 33 | Add the late-attach `startUseItem`/`blockUse` runtime hook + HookLinkage contract entry + tests | Injector | Fixed |
| 34 | Stop a timed-out client initializer from running later (expired guard in onClientThread) | Injector | Fixed |
| 35 | Use OS-aware path equality in ModMerger index lookup | Injector | Fixed |
| 36 | Cache nested jars / hook payload by SHA-256 instead of leaking a temp file per attach | Injector | Fixed |
| 37 | Stage and verify the client before committing Baritone; roll back on failure | Injector | Fixed |
| 38 | Make `InjectorFrame.newestAvailable` prefer a strictly newer fetched client and call `warnIfStale` | Injector | Fixed |
| 39 | Enforce SHA256SUMS / entry limits / HTTPS in the Windows installer | Installer | Fixed |
| 40 | Cap MCP `audit_run` output (2 MB tail) and enforce a 15-minute kill timeout that releases the queue | Tooling | Fixed |
| 41 | Return a per-thread copy from native `LastError()` | Native | Fixed |
| 42 | Release GL objects across contexts and clear original function pointers in native `Uninstall()` | Native | Fixed |
| 43 | Check `applySnapshot`/save results during ShareCode rollback and log/attach failures | Config | Fixed |
| 44 | Drop `ATOMIC_MOVE` in KitManager import so a racing target is never silently replaced | Config | Fixed |
| 45 | Branch PresetSwitch's toast on the `manager.save()` result | Misc | Fixed |
| 46 | Hoist BaritoneSideload's `notifyRestart()` out of the widened per-jar catch | Util | Fixed |
| 47 | Replace `FriendsManager.size()` on the nametag render path with `isEmpty()` | Render | Fixed |
| 48 | Skip the CLIENT_STOPPING config save after `unload()` already saved the running state | Core | Fixed |
| 49 | Disable Apex entries before the unload save so auto-enabled delegates are not persisted as user-enabled | Core | Fixed |
| 50 | Guard `UtilityClient.saveConfig()` / `ClickGuiScreen.removed()` against runtime snapshot failures | Core/GUI | Fixed |
| 51 | Sync `linux/src` and `linux/injector` with the root round-2/round-3 fixes before shipping a Linux bundle | Linux tree | Fixed |
| 52 | AutoClicker jitter is additive ("Random extra delay (ms)"), biasing average CPS downward at high jitter | AutoClicker | Accepted |
| 53 | ApexImpl.target uses squared distance for its candidate gate and re-checks `inEntityReach` on attack paths | Apex | Accepted |
| 54 | Native `Uninstall()` cleanup of non-current GL contexts is best-effort (`wglMakeCurrent`) and needs an MSVC build + runtime check | Native | Open |
| 55 | Remove or regenerate stale prebuilt jars in build/libs (1.0.0-1.0.5) so they cannot be mistaken for release artifacts | Build | Open |
| 56 | Arm AutoClicker `pressOwed` only on the physical press edge (rising hold), not on every owned tick, so releasing between CPS clicks does not send an extra click | AutoClicker | Fixed |
| 57 | Do not yield `ownsClick` to vanilla while charging or phase-busy; vanilla's own click would bypass the charge floor and packet-phase gates | AutoMace/AutoStunSlam | Fixed |
| 58 | Restore the hotbar slot (`finishOwned`) on every terminal path of ApexImpl `hitCrystal` | ApexImpl | Fixed |
| 59 | Skip AutoEat disable-time slot restore while a foreign item is in use; keep ownership for later | AutoEat | Fixed |
| 60 | Unwind Stealth's restore queue LIFO so chained swaps walk back to the original slot | Stealth | Fixed |
| 61 | Verify cached hook/nested payload bytes against their SHA-256 filename digest; replace mismatches | Injector | Fixed |
| 62 | Skip the `blockAttack` guard's early RETURN when adding `afterAttack`; set `changed` only on actual insertion; use `Files.isSameFile` for the ModMerger self-merge guard; log HookTransformer after success | Injector | Fixed |
| 63 | Filter already-attempted sessions before the multiple-games pause in AutoInjectController | Injector | Fixed |
| 64 | Retry a refused `hitCrystal` return swap on the next tick (`pendingFinish`) and abandon stale ownership when the player scrolls | ApexImpl | Fixed |
| 65 | Check the AutoClicker deferred-press counter before clicking and reset edge state on player/world change | AutoClicker | Fixed |
| 66 | Merge conflicting Stealth restore-queue entries sharing the same expected selection | Stealth | Fixed |
| 67 | Re-verify the ClientAgent cached payload digest after write/move before opening it | Injector | Fixed |
| 68 | Guard `HudOverlay.paint` against null player/level; synchronize overlay lifecycle; delete region on `SetWindowRgn` failure | Render | Fixed |
| 69 | Add 5 s retry backoff + change-only logging for refused StreamProof affinity | Misc | Fixed |
| 70 | Reset Zoom multiplier/lastFrame on enable/disable | Player | Fixed |
| 71 | Ignore empty names in `ModuleUtils.matches` substring pass | Util | Fixed |
| 72 | Bound ApexImpl `hitCrystal`'s `pendingFinish` retry (abandon after 20 refused ticks) | ApexImpl | Fixed |
| 73 | Move the AutoMace `mc.options` guard before `isPaused()`/restore calls and mirror it in `ownsClick`/`onDisable` | AutoMace | Fixed |
| 74 | Harden `HudOverlay.applyRegion` against null GDI regions and failed `CombineRgn` merges | Render | Fixed |
| 75 | Do not discard conflicting Stealth restore requests that share an expected selection | Stealth | Fixed |
| 76 | Re-queue refreshed Stealth restore entries at the tail so the LIFO drain sees the newest request first | Stealth | Fixed |
| 77 | Hand a timed-out ApexImpl `pendingFinish` restore to `Stealth.restoreSlot` and clear `crystalBase` | ApexImpl | Fixed |
| 78 | Keep AutoMace ownership when `mc.options` is null and restore on disable without an options gate | AutoMace | Fixed |
| 79 | Re-snapshot `AbilityLease` flight state on a fresh lease cycle | Util | Fixed |
| 80 | Make ComboRegressionChecks setup/finish/restore exception-safe and null-guarded | Testing | Fixed |
| 81 | Isolate each LiveRegressionChecks restore step | Testing | Fixed |
| 82 | Shut down TestBridge executor on stop; surface real client-task failures; stop `/reset` growing ModuleStats | Testing | Fixed |
| 83 | Make every `Setting.fromJson` type-strict and non-throwing; clamp IntSetting via BigDecimal; validate DoubleSetting bounds | Settings | Fixed |
| 84 | Refresh stale bundled DLL, clean staging file, and keep uninstall state on failure in StealthNative | Stealth | Fixed |
| 85 | Only tear down overlay/target in releaseStealth after native uninstall succeeds; close process stream in scanFallback | Stealth | Fixed |
| 86 | Release stale window exclusion at startup too in StealthInitializer | Stealth | Fixed |
| 87 | Verify key still down for hold-panic, use nanoTime, and do not consume the release event | Stealth | Fixed |
| 88 | Default `hideClientScreens` to true; validate panic/release keys; synchronize affinity getters | Stealth | Fixed |
| 89 | Run LogManager shutdown wipe under WRITE_LOCK with stopped flag | Stealth | Fixed |
| 90 | Clamp Hud parsed layout coordinates and return a copy from getBounds | Misc | Fixed |
| 91 | Release native/overlay first and only unload when the release succeeded, so a failed uninstall can be retried | Stealth | Fixed |
| 92 | Pick a fallback release key that can never collide with panicKey (END→HOME→PAGE_DOWN) | Stealth | Fixed |
| 93 | Make native Uninstall/uc_uninstall report MinHook failures; keep state for retry; tolerate the old prebuilt DLL | Native/Stealth | Fixed |
| 94 | Split `/log` lines with `\\R` so CRLF logs don't include a trailing CR | Testing | Fixed |
| 95 | Do not clear affinity state/log a release when ScreenBypass owns the current exclusion | Stealth | Fixed |
| 96 | Keep only failed targets in RemoveOwnedHooks and treat MH_ERROR_NOT_CREATED as removed so uninstall retry can complete | Native | Fixed |
| 97 | Preserve AntiVanish ghost detection timestamp when refreshing live position so timeout expires | Render | Fixed |
| 98 | Batch IndicatorExtractor icon quads per pixel run and cap nearest entities per frame | Render | Fixed |
| 99 | Cache BlockESP parsed block set by filter text and short-circuit empty target sets in BlockEspExtractor | Render | Fixed |
| 100 | Sort ArrayList by rendered pixel width (as documented) | Render | Fixed |
| 101 | Remove NoFall look-ahead slack so onGround is claimed only within actual tick travel | Movement | Fixed |
| 102 | WaterWalk: reset sprint latch on early exits, track/undo module-issued sprint, AABB overhang check | Movement | Fixed |
| 103 | Speed: reset direction/speed on player or level change | Movement | Fixed |
| 104 | InvManager: only act with no screen or InventoryScreen open | Player | Fixed |
| 105 | AbilityLease.restoreOwned + Flight restore old lease before replacing on owner change | Movement | Fixed |
| 106 | AutoJumpReset: reset state on player change; do not clear physically-held jump key on synthetic release | Combat | Fixed |
| 107 | AutoTotem/CartGrabber: reset cooldown on enable/disable and player change | Player | Fixed |
| 108 | SmartWTap: guard mc.options before keyUp read in restore path | Combat | Fixed |
| 109 | AutoPearlCatch predictions must NOT be cleared in clear() (delayed pearl absorption is required) | Combat | Accepted |
| 110 | StorageEspExtractor: incremental capped scan, cache invalidated on disable/world/level change, live color resolution | Render | Fixed |
| 111 | Fullbright: skip store write when raw gamma unreadable; one push attempt per enable; drift only on readable change | Render | Fixed |
| 112 | Notifications: clamp alpha and sample time inside the queue lock | Misc | Fixed |
| 113 | Panic: count only successful disables; keep Notifications on so the panic banner renders | Misc | Fixed |
| 114 | ESP/EspExtractor: cache entity filter; lazy crosshair pick; interpolated boxes | Render | Fixed |
| 115 | StorageEspExtractor: double-buffer scan results (pending → found) so boxes do not flicker each interval | Render | Fixed |
| 116 | Fullbright: keep previousGamma until restore succeeds; clamp restore value to 0..1 | Render | Fixed |
| 117 | Panic: disable Notifications too but render the banner via Notifications.pushUrgent | Misc | Fixed |
| 118 | AutoJumpReset: condition pressJump ground guard on onlyOnGround | Combat | Fixed |
| 119 | EspExtractor: compute crosshair pick lazily on first drawn tracer | Render | Fixed |
| 120 | WaterWalk: use noBlockCollision so entities do not block the lift | Movement | Fixed |
| 121 | Move BlockEspExtractor.java and StorageEspExtractor.java to render/ to match their package declarations | Render | Fixed |
| 122 | PacketDelayMixin: split three @Inject handlers with matching packet params; MouseMixin WrapOperation preserves original.call via GameplayHooks overload | Mixins | Fixed |
| 123 | ScreenBypass: time-gated retries, whole-window menu-affinity release, togglePanic released guard, dead offscreen FBO path removed | Stealth | Fixed |
| 124 | Combat aim: LungeSwap fast-hand stage/original slot/notify throttle, AimPipeline drift+zero-vector guards, AimAssist/Aimbot world reset, HitSelect null mc | Combat | Fixed |
| 125 | Lifecycle: AutoEat queued restore + Stealth wait while using item, ModuleManager raw category list, Module forget in finally, GamemodeDetector try/catch | Lifecycle | Fixed |
| 126 | GUI: TerminalScreen moduleManager guards + codepoint backspace, HudEditor picker row bound + remove-button hover geometry | GUI | Fixed |
| 127 | StreamProof/HudOverlay/StealthNative/StealthInitializer: unload release, ownership retention, fallback latch, stale DLL refusal, static WndProc, class unregister, GDI cleanup, HWND sync | Stealth | Fixed |
| 128 | Movement/player: WaterWalk sprint ownership/contact, AutoTotem rotatedThisTick guard, CartGrabber cooldown, NoFall horizontal probe, InvManager cooldown reset | Movement | Fixed |
| 129 | Injector UI/remote: invalid path handling, worker finally, terminal early returns, ESC consume, off-EDT staleness, bounded reads, update.json validation, capture release | Injector | Fixed |
| 130 | Injector agent: loader-local probe, PatchSummary partial reporting, Relay/JarFile leaks, interrupt cancellation, direct URLClassLoader, bounded nested jars, pre-append validation | Injector | Fixed |
| 131 | LateBridge/GameplayHooks: packet/player guards, Throwable containment, unloaded early return, instanceof OptionInstance; UtilityClient synchronized teardown steps | Core | Fixed |
| 132 | ConfigManager bounded reader for all preset paths and Throwable rollback; ClientErrors bounded; ModuleManager registerCustom validates before mutating | Core/Config | Fixed |
| 133 | Render budgets: IndicatorExtractor 2048-quad cap + conservative icon bound + early return, EspExtractor nearest-64 + level-keyed cache, StorageEsp 256 drawn, HudRenderer bounded top-N | Render | Fixed |
| 134 | HudOverlay/Stealth flow: panicHidden show guard, per-widget paint isolation, transform finally, potion width; StealthInitializer non-Windows/retry fixes; PanicHandler un-panic screen guard | Stealth | Fixed |
| 135 | ShieldBreaker owner tracking + RETURN retry re-arm; Reach client-only vanilla cache + direct attribute read; Triggerbot teardown sprint restore | Combat | Fixed |
| 136 | WaterWalk deep-lift cap + multi-block surface scan + sprint reissue; Flight options guard | Movement | Fixed |
| 137 | KeybindSetting overflow-safe fromJson; IntSetting min<=max; VersionInfo '+' handling; Stealth markInteraction FAIL check; InventoryCommands component match | Settings/Util | Fixed |
| 138 | build.gradle: releaseZip versioned include; buildNative clears staged DLL; processResources bundles r.bin only with -Pnative | Build | Fixed |
| 139 | swap_hook.cpp: Uninstall retains unreleased GL resources and returns false; rollback only uninitializes after full hook removal | Native | Fixed |
| 140 | AgentLog: bounded queue + daemon writer so log() never blocks the game thread | Injector | Fixed |
| 141 | Automation: AutoEat useItem result check; AutoPot cooldown/pitch restore; Baritone filter restore + guarded cancel; AutoMine next-tick start; Hud bounds clear; StreamProof moduleEnabled reset | Automation | Fixed |
| 142 | GUI: ClickGui Locale.ROOT doubles, string commit on focus loss, numeric cap; Themes popup clamp + empty preset guard; PotionRecipe hit test; ProfileReview safe refresh; CustomModules fallback + paste cap | GUI | Fixed |
| 143 | Flight: creative steady-state blocks/second corrected to 11.111 so 1.05 ceiling lever is accurate | Movement | Fixed |
| 144 | Speed: subtract vanilla moveRelative input acceleration from written velocity so next-tick displacement equals target (ground/flying/air formulas) | Movement | Fixed |
| 145 | ContainerMouseHooks: cancelled right-drag must not dispatch QUICK_CRAFT on release; StepHeightMixin instanceof guard | Mixins | Fixed |
| 146 | Speed: exact 26.2 friction-block lookup, >0.6 friction branch, sprint/fly acceleration mirror, 0.98 input scale, level guard | Movement | Fixed |
| 147 | ModMerger: relative-path parent, atomic backup, marker check on remove, adoptLegacy rollback, missing-entry IOException | Injector | Fixed |
| 148 | JvmScanner shortDescription length; InstallPaths atomic migration; ProcessInfo heap parse stops at Metaspace | Injector | Fixed |
| 149 | release.sh JSON release id, explicit git add pathspecs, reject unknown flags | Tooling | Fixed |
| 150 | install.ps1 missing SHA256SUMS rejection, install.sh local jar-pair manifest, release.ps1 properties rollback, publish digest compare | Tooling | Fixed |
| 151 | DeepRepairChecks: independent 120-tick bow simulation asserting full impact position | Tests | Fixed |
| 152 | AutoCrystal: reach-capped target validation, onInputSuspended reset, player/level reset; AutoCrossbow pause reset; Placement crystal AABB | Combat | Fixed |
| 153 | Speed: input scale mirrors modifyInput (0.98, UseEffects, SNEAKING_SPEED, raw input magnitude); ContainerMouseHooks release recheck | Movement | Fixed |
| 154 | CommandAutocomplete token-range suggestions + reflection catch; InventoryCommands shared HttpClient; CaptureGuard isWindows/release read-back; StorageEsp nanoTime | Util/Render | Fixed |
| 155 | ApexRender trail clear + glow/segment clamps; WatermarkRender --ms; NametagRenderer scan cap | Render | Fixed |
| 156 | StreamProof non-Windows fallback gating; Hud.resetSettings layout reload | Misc | Fixed |
| 157 | audit.mjs exclusion/keep-open fixes; java-runtime tar streaming + rename race; bundle-checksums streaming hash | Tooling | Fixed |
| 158 | HookSpec hash/modifier flags; BridgePatcher loader cache + exact class match; ModMerger identical-host cleanup; publish-release draft resume; release.sh vendor/leftover guard | Injector/Tooling | Fixed |
| 159 | InjectorMain: interrupt-aware --wait 0 loop and shutdown hook closing LogServer | Injector | Fixed |
| 160 | ModMerger: backup deleted before index update; install failure cleanup; adoptLegacy existing-backup refusal; null parent guard | Injector | Fixed |
| 161 | BlockEspExtractor radius clamp 0..256 + capped chunk list; VersionCommand idempotent init; LookupCommand list cap + RuntimeException catch | Render/Util | Fixed |
| 162 | ClickGuiScreen: numeric commit falls through, wheel blocked under color picker, shared done rect, wheel outside body false, horizontal wheel mapped | GUI | Fixed |
| 163 | BacktrackBuffer null moduleManager guard; AutoAnchor interaction-range node check; AutoWeb unbound key guard | Combat | Fixed |
| 164 | ApexImpl: SafeAnchor via RESPAWN_ANCHOR_WORKS env attribute; releaseUsingItemOrQueue; AutoElytra/AutoHeal slot restore; InstaCatch/PearlCatch item checks; ChestSteal menu whitelist; bounded answeredPearls | Apex | Fixed |
| 165 | ShareCode rollback + bounded file load + strict Base64; KitManager row type checks + sanitize reserved names | Config | Fixed |
| 166 | ComboRegressionChecks stage-0 wait + finally restore; TestBridge port/cleanup + Origin/Host checks; ModuleStats immutable error snapshot | Testing | Fixed |
| 167 | CaptureHider confirmed-release tracking + synchronization; RemoteClient cap errors + cleanup masking; ClientJar manifest fallback + null describe | Injector | Fixed |
| 168 | AutoBreachSwap/AutoStunSlam/AutoMace player-world ownership reset; AutoPearlCatch prediction matching | Combat | Fixed |
| 169 | Apex follow-up: pearl gate per phase, heal fallback restore retry, CrafterMenu removed, pending queue evicts oldest | Apex | Fixed |
| 170 | Setting null-safe display names + single-read default; ColorSetting exact integer parsing | Settings | Fixed |
| 171 | CustomModules case-insensitive jar load, unregister on close, failure diagnostics/report, hasSecondaryKey getSettings | Custom/Loader | Fixed |
| 172 | ModLoader StillRunningException + reflection log; RuntimePatcher pending/verified>0; ClientAgent appendJar memo + bounded matchesDigest | Injector | Fixed |
| 173 | AgentAttacher null options/Base64; JvmScanner last user.dir + drive roots + comment; HookSpec name validation | Injector | Fixed |
| 174 | AutoXbow use-item copy; ShieldBreaker previousSlot recapture, firstBlockDetectedMs clear, spam burst stops when block ends | Combat | Fixed |
| 175 | SeedCrackerX sendChatFeedback verified via FeedbackPolicy (not a bug) | Misc | Accepted |
| 176 | HudOverlay widget background + throttled visible() + volatile error state; CaptureGuard lookupDone; PotionWidget row spacing | Render | Fixed |
| 177 | InjectorFrame closing guards, shared worker startup install, uptime off EDT, single operationDone finalizer, timer/submit guards, async LogServer close | Injector | Fixed |
| 178 | Themes popup click consumption + Back commit; HudEditor screen-grid snap + reverse hit order; CustomModules drawn-rect buttons | GUI | Fixed |
| 179 | AutoWalk stolen-key restore on onlyForward off; AutoMine arbiter-gated stop + holdAttack=false lets vanilla mine | Automation | Fixed |
| 180 | RuntimePatcher startupWoven tracking restored for reattach verification | Injector | Fixed |
| 181 | AutoPot abort restoreSlot result check rejected (void + internal queue) | Automation | Accepted |
| 182 | RuntimePatcher: separate startup-woven count; handler names no longer satisfy runtime callback oracle; mixed-class missing check retained | Injector | Fixed |
| 183 | AutoMine: holdAttack=false with attack held clears bookkeeping without stopDestroyBlock | Automation | Fixed |
| 184 | AutoXbow: tracked-cart-only lookup + nearest cart; reset no-op when idle | Combat | Fixed |
| 185 | AutoInstacart: isRail exact RAIL_ITEMS + priority scan + miss feedback + dead select removed | Combat | Fixed |
| 186 | WebDrain: null-world restore+clear all fields, timeout cooldown; Velocity.scaleImpulse null guards | Combat | Fixed |
| 187 | LogServer: capped lines, accept failure closes listener, socket leak on setup; CaptureHider excluded count + IsWindow pruning | Injector | Fixed |
| 188 | FriendsManager: clear/remove rollback, 4096/4MiB caps, required uuids/names (empty {} still canonical empty snapshot) | Config/Friends | Fixed |
| 189 | ClientIntegrity nested-jar validation rejects missing/directory entries | Injector | Fixed |
| 190 | AutoBucket autoSwap-off/null-context restore; AutoJumpReset knockback threshold; Velocity null-base scaling | Combat | Fixed |
| 191 | LogServer skipLF CR delivery; CaptureHider excluded from MARKED after prune | Injector | Fixed |
| 192 | MCP supervisor launch re-entry, taskkill error reporting, 64KiB log byte budget; bridge 8MiB response cap, port/IPv6 validation | Tooling | Fixed |
| 193 | Velocity.scaleImpulse currently has no call sites (public helper retained with null guards) | Combat | Accepted |
| 194 | install-artifacts: 256MiB cap before full reads, Windows msvcrt lock, directory exact member-set/symlink rejection | Tooling | Fixed |
| 195 | bundle-checksums.gradle: .sha256 sidecar declared as task output | Tooling | Fixed |
| 196 | Zoom: unclamped sensitivity factor, computed notchLimit to reach minFov, scroll return on change/zoomed | Player | Fixed |
| 197 | AutoJumpReset: read-failure preserves key, guarded focused(), cross-tick knockback impulse thresholds | Combat | Fixed |
| 198 | AutoBucket: unconditional cooldown + target-state tracking; dead/spectator restore guard | Combat | Fixed |

## Verification

- `.\gradlew.bat compileClientJava compileRegressionJava regressionCheck --offline --console=plain` — BUILD SUCCESSFUL (round 3).
- `.\gradlew.bat jar --offline --console=plain` — BUILD SUCCESSFUL (client jar rebuilt with current helpers).
- `.\gradlew.bat -p injector jar regressionCheck --offline --console=plain` — BUILD SUCCESSFUL.
