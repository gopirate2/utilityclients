

# Activation, HUD and AutoPearlCatch repairs — 20 November 2026

The reported Fire/Lunge action bindings reached modules that depended on a missing game-tick route after late injection. Initialization could report READY even when a required callback was unavailable. The client and injector now share a verified Minecraft tick route, and the injector requires all five activation/render callbacks before reporting READY. Saved HUD settings also explicitly disabled Hud and enabled bypass mode, suppressing drawing.

## Repairs

| Area | Result |
| --- | --- |
| Startup and late-injected ticking | Startup MinecraftMixin and the injector's Minecraft.tick hook call the same end-of-tick dispatcher. It runs module bodies, releases held actions on focus/menu loss, and services HUD upkeep and direct menu keys. Existing startup hooks are detected to avoid duplicate dispatch. |
| Injector readiness | Exact supported descriptors are checked for HUD extraction, world feature submission, render frames, game ticks and keyboard input. Failed or unmodifiable retransformation cannot produce READY. Incomplete activation disables the client and reports the missing sites. |
| Primary and action hotkeys | Primary toggle/hold behavior and secondary actions have distinct labels. Fire/Lunge actions have precedence over a duplicate toggle on the same module. Release handling, panic input and independently isolated callbacks prevent a failing module from suppressing later actions. |
| AutoXbow and LungeSwap | Fire arming and crossbow charging execute on actual game ticks. LungeSwap performs the fast-item/spear stab/return sequence, respects focus and slot ownership, caps the configurable enchantment requirement at the actual maximum III, and explains missing required equipment. |
| HUD | Editor widgets preview even when gameplay Hud is disabled. Visibility diagnostics identify Hud off, bypass mode, panic and capture gating. Independent render layers and rate-limited errors keep a failed layer from removing the others. |
| Apex sequences | ChompzaInstaCatch and SpearMaceDtap advance only after successful actions, fixing tick-modulo sequences that could endlessly alternate slots. Cleanup isolates each restoration and delegated module, removes ownership before disabling delegates, and resets active references in finally. |
| AutoPearlCatch speed | Default pearl delay is zero. Phase transitions no longer consume extra empty ticks; existing/offhand items avoid an unnecessary slot swap. Earliest charge use is one tick after the pearl with offhand charge, or two ticks with a hotbar swap when no other action occupies the arbiter. |
| AutoPearlCatch aim | The solver predicts the moving pearl using gravity, drag, throw angle and inherited player movement, then chooses the earliest reachable wind-charge interception. It follows a newly observed owned pearl and otherwise starts from the recorded throw. Directed item-use packets carry calculated yaw/pitch without steering the visible camera. Blocked or unreachable paths are rejected. |
| Related pearl prediction | ProjectileMath, PearlChase and Apex pearl landing use the supported game's gravity → drag → movement order and exact float air drag. |

AutoPearlCatch defaults to following newly thrown owned pearls (`autoTrigger=true`) and automatically calculating charge aim (`autoAim=true`). Its optional PearlCatch action throws the pearl first. It respects focus, player/world changes, manual slot changes and disable cleanup.

## Saved settings

No Minecraft or Java JVM was running during the saved-setting repair. Only these values changed in `C:/Users/shahl/AppData/Roaming/depends`:

- `stealth.json`: `bypassMode=false`.
- `utilityclient.json`: Hud enabled and AutoPearlCatch `autoAim=true`.

The previous files are retained in [activation-pearl-backup-20261120-193910-712238](C:/Users/shahl/AppData/Roaming/depends/activation-pearl-backup-20261120-193910-712238). Fire remains **R (82)** and Lunge remains **Y (89)**. Combat module enable states, positions and all other settings were preserved. The saved minimum Lunge level remains **III**; a Lunge I/II spear is deliberately rejected at this setting. The old on-disk combat enabled flags differ from the confirmed enabled state in the earlier game session; no combat modules were forcibly enabled.

## Verification

