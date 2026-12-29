# ollie-inject

Runtime bytecode injector for Minecraft running under Fabric: attaches to a live
JVM through the Attach API and rewrites already-loaded classes with ASM.

Two artifacts:

- **agent.jar** — loaded *into* the game. `Agent-Class: dev.ollie.inject.Agent`,
  `Can-Retransform-Classes: true`, `Can-Redefine-Classes: true`. Shaded ASM 9.6.
- **attacher.jar** — runs outside, finds the game process, calls `loadAgent`.

## Build

```bash
./gradlew buildAll
```

Outputs, both in the root `build/libs`:

```
build/libs/agent.jar
build/libs/attacher.jar
```

Java 17 bytecode; build with any JDK 17 or newer. Requires a JDK, not a JRE —
`com.sun.tools.attach` lives in the `jdk.attach` module.

## Find the process

```bash
jps -l
```

Look for `net.fabricmc.loader.impl.launch.knot.KnotClient` (Prism may show
`org.prismlauncher.EntryPoint` — same process). Or let the attacher guess:

```bash
java -jar build/libs/attacher.jar
```

It matches any JVM whose display name contains `minecraft` or `fabric`, and refuses
to guess when there are several candidates.

## Run

```bash
java -jar build/libs/attacher.jar <pid>
```

Optional flags:

```bash
java -Dinject.target=net.minecraft.client. -jar build/libs/attacher.jar <pid>
java -Dagent.jar=/abs/path/agent.jar -jar build/libs/attacher.jar <pid>
java -jar build/libs/attacher.jar <pid> /abs/path/agent.jar
```

Look for this in the game's log:

```
[ollie-agent] attached: target prefix 'net.minecraft.'
[ollie-agent] hook class on the bootstrap loader: ...
[ollie-agent] hit net/minecraft/client/Minecraft via knot//net.fabricmc.loader.impl.launch.knot.KnotClassLoader
[ollie-agent] retransforming N loaded class(es) under net.minecraft.
[ollie-agent] patched N, skipped 0
```

and then one line per call:

```
[ollie-hook] net.minecraft.client.Minecraft#tick
```

## The path rule

`loadAgent` takes a **filesystem path the target process can open**, not a path
relative to you. `agent.jar` must sit at the same absolute path the attacher passes
in — that is why both jars are built into one `build/libs` and the attacher defaults
to the `agent.jar` beside itself. Moving one without the other gets you
`agent.jar could not be loaded`.

## Why the agent jar is not appended to bootstrap

It carries ASM. Anything on the bootstrap search path is resolved **before** every
other loader, so appending the agent jar would hand Fabric's Mixin this jar's
ASM 9.6 instead of the version the loader ships. Only `Hooks.class` — extracted to a
one-entry temp jar at attach time — goes on bootstrap, because patched methods link
against it and nothing else.

## Verified

Test target in `test/net/minecraft/Target.java` (dummy, prints a pid and spins):

```bash
javac -d /tmp/ollie-test ollie-inject/test/net/minecraft/Target.java
java -cp /tmp/ollie-test net.minecraft.Target > /tmp/target.log 2>&1 &
java -jar ollie-inject/build/libs/attacher.jar <pid from /tmp/target.log>
grep '\[ollie-hook\]' /tmp/target.log | head
```

## ASM version and class file majors

ASM 9.6 reads class files up to Java 22 (major 66). Minecraft 1.20.2 ships Java 17
(major 61) and Fabric ships its own newer ASM for the loader, so 9.6 is correct for
the target here. Attaching to something built by a JDK 25 compiler fails with
`Unsupported class file major version 69` on the **agent's** copy of ASM — the agent
logs that explicitly and tells you to bump `org.ow2.asm`. Bumping the dependency is
a one-line change in `agent/build.gradle.kts`; nothing else here depends on the
version.

The agent's ASM is shaded and stays on the system classloader precisely so a newer
or older copy can never shadow the one Fabric's Mixin uses.

## Limits

- Only already-loaded classes are patched. A class loaded *later* is caught by the
  registered transformer, but a retransform does not run mixins.
- `getAllLoadedClasses()` requires the target to allow attach; some hardened JVMs
  refuse, and that surfaces as `AgentInitializationException`.
- Constructors and static initialisers are skipped.
