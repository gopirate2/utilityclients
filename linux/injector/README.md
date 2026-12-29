# injector

Two things: attach to a running JVM (hooks, an entry point, an extra jar), and load
the client mod itself into a game that is already running.

Standalone, double-clickable agent loader. Separate build from the mod on purpose:
an agent jar is loaded into someone else's JVM, so it may not depend on Loom,
Minecraft, or Fabric — this one needs nothing but the JDK.

## Build

```bash
./gradlew -p injector jar
# -> injector/build/libs/injector.jar
```

## Use

Double-click **`run-injector.cmd`**, not the jar. Pick a process, press **Inject**.

The script resolves a JDK 21+ itself (JAVA_HOME, then the usual install roots) and
uses `java`, not `javaw`, so a failure shows a stack trace instead of a dialog
that says nothing.

### Why not double-click the jar

Windows opens `.jar` with whichever Java was installed last. On this machine that
is `jarfile="C:\Program Files (x86)\Java\jre1.8.0_501\bin\javaw.exe" -jar "%1"`,
and a Java 8 JRE cannot load a class file built for 21:

```
UnsupportedClassVersionError: com/baggute/cheatclient/injector/InjectorMain
has been compiled by a more recent version of the Java Runtime
(class file version 65.0), this version only recognizes up to 52.0
```

`javaw` has no console, so that becomes "A Java Exception has occurred" and
nothing else. Either use the launcher, or point the association at a real JDK:

```bat
rem per-user, no admin needed, and reversible by deleting the key
reg add "HKCU\Software\Classes\jarfile\shell\open\command" /ve /d "\"C:\Program Files\Common Files\Oracle\Java\javapath\javaw.exe\" -jar \"%1\" %*" /f
```

That changes how *every* jar on the machine opens, so use the launcher unless you
want that.

The window lists every Java process on the machine, tags the Minecraft ones, and
opens a loopback log channel so you can watch the target as it happens. Options:

| Field | What it does |
|---|---|
| Hook `a.b.C#method` | Rewrites that method so entry and exit stream into the log pane. Blank = no hook. `#*` (or no `#`) = every method in the class. |
| Extra jar | Appends a jar to the target's system classpath, which is the parent of Fabric's loader, so its classes become loadable by the game. |
| Run entry point | `a.b.C` calls `main(String[])`, `a.b.C#method` calls a static no-arg method. Runs after the extra jar is appended. |

## Command line

```bash
java -jar injector.jar --list
java -jar injector.jar --inject 12345 --hook net.minecraft.client.Minecraft#tick --wait 5
java -jar injector.jar --inject 12345 --jar mods/mymod.jar --run a.b.Entry
java -jar injector.jar --jvm-args          # -javaagent: for a launcher
```

`--wait 0` (the default) streams until Ctrl-C.

## Loading the client into a running game

```
--mod build/libs/cheatclient-1.0.0.jar
```

Fabric discovers mods at launch and never again, so a jar dropped into `mods/` after
the fact is inert. This path skips discovery entirely:

1. opens `java.net` to the agent, because `URLClassLoader.addURL` is protected and
   Kot's loader is a `URLClassLoader`;
2. appends the jar **and** every nested `META-INF/jars/*.jar` (cloth-config,
   seedfinding, latticg) to that loader — without the nested ones the client dies
   on its first seedfinding reference;
3. registers each `*.mixins.json` with Mixin's runtime;
4. instantiates every `net.fabricmc.api.ClientModInitializer` in the jar and calls
   `onInitializeClient()`;
5. calls `setScreen` on the render thread to open the click GUI.

Step 5 exists because `KeyMappingHelper.registerKeyMapping` is a load-time call: a
key binding added after the input pass is built may never be polled, and a working
injection that answers no key looks exactly like a broken one.

**No mod-list entry, because Fabric never saw the jar.** That is the whole trick,
and it is also why the client had to be shipped as a loadable jar rather than as
code the agent carries.

