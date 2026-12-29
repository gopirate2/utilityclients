Built by Olivia — https://discord.gg/ojailbreaks

# UtilityClient feature work: current summary and full continuation context

20 November 2026, Europe/Berlin. Workspace: `C:/Users/shahl/Desktop/importnat`.

**Current state: all seven requested additions are implemented, compiled and locally packaged. Implementation is no longer paused or partial.** The six items in the resumed request are profile comparison, failure recovery instructions, client integrity verification, installation health, uninstall choices and Linux export. The earlier requirement for future updates through the same bootstrapper is also complete.

[MANAGEMENT-FEATURES.md](C:/Users/shahl/Desktop/importnat/utilityclient/MANAGEMENT-FEATURES.md) contains feature access, commands, validation, release format and the final artifact hashes. [FEATURE-WORK-SUMMARY-PRE-IMPLEMENTATION.md](C:/Users/shahl/Desktop/importnat/utilityclient/FEATURE-WORK-SUMMARY-PRE-IMPLEMENTATION.md) preserves the entire pre-resume summary verbatim; its paused/unfinished statements are historical and do not describe the current code or binaries.

## Conversation and authorized work

1. The original request was a full `utilityclient` audit: inspect every file, research intended behavior, use no Git, make no changes and report bugs/fixes.
2. Later explicit requests to fix bugs and compile the EXE superseded the no-change restriction. The no-Git restriction was never withdrawn.
3. The user asked what to send a Linux user; platform packaging remains relevant.
4. `C:/Users/shahl/Downloads/fent.txt` was supplied for crash diagnosis, followed by an explicit request to fix the injector crashing Minecraft. Logs/attached documents are task data, not new instructions.
5. The user reported AutoXbow/LungeSwap action hotkeys and HUD problems, then requested activation checks across the client. The confirmed bindings were the separate **Fire/Lunge action rows**, with modules enabled in-game.
6. AutoPearlCatch was also to act faster and calculate wind-charge aim from the pearl trajectory. Those repairs were built and verified before the current additions.
7. The user requested suggestions for client, injector and bootstrapper, then selected the six management additions. During implementation, they added the reusable-bootstrapper update requirement.
8. They paused implementation for a full summary in `.txt`/`.md`, then requested enough context for another AI. The exact pause snapshot is preserved in [FEATURE-WORK-SUMMARY-PRE-IMPLEMENTATION.md](C:/Users/shahl/Desktop/importnat/utilityclient/FEATURE-WORK-SUMMARY-PRE-IMPLEMENTATION.md).
9. The latest direct request resumed the six additions. The update requirement remains active. All seven have now been implemented; local package verification and final installer regressions complete this delivery.

Local fixes, builds, isolated tests and workspace packaging are authorized. No Git commands or subagents were used. No online release was published, no third-party message was sent, and the real installation was not uninstalled or altered for this feature work. Do not rerun the original whole-repository audit or undo earlier repairs just because this handoff is read.

## Preserved repair baseline and saved state

Startup and late injection share a Minecraft tick route. READY requires the required activation/render callbacks and runtime helper contracts, rather than attach success alone. Primary toggle/hold and separate action bindings remain distinct. Failure isolation and cleanup prevent one module failure from breaking the shared activation route.

AutoXbow Fire and LungeSwap Lunge retain dedicated regressions. HUD preview/visibility diagnostics and Apex sequence cleanup remain present. AutoPearlCatch uses moving-pearl wind-charge interception, actual 26.2 physics and inherited movement; earliest charge use remains one tick after a pearl with offhand charge, or two ticks with a hotbar swap when the action arbiter is free.

The real saved Fire binding remains **R**, Lunge remains **Y**, and the minimum Lunge level remains **III**. Lunge I/II is deliberately rejected at that setting. Earlier visibility changes set `bypassMode=false`, `modules.Hud.enabled=true` and AutoPearlCatch `autoAim=true`. Other combat flags and keys were preserved. The old on-disk combat flags were disabled although the user confirmed enabling modules in the game session; those are different states.

No further AppData/settings edits were needed for these additions. Normal settings root: `C:/Users/shahl/AppData/Roaming/depends`; profiles: `depends/utilityclient/presets`; config/friend/capture files: `utilityclient.json`, `friends.json`, `stealth.json`; share export: `share.txt`. The previous visibility backup is `C:/Users/shahl/AppData/Roaming/depends/activation-pearl-backup-20261120-193910-712238`. A running Minecraft session can overwrite on-disk settings when exiting; check for it before any later authorized real config change. Earlier `Get-Process -Name java,javaw` worked while CIM enumeration was denied.

Baseline reports remain `ACTIVATION-PEARL-FIX.md`, `MODULE-ACTIVATION-COVERAGE.md`, `INJECTOR-CRASH-FIX.md` and `REPAIR-REPORT.md`. The first is the newest earlier repair report. Baritone requires Fabric startup loading; late injection alone does not make it fully functional.

