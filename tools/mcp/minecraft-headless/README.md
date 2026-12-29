# minecraft-headless

MCP server and description-driven audit runner for the UtilityClient dev instance.

The audit answers one question per module: **was the description true?** Not "did
the tick handler run" — a handler that returns immediately runs and does nothing,
and a counter that moves cannot tell those apart.

## What is in here

```
mcp.json                        client config entry (repo root)
tools/mcp/minecraft-headless/
  server.mjs                    MCP server, stdio JSON-RPC
  audit.mjs                     the runner and the report writer
  lib/bridge.mjs                HTTP client for the in-game bridge
  lib/supervisor.mjs            launches and kills the dev client
  report/report.md              generated
  report/report.json            generated
  report/limitations.md         what the verdicts can and cannot decide
```

The in-game half lives in the mod:

```
src/client/java/com/baggute/cheatclient/testing/TestBridge.java
src/client/java/com/baggute/cheatclient/testing/ModuleStats.java
```

## The three halves

**The bridge** is a loopback HTTP server inside the client. It compiles into the
jar and stays shut unless `-Dutilityclient.bridge.port=<n>` is set, which only
the Gradle run wiring in `build.gradle` ever does. It is bound to loopback and
has no auth because nothing off the machine can reach it.

**The supervisor** starts the dev client through Gradle. `runClient` is the only
launch path that already has the remapped Minecraft jar, the assets and the mod
on the classpath, so the rig does not try to assemble a classpath of its own.

**The audit** drives the bridge: enable a module with its counters zeroed, let
the client tick, read the effect, disable it, classify.

"Headless" here means **unattended**, not windowless. Minecraft is a GLFW
application; there is no supported way to run the client with no window, and a
fake display would change the render path the audit is measuring. The client
opens a window and the audit drives it without a human touching it.

## Running it

### Through MCP

`mcp.json` at the repo root registers the server. The tools are:

| tool | what it does |
| --- | --- |
| `client_launch` | start the client, quick-play into a world, wait until in-world |
| `client_status` | is the process alive, which port, stderr tail |
| `client_stop` | kill the process tree |
| `client_state` | position, rotation, health, food, sprint, held item, hotbar, paused, ticks |
| `client_world` | rolling block hash, entity count, hotbar hash |
| `module_list` | every module: description, class, enabled, counters, stage, settings |
| `module_toggle` | switch one module, zeroing its counters first |
| `stage_board` | stage history and transition counts |
| `client_log` | tail of the client's own log |
| `audit_run` | full audit, writes `report/report.md` and `report/report.json` |

Typical sequence:

```
client_launch  { "world": "New World" }
module_list    {}
module_toggle  { "name": "LungeSwap", "on": true }
client_state   {}
client_world   { "radius": 8 }
audit_run      { "dwellMs": 2500 }
```

### From the shell

```bash
# launch a client and audit everything
node tools/mcp/minecraft-headless/audit.mjs --launch --world "New World"

# audit one module against an already-running client
node tools/mcp/minecraft-headless/audit.mjs --port 7845 --filter LungeSwap

# the client on its own, bridge on a known port
./gradlew runClient -PbridgePort=7845 -PquickPlay="New World"
```

## Bridge endpoints

All responses are JSON with an `ok` field. Mutating calls are marshalled onto
the client thread with a 30 s bound, so nothing touches the level from an HTTP
thread and nothing hangs.

| endpoint | method | body |
| --- | --- | --- |
| `/health` | GET | pid, port, uptime, client tick and frame counters |
| `/state` | GET | player and world snapshot, hotbar, paused flag, step height |
| `/world?radius=8` | GET | rolling block hash, entity count, hotbar hash |
| `/modules` | GET | every module with counters, stage, settings |
| `/module?name=&on=&reset=` | POST | toggle one module |
| `/stages` | GET | overlay lines plus per-module history |
| `/reset?name=` | POST | zero counters, one module or all |
| `/input?key=&down=` | POST | hold or release a vanilla key |
| `/command?cmd=` | POST | run a vanilla command as the player |
| `/log?lines=` | GET | tail of the client log |
| `/shutdown` | GET | stop the listener |

The 30 s bound is deliberate. It started at 5 s and starved on the first run: the
client logged `Can't keep up! Running 30890ms or 617 ticks behind` during chunk
load, both pool threads timed out waiting on the render thread, and every request
after that failed. A bound exists to stop a wedged run, not to fail a busy one.

## Preparing the world

A raw dev world makes the audit measure its own limitations. Before any module is
touched the runner builds a world the modules can act in:

```mcfunction
gamerule minecraft:doMobSpawning false      # entity count becomes the audit's own doing
gamerule minecraft:doDaylightCycle false    # render modules see a stable image
gamerule minecraft:randomTickSpeed 0
kill @e[type=!minecraft:player]             # clears accumulated mobs and drops
time set noon
weather clear
summon minecraft:zombie ~4 ~ ~4 {NoAI:1b,Silent:1b,Tags:["uc_audit_target"]}
effect give @s minecraft:resistance 999999 4 true
```

Gamerules are **namespaced in 26.2**. A bare `gamerule doMobSpawning false` is
rejected with `Incorrect argument for command` and leaves the world spawning
mobs, which quietly destroys the entity-count signal.

Cheats are proven rather than assumed: the runner writes `minecraft:stone` into
`hotbar.8` and reads it back. An entity count cannot prove `/summon` ran, because
the world already had mobs in it.

Each module then gets the items its description names, written straight into the
hotbar with `/item replace entity @s hotbar.N`. `/give` is not used: it fills the
first free slot of the whole inventory and the modules only search slots 0-8.

Enchanted prerequisites travel in the item argument, because `/item replace` takes
no NBT: a module that names BREACH gets
`minecraft:mace[minecraft:enchantments={"minecraft:breach":4}]` and a module that
names Lunge gets `minecraft:iron_spear[minecraft:enchantments={"minecraft:lunge":3}]`.
The component value is a flat map of enchantment id to level; the `{levels:{...}}`
wrapper is refused, and because `item replace` leaves the slot untouched on a
refused command that failure is indistinguishable from success unless the slot is
cleared first — which is why provisioning clears all nine slots before filling them.
There is no `minecraft:spear` item in 26.2 — spears are `*_spear` — so a bare
`spear` was refused by the server and four modules read `NO_KIT` against a hotbar
that could never have held one.

Two more inputs are synthesized when the description asks for them: the attack key
is held for a module whose text says "while attacking" (Aimbot is gated on
`keyAttack.isDown()`), and `/damage @s 4` is issued mid-window for a module that
reacts to being hit (AutoJumpReset watches for a health drop). Neither is counted as
the module's own effect: health is dropped from the fingerprint in both cases.

## How a verdict is reached

Signals are collected per module: `ticks`, `renders`, `errors`, stage
`transitions`, and a fingerprint of position, rotation, food, sprint, selected
slot, hotbar, block hash, entity count, hotbar hash and the summed health of every
living entity within eight blocks. The two health fields are volatile and are
dropped while the audit is holding a key or has provoked a hit — vanilla damage is
not the module's doing in either case.

The description decides what is expected:

- names something on screen → **render**
- names an action → **world**
- names neither → **passive**
- is a catalogue entry with no implementation (`ApexModule`) → **label**

Then:

| verdict | reason | meaning |
| --- | --- | --- |
| BROKEN | `EXCEPTION` | a hook threw |
| BROKEN | `ENABLE_REFUSED` | `setEnabled(true)` did not stick |
| BROKEN | `NO_TICK` | enabled, client ticked, neither hook advanced |
| BROKEN | `MISMATCH_NO_RENDER` | promises drawing, drew nothing, changed nothing |
| BROKEN | `MISMATCH_NO_EFFECT` | promises an action, no stage transition, nothing changed |
| STUB | `LABEL_ONLY` | description promises behaviour, the class implements none |
| SKIP | `NO_KIT` | the description names an item that is not in the hotbar |
| SKIP | `NEEDS_PLAYER` | the module only acts on another player; single-player has one |
| SKIP | `OPTIONAL_DEPENDENCY` | the description names a mod that is not installed |
| SKIP | `BRIDGE` | the client did not answer |
| PASS | — | the signal matched the description |

`SKIP` is not a softened `BROKEN`. "No obsidian in the inventory" is a fact about
the world, not a defect in the code, and reporting it as broken would bury the
real failures under forty false ones. `NEEDS_PLAYER` is the same kind of fact:
`Reach` selects with `instanceof Player` and a summoned zombie is not one, so the
measurement is impossible rather than the module broken.

Nothing is measured until the tick loop is keeping up. The runner samples
`clientTicks` twice a second apart and waits for at least 8 tps before the first
module; measuring a client that is still loading chunks reports every module as
doing nothing.

## Requirements

- Node 18 or newer (global `fetch`).
- The dev instance must already have run once so `run/` has assets and a world.
- `run/options.txt` gets `pauseOnLostFocus:false` written by the supervisor. A
  paused singleplayer game stops calling the client tick, and every module then
  reads as dead.