- Compiled every production input: **235 Windows client Java sources, 236 Linux client Java sources and 24 injector Java sources**. Promoted output contains 309 Windows client classes, 311 Linux client classes and 77 injector classes.
- Reviewed activation routes for **all 119 registered modules and eight secondary action bindings**. [MODULE-ACTIVATION-COVERAGE.md](C:/Users/shahl/Desktop/importnat/utilityclient/MODULE-ACTIVATION-COVERAGE.md) maps each module to its action, consumer and source. Dedicated fixtures cover the reported modules and shared infrastructure; this count does not claim live gameplay testing of every body.
- Windows and Linux client regression suites passed with exit code 0. Checks cover action press/repeat/release, duplicate bindings, failed enable/action/cleanup/tick isolation, shared ticking, AutoXbow arming/charging, Lunge III stab/return and lower-level rejection, live owned/foreign pearl tracking, earliest offhand timing, directed packet aim, repaired Apex sequences/delegates, HUD preview and panic cleanup. Deliberately injected failures produce expected error traces.
- Independent interception simulation passed **2,736 angle/age/movement scenarios**: **1,454 reachable interceptions** and **1,282 unreachable cases rejected**. It checks packet angle conversion, earliest interception, inherited movement and actual Minecraft 26.2 physics. Wind speed is 1.5 with inertia 1 and no acceleration; pearl gravity is 0.03 with air drag 0.99f and water drag 0.8f, applied before movement.
- Injector regressions passed: original missing-GameplayHooks crash reproduction and guarded survival, helper visibility/contracts, real Fabric Knot registration, isolated JVM attachment and repeat attachment, all five bridge callbacks, forwarded arguments and JVM verification, startup deduplication, failed retransformation readiness, and actual Minecraft 26.2 method descriptors.
- Setup verification checks Windows x64 architecture, embedded payload/hash, all current client/injector class bytes, bundled native DLL, nested Baritone/Fabric JAR integrity and source fingerprints. Published output verification checks both platform packages, platform-specific regression classes, source snapshots, installer contracts and setup bytes.
- The rebuilt published Windows and Linux JARs independently passed the injector's helper-method contract assertions.

Client log evidence: [Windows checks](C:/Users/shahl/Desktop/importnat/utilityclient-repair/activation-pearl/windows-InteractionMathChecks.log), [Linux-source checks](C:/Users/shahl/Desktop/importnat/utilityclient-repair/activation-pearl/linux-InteractionMathChecks.log) and [interception checks](C:/Users/shahl/Desktop/importnat/utilityclient-repair/activation-pearl/windows-PearlInterceptChecks.log).

Sources used to confirm intended wind-charge/pearl behavior: [Minecraft wind charge article](https://www.minecraft.net/en-us/article/wind-charge), [Minecraft Wiki](https://minecraft.wiki/w/Wind_Charge), and [PearlCatchHorizontal reference](https://github.com/alittledwarf/PearlCatch/blob/main/src/main/java/com/pearlcatch/modules/PearlCatchHorizontal.java). Physics and packet details were verified against the actual local Minecraft 26.2 bytecode rather than inferred solely from those descriptions.

## Install and limits

Fully close Minecraft and the injector. Run [UtilityClient-Setup.exe](C:/Users/shahl/Desktop/importnat/utilityclient/build/bootstrapper/UtilityClient-Setup.exe), choose **REPAIR**, then restart Minecraft and inject the new build. Restarting is required because previously loaded client classes remain in the old game JVM.

The Linux release is [UtilityClient-1.0.0.zip](C:/Users/shahl/Desktop/importnat/utilityclient/linux/build/dist/UtilityClient-1.0.0.zip). Shared fixes were mirrored while preserving Linux platform differences. Linux client sources were compiled and exercised on the Windows JVM; Linux native/runtime behavior and live Minecraft rendering/gameplay were not run. Tests establish the action routes and simulated boundary behavior; server timing, projectile spread and arbitrary terrain can still affect a throw. Baritone continues to require installation as a Fabric mod before game startup for its mixins; late injection does not add those interfaces to already-loaded classes.

No Git commands were used. Source and class backups remain under `utilityclient-repair/activation-pearl`; earlier published originals remain under `utilityclient-repair/current-fixes/before`.

| Artifact | SHA-256 |
| --- | --- |
| Setup EXE | `8cbefba8be145a81731e3593d700855458f662018133b4fd5ceeebfa3e167c02` |
| Windows client JAR | `3513dcbaa4717a7cd3aae37a4292eb45475147826af2f0a3863e8de055d02ea0` |
| Linux client JAR | `6f567773ecee9d9b4c38f5f3a1c612fe4d93534098c923f6ce170e8d6f7de0ba` |
| Linux release ZIP | `7b1d384d53307c47260ca4ab671898b39e525cc00dc08bfe4a221a14830a6c49` |
| Injector JAR | `52b10260ee6e5a808f653066728af78811190c666e57186e94263cf3c691ccc8` |
| Embedded Payload.zip | `13aef5a2cb7f2eabed93dfbfb25d26a4bd165e1c771625afd63af8a21907990a` |