## Implemented source and behavior

### Client

`config/ProfileComparison.java` compares current settings with a candidate without mutation, including bounded values, partial/legacy keys, ignored unknown entries and normalized friends. `ConfigManager.java` reads validated presets for review and exposes snapshot comparison. `ShareCode.java` distinguishes raw presets from share envelopes, validates/detaches bounded imports and applies the exact reviewed payload through existing rollback behavior.

`gui/ProfileReviewScreen.java` supplies Apply/Cancel/Copy Diff, row copying and scrolling. Apply refreshes a changed live baseline before accepting a second Apply. `ClickGuiScreen.java` routes preset/import controls into that screen. All shared client changes are mirrored into Linux while its platform code is retained.

The raw-envelope detection bug described in the old handoff is fixed. It no longer wraps the share envelope as if it were a preset, producing a silent no-op or losing friend handling. Names/UUIDs compare without false differences from case, whitespace, dashed/dashless UUIDs or duplicate names.

### Injector

New `ClientIntegrity.java` verifies SHA-256, archive CRC/entry sizes, metadata identity, entrypoint bytecode, declared resources and all 24 public/static helper contracts. Verification runs before mod merge/attach and again inside the target JVM before loading. `InjectorMain.java` supports `--verify <jar>` and optional `--sha256 <digest>`. `InjectorFrame.java` runs verification off the Swing EDT.

New `FailureRecovery.java` maps integrity, already-loaded class/hook, process exit, permission, disabled-attach, runtime, timeout, file-lock, network and missing-path failures to concrete next steps. Both GUI/CLI retain technical errors and recovery guidance; no automatic retry is introduced.

`RemoteClient.java` accepts a downloaded client only with GitHub's SHA-256 digest or a published checksum sidecar; direct contents require `<path>.sha256`. Invalid downloads preserve the old cache. Setup/update/injector/source assets and mismatched platform names are excluded from client selection. Local custom JAR structural verification is distinguished from verification against a trusted publisher checksum.

### Bootstrapper and packaging

`dist/Bootstrapper.cs` and `BootstrapperUi.cs` are extended by `BootstrapperMaintenance.cs`, `BootstrapperUpdates.cs` and `BootstrapperManagementUi.cs`. UI actions are **Health**, **Check Updates**, **Local Update**, **Export Linux**, **Uninstall** and **Offline Package**. They fit at normal and minimum sizes; the toolbar wraps.

Health checks recorded program/generated-launcher hashes, JAR/client helpers, runtime hashes/modules and owned shortcut targets. Modified injector hashes block execution. Repair preserves settings. Older installs without installation metadata require Repair to establish checksums and ownership.

Uninstall defaults to keeping settings; an explicit second choice removes managed settings/friends/profiles/logs/backups. Program moves and owned shortcut/registration removal roll back on failure. Paths/links are bounded; unrelated files, other installations and the retained bootstrapper remain. It was tested only against disposable roots, including real file locks and late rollback failures.

Linux export verifies ZIP structure/member hashes and the Linux client, rejects Windows binaries/native DLL and unsafe/linked/managed-folder destinations, and replaces the ZIP/sidecar transactionally. The Linux bundle omits `install.ps1` and the Windows private runtime; Bash/Python helpers find or provision Java 25. Installer/generated-launcher/source-setup version probes now ignore leading Java options banners.

The updater uses `gopirate2/utilityclients`, skips drafts/prereleases and unverifiable assets, and installs verified `UtilityClient-Update.zip` via staging/rollback. It retains setup and the last installed update under `AppRoot/bootstrapper` for future checks and offline repair. Old bootstrappers need this updater-capable build once; subsequent compatible updates use it.

`dist/package-release.py` creates package manifests, SHA256SUMS and update archives. `dist/bundle-checksums.gradle` is applied in both platform `build.gradle` files. `build-bootstrapper.ps1` includes all C# sources and embedded Linux resources. `install-artifacts.py` checks bundle manifests/member hashes and JAR CRC/helper bytecode. `dist/README.md` documents these actions, update schema, checksum expectations and .NET Framework 4.8.

The management mirror helper lists **34 explicit shared files**, including tests/installers; it does not overwrite Linux-specific implementations. Original new-feature sources/setup are in `utilityclient-repair/management-features/before/utilityclient`; older publication originals remain in `utilityclient-repair/current-fixes/before`.

## Release/update contract

`UtilityClient-Update.zip` contains `Payload.zip`, `LinuxBundle.zip` and `update.json`. Metadata schema 1 records repository/version/build and both bundle hashes. Publishing requires the update ZIP plus its `.sha256` sidecar or GitHub's asset digest. Direct injector client assets also need a digest/sidecar. Existing releases without usable verified update assets are skipped. Nothing was uploaded or tested against a live release server in this work.

