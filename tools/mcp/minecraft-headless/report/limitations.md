# What this audit can and cannot decide

The audit answers one question per module: **was the description true while the
module was enabled?** It is not a test suite and it does not read the source. A
`BROKEN` row is a claim about observed behaviour in one prepared world, and it has
to be read next to the detail column before it is treated as a defect.

## A high tick count with an empty change list is not proof of a defect

`ticks` and `renders` are the module's own counters, incremented by the wrapped
hooks in `ModuleManager`. They prove the handler ran. They do not prove it did
anything, and they cannot distinguish:

- a module that correctly refuses to act because its condition is not met
- a module whose condition is met but whose packet the server dropped
- a module that is simply a no-op

The fingerprint is what separates those, and the fingerprint only covers what the
bridge can read: position, rotation, food, sprint, sneak, `onGround`, vehicle,
selected slot, held item, hotbar, step height, a block hash, an inventory hash, an
entity count, and the summed health of every living entity within eight blocks. The
last one exists because entity count only changes when something dies: a module
whose whole effect is a hit — Triggerbot, KillAura, AntiMiss, Reach — was invisible
until it happened to kill the target. Both health fields are dropped while the audit
holds a key or has provoked a hit, because vanilla damage is not the module's doing.

Even with that, a module whose whole effect is a packet the server consumes silently
— a rotation the server clamps, an interaction the server refuses, a velocity change
applied server-side — can move the world without moving any of those fields.

## Condition-gated modules flap between runs

Several modules are gated on something the prepared world does not always hold at
the moment of sampling: a keybind, a health or hunger threshold, a crosshair
target, a charge state, a cooldown that started on the previous module's window.
Those rows move between `PASS` and `BROKEN` from run to run with no code change.
Observed across five consecutive runs of the same commit:

| run | PASS | BROKEN | SKIP | the rows that moved |
| --- | --- | --- | --- | --- |
| 1 | 91 | 9 | 18 | AutoClicker, Velocity, Aimbot, AntiMiss, AutoPearlCatch, AutoJumpReset, AutoCrossbow, AutoWeb, AutoEat |
| 2 | 95 | 5 | 18 | Velocity, Aimbot, AutoPearlCatch, AutoJumpReset, BowAimbot |
| 3 | 90 | 10 | 18 | AutoPearlCatch, AutoInstacart, AutoWeb, AutoWalk, AutoPot, AutoEat, WaterWalk, InvManager, Debug, Nametags |
| 4 | 95 | 5 | 18 | KillAura, AutoInstacart, AutoEat, InvManager, BowAimbot |
| 5 | 110 | 7 | 1 | Triggerbot, Velocity, AntiMiss, Reach, AutoStunSlam, AutoInstacart, CartGrabber |

A row that is `BROKEN` in one run and `PASS` in the next is a harness limitation
first and a module finding second. The stable `BROKEN` set across runs is the set
worth reading; a singleton is worth reproducing before it is believed.

Run 5 is the shipped report and the odd one out: it was taken with the player-only
skip off, so the seventeen modules that only act on another player were measured
against the summoned zombie instead of being skipped. That is why `SKIP` drops from
18 to 1 and `PASS` rises by 15 — the same code, a wider measurement. The skip is a
choice, not a fact, and the report records which way it went.

## The player-only skip is a choice, not a fact

`--launch` and `--singleplayer` turn the skip on: a module whose whole purpose is
another player is never enabled, and reads `SKIP / NEEDS_PLAYER`. Without the flag
those modules are measured against a no-AI zombie standing two blocks away. Both
answers are true and they disagree, because "Reach extends attack range" is testable
on a zombie while "SmartWTap reacts to an opponent's click timing" is not.

The report header states which semantics the run used. Compare two reports against
each other only if the line matches.

## What the harness synthesizes, and what that costs

Input is not free. The audit holds the attack key for a module whose description
says "while attacking", issues `/damage @s 4` mid-window for a module that reacts
to being hit, and applies `hunger` amplifier 9 for a module that reacts to hunger.
Each of those makes a previously unreachable code path reachable, and each of them
is also a source of false positives that had to be excluded:

- health is dropped from the fingerprint while a key is held, because vanilla
  damages the crosshair target on its own and that is not the module's doing
- health is dropped when the audit provoked the hit, for the same reason from the
  other direction — the drop the audit caused is not the module's effect either
- the hunger effect is cleared on the way out, so it cannot leak into the next
  module's window

A module that needs an input the harness does not synthesize is not measurable
here. That is a limit of the rig, not a verdict on the module.

## Enchantment provisioning

Modules whose descriptions name BREACH or Lunge need an enchanted stack, not a
plain one. `/item replace` takes no NBT, so the enchantment has to travel in the
item argument:

```
minecraft:mace[minecraft:enchantments={"minecraft:breach":4}]
minecraft:iron_spear[minecraft:enchantments={"minecraft:lunge":3}]
```

The component value is a flat map of enchantment id to level. The `{levels:{...}}`
wrapper is refused. A refused `item replace` leaves the slot untouched, so that
failure is indistinguishable from success unless the slot is cleared first —
provisioning clears all nine hotbar slots before filling them, which is also what
stops one module's kit from being measured against the next module's baseline.

Verified against a live 26.2 client: the flat form lands, an unknown enchantment id
is refused, and an enchantment that cannot go on the item (breach on a spear) is
refused. The component is therefore genuinely parsed and validated rather than
silently dropped. What the bridge cannot show is the enchantment level on the
resulting stack — `state.hotbar` reports registry ids only — so the confirmation
that a level actually landed is the module acting on it, not a readback.

## What is deliberately not measured

- **Rendering.** `renders` counts hook invocations. The audit does not screenshot,
  diff frames, or read the framebuffer, so "it drew something" is not established —
  only "the render hook ran".
- **Server-side effects.** A packet the server accepts and acts on is invisible
  unless it changes a world field the bridge reads.
- **Second-player behaviour.** Modules in `NEEDS_PLAYER` are skipped: single-player
  has one player. They are not broken, they are untested.
- **Third-party integrations.** Baritone reaches its API by reflection and does
  nothing when it is absent. Reported as `SKIP / OPTIONAL_DEPENDENCY`.
- **Anything in a real match.** The world is flat stone, noon, clear weather, no
  mob AI, resistance IV. Latency, packet loss, anti-cheat and real opponents are
  outside the rig entirely.