### SeedCrackerX

Its vendored version tables stop at 1.21, and asking seedfinding's `VersionMap` for
26.2 NPEs inside `MCVersion.isNewerThan`. Both `SeedCracker.onInitialize` (clamps to
`v1_21`, then lets per-feature guards fail individually) and `UtilityClient` (wraps
the whole call) now contain it: a broken finder table can never abort client init
again. That crash was the reason the GUI never appeared.

### Known limits of `--mod`

- Mixins apply to classes loaded **after** injection. `Minecraft`, `Hud` and the
  other early classes keep their original bytecode, so the mixin-driven modules
  (ESP, render hooks) stay dormant. Everything built on Fabric API events — the
  click GUI, keybinds, module ticks — works.
- The access widener (`seedcrackerx.aw`) is applied at launch and cannot be added
  later; the seed-cracker's render path needs it.
- Nested jars are unpacked to temp and left there for the life of the process.

## Into a mod (persistent)

```
ModMerger merge <host.jar> <client.jar>     # or the UI's "into a mod" tab
ModMerger remove <host.jar>
```

Fabric reads one `fabric.mod.json` per jar, so the merge produces a single mod:
the host keeps its id, name and version, and the client's classes, mixin configs,
nested jars and entrypoint are appended to *that* metadata. The mod list shows the
host and nothing else — there is no second row to notice.

- The host is copied to `<name>.jar.uc-backup` before anything is written.
- A second merge into the same jar is refused until the first is removed.
- `remove` moves the backup back; the jar is byte-identical to the original.
- Windows refuses to replace a jar that is still open, so both zips are closed
  before the swap, and a failed swap deletes the backup instead of stranding it.

This is persistent because Fabric loads it normally at launch. Nothing about it is
memory-only, so it survives restarts until you remove it.

## Fetching the client instead of shipping it

The UI's **repo** button, or `java -cp injector.jar com.baggute.cheatclient.injector.RemoteClient [owner/repo] [path]`.

- Tries the newest release asset named `cheatclient*.jar`, then the contents API
  at the given path.
- Token from `UC_GITHUB_TOKEN`, else `~/.uc/token` (written `chmod 600`); the UI
  asks once. Nothing reads, prints or stores it in the project.
- Downloads to `~/.uc/cheatclient.jar`, checks the `PK` magic, and refuses a JSON
  error page saved under a `.jar` name.
- A private repo answers 404 without a token, not 403 — the message says so.

### Releasing without a .jar asset

GitHub refuses the `.jar` extension on some accounts. Publish a zip instead:

```
./gradlew releaseZip        # -> build/release/cheatclient.jar.zip
```

Upload that as the release asset. The injector accepts either shape — a bare jar
passes straight through, a zip is opened and the inner jar taken out — so the
person downloading never has to rename or extract anything.

```
java -cp injector.jar com.baggute.cheatclient.injector.RemoteClient unpack <in> <out>
```

## Arch Linux

```
sudo pacman -S jdk-openjdk
./gradlew -p injector jar
./injector/run-injector.sh
```

The injector is plain Java with no platform-specific code, so `run-injector.sh` is
the whole port: it finds a JDK 21+, refuses to run the jar on anything older, and
execs the same class as the `.cmd`. Prism's instances are located through
`XDG_DATA_HOME`, `~/.local/share`, and the Flatpak path
(`~/.var/app/org.prismlauncher.PrismLauncher/data`) — `/usr/share` is not consulted
because the profile data is never there.

## Late init: what attach can and cannot do

Attaching to a game that is already running is late by definition. Two things in
Minecraft are built before any agent arrives:

- the key-mapping registry — `KeyMappingHelper.registerKeyMapping` throws
  `IllegalStateException: GameOptions has already been initialised`;
- every already-loaded class — `Hud`, `Minecraft`, the render pipeline — keeps its
  original bytecode, because mixins only apply where the loader controls the read.