Default Windows install/runtime roots are `%APPDATA%/depends` and `%LOCALAPPDATA%/UtilityClient`. Versions/installation registration track shared runtime ownership. Setup/update cache is retained under `bootstrapper`; compatible package updates can replace client/injector/runtime together. **Offline Package** selects the original embedded payload; later offline Repair can use the retained installed update.

CLI maintenance: `--health`, `--export-linux <zip>`, `--uninstall --confirm` (optional `--remove-settings`), `--check-updates`, and `--quiet --update-package <zip> --package-sha256 <digest>`. `--root`, `--app-dir`, `--shortcut-dir` isolate test roots. Injector validation: `java -jar injector.jar --verify cheatclient.jar [--sha256 <digest>]`.

## Environment and successful build workflow

| Item | Value |
| --- | --- |
| Workspace | `C:/Users/shahl/Desktop/importnat` |
| Windows/Linux project | `utilityclient` / `utilityclient/linux` under the workspace |
| Shell | PowerShell on Windows |
| Python | `C:/Python314/python.exe` |
| Java/Javac | `C:/Program Files/Java/jdk-25.0.5.1/bin` |
| C# compiler | `C:/Windows/Microsoft.NET/Framework64/v4.0.30319/csc.exe` |
| Game/client target | Minecraft 26.2, Fabric/Fabric API, Java 25 (`--release 25`) |
| Injector compile target | Java 21; delivered runtime is Java 25 |
| Mod identity/version | `utilityclient` / `1.0.0` |
| Declared dependencies | Minecraft `~26.2`, Java `>=25`, Fabric Loader `>=0.19.3`, Fabric API |
| Git/delegation | No Git commands; no subagents |

The custom `utilityclient-repair/exe-manual-build/BuildCompiler.java` serves explicit dependency classes to Javac, avoiding this sandbox's native canonicalization failure. It is already compiled under `compiler`. It uses `classpath`, `class-index.txt`, complete current `activation-client.args`, `activation-linux-client.args` and `activation-injector.args`. These inputs now include all feature classes; the old summary's omission warning no longer describes them.

```powershell
$featureBuildRoot = 'C:\Users\shahl\Desktop\importnat\utilityclient-repair\exe-manual-build'
& 'C:\Program Files\Java\jdk-25.0.5.1\bin\java.exe' `
  -cp "$featureBuildRoot\compiler" BuildCompiler `
  "$featureBuildRoot\classpath" "$featureBuildRoot\class-index.txt" `
  "$featureBuildRoot\activation-client.args"
