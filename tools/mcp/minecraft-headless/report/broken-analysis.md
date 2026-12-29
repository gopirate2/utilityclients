# The seven BROKEN rows, read against the source

Run of 2026-11-12 (report.md, PASS 98 / BROKEN 7 / STUB 1 / SKIP 13, player-only
skip on). Every row below was opened in the source and traced to the condition that
stopped it. Six are conditions the prepared world does not create. One is a
candidate defect worth a second look.

The set flaps between runs — see limitations.md — so treat this as a reading of one
run, not a stable list.

## Triggerbot — `combat/Triggerbot.java`

Description: "Attacks the entity under your crosshair."

Gate: `mc.crosshairPickEntity` must be a living entity inside range. The world prep
puts a **block** under the crosshair (`setblock ~ ~1 ~3`) and a zombie two blocks to
the side. Nothing is under the crosshair, so the module correctly does nothing.

Verdict: **harness gap.** The crosshair target is a block, not an entity. A fix is
to summon the no-AI zombie directly on the crosshair line instead of beside it — one
`/summon` at `~ ~1.2 ~3` — which would let Triggerbot, AimAssist, KillAura and
AutoMace all measure against a target the crosshair actually covers.

## Velocity — `combat/Velocity.java`

Description: "Scales knockback taken from hits and explosions."

Gate: `onlyWhenTargeting` must see a recent fight, and the module needs an incoming
knockback packet. `/damage @s 4` was issued mid-window, but `/damage` applies damage
without a knockback impulse, so the handler had nothing to scale.

Verdict: **harness gap.** The provocation damages without displacing. A real
knockback needs an entity to hit the player — a zombie with `NoAI` disabled, or
`/execute summon` with a melee attack — which is the same fix as Triggerbot's.

## AimAssist — `combat/AimAssist.java`

Description: "Smoothly aims your view toward the nearest target."

Gate: `requireLeftClick.get() && !mc.options.keyAttack.isDown()` returns early from
`onRenderFrame`. The default for `requireLeftClick` is true, the description contains
no input word, so `INPUT_HINT` did not hold the attack key. The module never ran its
rotation path.

Verdict: **harness gap, and a one-line one.** `INPUT_HINT` needs to hold attack for a
description that says "aims" as well as one that says "attacks". This is the same
class of bug as the `\battack\b` / "attacking" mismatch already fixed.

## AutoPearlCatch — `combat/AutoPearlCatch.java`

Description: "Throws a pearl then a wind charge to catch it mid-flight."

Gate: `activate.getKey() == -1 || keyCode != activate.getKey()` — the module is
entirely keybind-driven and `activate` has no key bound by default.

Verdict: **harness gap.** A keybind-only module cannot be measured by toggling it.
The bridge can set a `KeyMapping` down, but not fire the module's own
`KeybindSetting`. Measuring it needs either a default bind or a bridge endpoint that
fires an action bind.

## KillAura — `combat/KillAura.java`

Description: "Silently attacks entities around you."

Gate: none that the world fails — a zombie at 2.8 blocks is inside the default
range. It was measured with attack held, which means vanilla swung at the same
target, which means the damage it dealt is indistinguishable from the module's.

Verdict: **measurement limitation, not a defect.** A module whose whole effect is a
swing on a target the player is already swinging at cannot be separated from vanilla
by any world fingerprint. It passed in three of five runs for exactly this reason —
whichever side won the race that tick.

## AutoPot — `combat/AutoPot.java`

Description: "Splashes a hotbar instant health potion on yourself when health is low."

Gate: health must be under the configured threshold. World prep applies resistance IV
and the player starts at full health, so the module never fired.

Verdict: **harness gap.** The fix is the same `/damage` provocation the audit already
issues for AutoJumpReset, extended to this module: 8 damage crosses a typical
threshold and resistance IV keeps the player alive. Note the module also needs a
splash potion in the hotbar, which `KIT_HINTS` provisions as a plain `potion` — an
instant-health splash is a different stack.

## AutoTotem — `player/AutoTotem.java`

Description: "Moves an inventory totem into the offhand slot."

Gate: none obvious. The source scans inventory slots 0-35 for
`Items.TOTEM_OF_UNDYING`, refuses while a screen is open, while the cursor holds a
stack, while the offhand already has a totem, and when `replaceHeld` is off and the
offhand is occupied. Then it calls `InventoryUtils.swapPlayerSlots`. A totem was
provisioned into hotbar slot 0, the offhand was empty, and nothing moved — the
inventory hash did not change.

Verdict: **candidate defect.** This is the one row of the seven that is not explained
by a missing world condition. Worth reproducing by hand: put a totem in the hotbar,
empty the offhand, enable AutoTotem, and watch whether the offhand fills. If it does
not, the fault is in `InventoryUtils.swapPlayerSlots` or in the
`containerMenu != inventoryMenu` guard, not in the scan.

## What this says about the rig

Six of seven BROKEN rows in this run are the harness not creating the condition, not
the module failing. That ratio is the honest state of the rig: it can prove a module
*moved the world*, and it cannot yet prove a module *did the thing the description
names* when the thing requires a live target, a keybind, or a specific stack. The
four fixes that would move the needle, in order of value:

1. summon the target on the crosshair line rather than beside it
2. hold attack for descriptions that say "aims"
3. provoke with a real knockback instead of `/damage`
4. give keybind-driven modules a default bind under the audit's control