So a runtime session sets `utilityclient.lateInit` and the client adapts: it skips
the registry and edge-detects Right Shift / Right Ctrl / grave by polling GLFW, and
it never crashes on the missing registration. That makes modules, Fullbright, the
click GUI and the terminal work. It cannot bring back HUD rendering, because the
mixin that draws it was never applied.

**If you want the whole client, use "into a mod".** It loads at launch, so mixins
apply, keybinds register normally, and every feature is live.

## Stealth

On by default (`--stealth`, `--visible` turns it off). An injected session:

- has no entry in the mod list — Fabric never scanned it;
- writes `utilityclient.json` to `%TEMP%\.uc` instead of the instance's `config/`;
- logs no `[UtilityClient] initialized` line into `latest.log`;
- leaves the `mods/` folder untouched.

What it does not do: a transformed Minecraft class is still a transformed class, so
a live class dump or a bytecode comparison sees the hooks. Nothing running inside a
process hides from someone reading that process. This is a clean-looking session, not
a memory-safe one.

## What the agent actually does

1. Opens the log channel back to the injector, so every later step reports.
2. Appends `--jar` to the target's system classpath (`appendToSystemClassLoaderSearch`).
3. Invokes `--run` out of that jar.
4. Reports whether `net.minecraft.client.Minecraft`, `FabricLoader` and
   `com.baggute.cheatclient.UtilityClient` are loaded, and if the client is there
   it calls `InjectorBridge.mark(...)` in the game's own classloader — that is
   what flips the in-game chip from `fabric` to `injected`.
5. Installs the hook transformer and retransforms any matching class already
   loaded. Classes loaded later are caught by the transformer when they load.

The hook payload (`AgentHooks`, `AgentLog`) is a separate JDK-only jar nested at
`bootstrap/hooks.jar` and appended to the **bootstrap** classloader. It must never
be a top-level class in injector.jar: `loadAgent` puts injector.jar on the system
classpath, and Fabric's Knot refuses to expose anything it finds there —

```
ClassNotFoundException: can't load class ...AgentHooks at injector.jar as it
hasn't been exposed to the game
```

which surfaces later as `NoClassDefFoundError` inside `Minecraft.tick`, i.e. a
crash. Bootstrap is the one loader every other loader can see. Before rewriting
any method, the transformer resolves the payload through that class's own loader
and skips the class if it cannot, so a hook can never link-break the game.

The transformer adds two instructions per method and removes nothing: `LDC` +
`INVOKESTATIC AgentHooks.enter` at entry, and `AgentHooks.exit` before every
return opcode. Max stack is recomputed because the added `LDC` pushes a value the
original frame did not account for. A class that fails to transform is left
untouched rather than half-rewritten.

`<init>`, `<clinit>`, lambdas, abstract and native methods are skipped — a hook
call there can run before linkage settles.

## Verification

Attach and hooking are tested against a plain JVM, no Minecraft required:

```bash
javac -d out injector/test/Target.java
java -cp out Target &
java -jar injector/build/libs/injector.jar --inject <pid> --hook Target#spin --wait 4
```

Expected: `instrumented Target#spin`, `hooks active on 1 class(es)`, then a
`->`/`<-` pair per loop iteration.

## Limits

- Attach needs a full JDK 21+ on the *injector* side (`jdk.attach`), and the
  target must not have attach disabled. Java 8 cannot run this at all — the
  attach API arrived in 9 and the jar targets 21.
- This cannot retrofit Fabric into a vanilla game. If the mod is not installed,
  the agent says so instead of pretending.
- Hooks log; they do not change behaviour. Argument capture is not implemented.
- An extra jar passed with `--jar` is visible to the system classloader only.
  Fabric's Knot ignores system-path jars, so the game itself will not see those
  classes; adding a real Fabric mod at runtime needs `fabric.addMod`, which this
  does not do yet.