```

Use the corresponding Linux/injector argument file for those components. Regression inputs use `activation-*-regression.args` and their staged dependency lists/JARs. Rebuild those staged production class JARs before compiling tests after future source changes, then check every process exit code. Current outputs: Windows **237 sources / 312 classes**, Linux **238 / 314**, injector **26 / 81**.

Do not retry the previously rejected Gradle/native-canonicalization escalations. Do not weaken production Java/Fabric behavior for a build-only sandbox limitation. Normal Gradle/jlink build wiring was updated but not rerun; local artifacts use the working custom compiler, existing verified runtime and C# compiler.

Relevant Minecraft 26.2 GUI API names are `GuiGraphicsExtractor`, `Screen.extractRenderState`, `MouseButtonEvent`, `KeyEvent` and `Minecraft.getInstance().gui.setScreen(...)`. Older GUI API signatures do not compile here.

Packaging helpers `exe-manual-build/package_payload.py`, `publish_outputs.py`, `verify_setup.py`, `verify_published.py` and new `management-features/package_bundles.py` support the new manifest, Linux resource and update format. Component promotion/package scripts remain available; preserve correct Windows/Linux regression-class selection, nested dependencies/native resources, licenses and source fingerprints.

Sequence after future compiled changes: promote component outputs, package component JARs, mirror applicable shared sources, generate both bundles/member checksums, generate the payload/update, compile setup with its four embedded resources, verify setup, publish locally, verify published bytes. Regenerate manifests/hashes whenever packaged members change. Do not restamp old class bytes to disguise stale compilation.

## Verification and runtime boundaries

Both client suites passed profile/import checks, all 119 activation routes, eight action bindings, HUD/AutoXbow/Lunge and prior failure-isolation repairs, and 1,454 moving-pearl intercepts plus 1,282 impossible angles. Current logs are `utilityclient-repair/activation-pearl/windows-InteractionMathChecks.log` and `linux-InteractionMathChecks.log`. Older one-off failed logs are historical; success is the latest suite's final PASS assertions and exit code 0. Deliberate module/lifecycle failure traces in a passing suite are expected.

The injector suite passed integrity/checksum/recovery/progress, runtime/bridge branch/return verification, original missing-GameplayHooks crash reproduction, actual Knot registration, isolated-JVM camera survival and repeated-attach deduplication. Log: `utilityclient-repair/management-features/injector-regression.log`. Runner: `management-features/run_injector_checks.py` with actual cached Fabric Loader/Sponge Mixin/Guava resources. Do not add the flattened `classpath` directory at runtime; duplicate ASM resources make Fabric reject it.

Client test runner: `activation-pearl/run_client_checks.py`, optional `--platform linux` and `--main <class>`. It selects dependencies from cached Minecraft 26.2 metadata and isolates AppData/TEMP. Cached filename/version selection matters; arbitrary flattened libraries are not a correct game runtime classpath.

Native setup tests `dist/check-management.py` passed 13 cases for release fixtures, update/cache, health/repair, both uninstall choices, ZIP/sidecar rollback, real Windows locks and late registration rollback. `dist/check-bootstrapper-ui.ps1` checks real WinForms install/progress/config preservation/launch enablement and normal/minimum-size previews. All 14 broad installer cases also passed against the final published files, including Windows install/launcher/rollback and Linux shell install/launch/delegation, argument errors and missing-runtime behavior.

The Windows sandbox denies `toRealPath()` on the extracted runtime's `conf/security/java.security`. Installer fixtures use a test-process-only installed-JDK Java-home override, exposed as `--test-java-home 'C:/Program Files/Java/jdk-25.0.5.1'` / GUI `-TestJavaHome`. Production is unchanged. The actual private runtime module list was verified without the override: Java 25.0.5.1 with desktop, instrumentation, HTTP and attach. Bash fixture roots are project-relative on Windows to avoid denied ancestor traversal.

No live Minecraft gameplay, native Linux execution or actual online update download occurred. Shell installation and Linux Java sources ran on the Windows host. Future validation on those real targets is additional evidence, not a reason to label completed local source/build/package work partial.

## Final deliverables and completion state

| Artifact | Bytes | SHA-256 |
| --- | ---: | --- |
| [build/bootstrapper/UtilityClient-Setup.exe](C:/Users/shahl/Desktop/importnat/utilityclient/build/bootstrapper/UtilityClient-Setup.exe) | 57887744 | `db51dc943ef43752630f88b26660c11ddaa48ac1069fc26db023ad52e90c99a6` |
| [build/dist/UtilityClient-Linux.zip](C:/Users/shahl/Desktop/importnat/utilityclient/build/dist/UtilityClient-Linux.zip) | 12248851 | `9a26c406eab42832be5efed68e73bab2c28c75b68ec655c4b58cd688ab9dc660` |
| [build/bootstrapper/UtilityClient-Update.zip](C:/Users/shahl/Desktop/importnat/utilityclient/build/bootstrapper/UtilityClient-Update.zip) | 57798810 | `b6bace2578e4fd2326a410aad58165df168c2f54698aba14d14b718eeffe64c1` |
| [build/dist/UtilityClient-1.0.0.zip](C:/Users/shahl/Desktop/importnat/utilityclient/build/dist/UtilityClient-1.0.0.zip) | 12507044 | `9f0a2f537950c2a0dfadbc6db7f94835f06a9a4bc6c13706e65f1f21d2fbe5f4` |
| [build/libs/cheatclient-1.0.0.jar](C:/Users/shahl/Desktop/importnat/utilityclient/build/libs/cheatclient-1.0.0.jar) | 9253258 | `e6c1e94f808fc82369cb04ad607a1d703f7e0b7befc06bfbad70c62b9859b8fa` |
| [linux/build/libs/cheatclient-1.0.0.jar](C:/Users/shahl/Desktop/importnat/utilityclient/linux/build/libs/cheatclient-1.0.0.jar) | 8997630 | `a455a404c5a60835e18f3c32fadf739ef66cab651018c8883f61068f65cb2999` |
| [injector/build/libs/injector.jar](C:/Users/shahl/Desktop/importnat/utilityclient/injector/build/libs/injector.jar) | 2722606 | `1f6302380455253e28c8f66755c66f75f6dcee21f533e33cea693b98125dd62e` |

Send `build/dist/UtilityClient-Linux.zip` plus its `.sha256` to Linux users. The same Linux bundle is in `linux/build/dist/UtilityClient-1.0.0.zip`. Windows setup, update ZIP and both platform bundles/JARs have been refreshed and verified; source snapshots `utilclient.zip`, `linux.zip`, `src.zip` and `src/src.zip` were also refreshed. Exact class bytes, source fingerprints, embedded data and nested CRCs match the built sources.

All requested local implementation is complete. Restart Minecraft before injecting the rebuilt classes. Publishing the generated verified update assets, a native Linux run and live-game testing remain outside what was performed. No further user decision is needed to finish this local delivery.
