# Injector crash fix — 20 November 2026

The crash in `fent.txt` occurred immediately after attachment: Minecraft's `Camera.update` called `com.baggute.cheatclient.GameplayHooks`, which the game classloader could not resolve. The injector could accept an already-loaded older client and install newer runtime calls without checking the helper class or its method signatures.

The injector now checks `LateBridge`, `GameplayHooks` and `ContainerMouseHooks` through the actual Minecraft classloader before installing any game hooks. It verifies all 23 public static method contracts, return types, access and helper initialization, and rejects parent-loaded helpers that cannot resolve the game's child-loader classes. An incompatible or incomplete client reports `FAILED` without installing new hooks.

Both patchers restrict changes to the verified game loader and validate every emitted helper call before returning rewritten bytecode. Runtime transformers are reused on repeated injection. Fabric JARs and their nested dependencies are registered through the live launcher's `addToClassPath` operation, accessed through Fabric's defining classloader, so its code-source registry and URL search agree. Failed nested dependency registration now aborts the load.

Windows and Linux injector sources and release bundles were refreshed. The Windows x64 setup EXE embeds the corrected injector and the existing matching client/runtime.

## Verification

- Compiled all 24 injector production sources for Java 21 and all 7 injector regression sources.
- Reproduced the original `NoClassDefFoundError` using an unguarded camera rewrite with the missing `GameplayHooks` helper.
- Verified rejection for missing classes, wrong return signatures, parent-loaded helpers and failing class initializers. Rejected preflight installs no transformers and retransforms no game classes.
- Verified both transformer callbacks reject target loaders without the required helpers.
- Checked the complete helper contract against the compiled Windows and Linux client JARs.
- Exercised the actual Fabric Knot loader and launcher registration with complete and incomplete client fixtures; compatible fresh entrypoints initialized exactly once.
- Attached the packaged injector to isolated JVMs using actual Knot-loaded camera fixtures. The incompatible client reported `FAILED`; 20 camera frames requested after attachment executed successfully. The compatible client reported `READY` and executed one helper call per frame, including after a second attachment.
- Passed the full injector suite, including real Minecraft 26.2 bytecode hook-site checks, branch/return verification, attachment/progress, merge validation, download identity, atomic writes and UI window geometry.
- Verified EXE architecture, exact embedded payload/hash, compiled injector bytes and ZIP/JAR integrity.

The Windows sandbox denies Java's native path canonicalization for otherwise readable files. The Knot regression fixtures therefore seeded Fabric's existing normalization cache for their own temporary fixture paths using an opt-in test property. This accommodation exists only in regression code; production injector code and the Fabric loader were not modified to bypass path handling. Live Minecraft gameplay was not run.

## Install the correction

Fully close Minecraft and the injector. Run [UtilityClient-Setup.exe](C:/Users/shahl/Desktop/importnat/utilityclient/build/bootstrapper/UtilityClient-Setup.exe), click **REPAIR**, then launch Minecraft and the updated injector. Restarting is required because classes from a previous injector attachment stay loaded until that JVM exits.

The [Linux release bundle](C:/Users/shahl/Desktop/importnat/utilityclient/linux/build/dist/UtilityClient-1.0.0.zip) contains the same corrected injector.

Pre-fix source files and deliverables are preserved under [injector-crash/before](C:/Users/shahl/Desktop/importnat/utilityclient-repair/injector-crash/before). No Git commands were used.

| Artifact | SHA-256 |
| --- | --- |
| UtilityClient-Setup.exe | e100fc678d7cd8cad12752dce77061fbd0aa8a78cccb14c699bea887eb52c3b9 |
| Injector JAR | fde00226dea893f306bdfec20cd607b67a1332864aab2ba03f49a3eb61b6e1eb |
| Payload.zip | c252d13a345ca8cf68b8d69deb63f58bd4ef770694f02f163cdead6bda430999 |
