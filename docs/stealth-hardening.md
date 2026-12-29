# Stealth hardening — GrimAC / Vulcan / ML SAC

Scope: every module that writes player rotation, sends an interaction, swaps a
hotbar slot, places a block, or moves the player.

Build: `.\gradlew.bat compileClientJava --offline` → BUILD SUCCESSFUL.
63 registered modules across 64 source files (the audit table lists 119 rows:
registered modules plus their per-feature rows).

---

## 1. The model

Three checks used to live in each module separately. They now live in
`util/Stealth.java`, and the per-module code cannot get around them:

| Guarantee | Enforced by | Effect |
| --- | --- | --- |
| One rotation per tick, no attack on a rotation tick | `Stealth.markRotation()` / `canAttack()` | rotate on T, hit on T+1 |
| One attack packet per tick | `Stealth.attack()` | a second call in the same tick degrades to a swing |
| Charge bypass, for shield pressure only | `Stealth.attackUncharged()` | skips the 0.95 floor; keeps reach, phase and one-packet-per-tick |
| Reach | `Stealth.reachLimit()` = `entityInteractionRange() + 0.5` | eye-to-hitbox, not centre distance |
| Block reach | `Stealth.blockReachLimit()` = `blockInteractionRange() + 0.5` | same, for `useItemOn` |
| Charge | `Stealth.strengthReady()` = `getAttackStrengthScale(0.5f) >= 0.95` | no early swings |
| Swap phase | `Stealth.swapSlot()` / `swapBlocked()` | no swap on an attack or rotation tick |
| Hotbar choke point | `ModuleUtils.select()` → `Stealth.swapSlot()` | every slot change is phase-marked |

`Stealth.beginTick()` is called once per client tick from
`ModuleManager.onTick()`. Modules tick at `END_CLIENT_TICK`, so a rotation written
on tick T is on the wire in the player's own movement packet on tick T+1 — before
that tick's module code runs. The rotation therefore always precedes the hit it
was aimed for, without any module sending a `ServerboundMovePlayerPacket.Rot` by
hand.

## 2. Rotation — TASK 1

`module/combat/AimPipeline.java` is the only class that writes `setYRot` /
`setXRot`. Two write paths, both quantised and both marking the tick:

- `rotateTo(...)` — fractional approach, capped at `1 / MIN_TRAVEL_TICKS` of the
  remaining angle per tick (`MIN_TRAVEL_TICKS = 4`, so a 180° turn takes at
  least four ticks regardless of the speed slider).
- `tickRotate(...)` / `steer(...)` — explicit degree ceiling per tick, used where
  the caller already solved the angles.

Quantisation:

```
step = mouseGcd(mc) = f^3 * 1.2,  f = sensitivity * 0.6 + 0.2
```

That is the exact arc one mouse pixel produces in 26.2 (`MouseHandler.turnPlayer`
scales by `f^3 * 8.0`, `Entity.turn` multiplies by `0.15`). Every emitted delta is
rounded to a whole multiple of that step, so the wire only ever shows rotations a
hand at that sensitivity could produce.

Jitter is added **in pixels, before the multiply** (`quantizeJittered`), as a
decaying random walk rather than an independent sample per tick — white noise is
its own signature. `DEFAULT_DRIFT_PIXELS` is 1.0, so the tremor stays inside one
pixel per axis and the result never leaves the GCD grid. Adding degrees of noise
after the multiply would hand a checker exactly the remainder the quantiser just
removed.

`snapTo()` was deleted; it had no callers left and would have reintroduced
instant snaps.

## 3. Attack and reach — TASK 2

- Every combat module clamps its range with `Stealth.reachLimit(player)`; the
  sliders can only pull the number in. KillAura and Triggerbot top out at 3.0 /
  3.5 and are additionally clamped to the arbiter.
- Reach is measured eye-to-hitbox (`Stealth.eyeToHitbox`). Centre distance
  understates the gap on a wide entity and overstates it on a tall one; the
  server measures the box.
- `Stealth.attack(mc, target, swingAnimation)` is the only path to
  `gameMode.attack`. `Stealth.piercingAttack(...)` is the only path to
  `gameMode.piercingAttack`. Both refuse a tick that rotated or swapped, and a
  second attack in the same tick becomes `LocalPlayer.swing` — animation and
  click rate stay honest, packet count stays at one.
- `AntiMiss.shouldBlock` now tests `Stealth.inEntityReach` instead of a flat 3.0,
  which was rejecting hits the server accepts and accepting hits it drops.
- `ApexImpl.target(mc, range)` clamps the caller's request to the arbiter limit —
  one fix for every Apex call site that asked for 4.2 / 5.0.

## 4. Swapping — TASK 3

`Stealth.swapSlot()` refuses when `attackedThisTick || rotatedThisTick`, and
`ModuleUtils.select()` delegates to it, so every hotbar switch in the client is
phase-marked at a single choke point.

Multi-phase machines, one packet class per tick:

| Module | Sequence |
| --- | --- |
| LungeSwap | EQUIP → AIM → ATTACK (sprint + `piercingAttack`) → RETURN |
| AutoMace | EQUIP → AIM → ATTACK |
| AutoStunSlam | axe swap → axe hit → mace swap → mace slam → restore |
| AutoBreachSwap | swap → swing → restore |
| AutoPot | SELECT → AIM → THROW → RETURN |
| AutoPearlCatch | SWAP_PEARL → THROW_PEARL → WAIT_CHARGE → SWAP_CHARGE → AIM_CHARGE → THROW_CHARGE → RESTORE |
| AutoXbow / AutoCrossbow | swap → charge → AIM (steered) → SHOT (use packet, no rotation) |
| ShieldBreaker | EQUIP → ATTACK → SPAM (hit, swing, hit, swing) → RETURN |

`AutoTotem`, `InvManager`, `CartGrabber` are gated on
`Stealth.swapBlocked() || Stealth.attackedThisTick()` (CartGrabber additionally on
`rotatedThisTick`), so a container click never shares a tick with a rotation, an
attack, or a carried-item packet.

LungeSwap deliberately skips the charge gate: Lunge resolves on the `STAB`
action, not the damage roll, and the interaction always precedes the return swap.

## 5. Placement — TASK 4

`Placement.useOnFace()` is the only placement path. Before the packet:

1. `inRange(support)` — `isWithinBlockInteractionRange(pos, 0.5)`.
2. destination cell replaceable, support face sturdy.
3. item actually in hand — otherwise the tick is spent on the carried-item packet
   and the result is `WAITING`.
4. `rayIntersects(mc, support, face)` — the player's own view ray, walked to
   `blockInteractionRange() + 0.5`, must enter the support block through that
   face. On a miss the module steers toward the face centre and returns
   `WAITING`; no use packet goes out.

The hit vector is the centre of the *face*, not the block centre — for any face
but UP the block centre is inside the block, which is the geometry the server
rejects.

`Placement.facing(mc, pos)` returns the face the ray actually enters, for the
detonation clicks that are not placement (`AutoAnchor`, `ApexImpl` anchor
detonate, `AutoBucket` pickup). All three previously fabricated a `Direction.UP`
hit at the block centre.

Modules on this path: AutoAnchor, AutoBucket, AutoCart, AutoCrystal,
AutoInstacart, AutoWeb, AutoXbow, ApexImpl (anchor, cart, fastPlace).
`ApexImpl.fastPlace` and `AutoClicker.clickRight` use the real `mc.hitResult`,
which is already a validated ray hit.

## 6. Movement — TASK 5

**NoFall** — predicted landing, not a ground spoof. The module walks the player's
own vertical step for the tick and claims `onGround` only when a solid UP face
sits inside it (`GROUND_EPSILON = 0.03`, `STEP_SLACK = 0.05`). When the ground is
not reachable in one step nothing is sent and the fall continues; there is no
mid-air claim for the server's replay to contradict.

**Speed** — ceiling derived from vanilla: `VANILLA_SPRINT_BPS = 5.612`,
`MAX_OVERSHOOT = 1.05`, so `SPEED_CEILING = 5.8926` b/s. Slider max and the
write path both clamp to it.

**Flight** — `FLY_CEILING = 10.9 * 1.05 = 11.445` b/s, applied to the slider and
to both motion write paths.

**Timer** — no timer module exists in this build; the client never scales the
tick length. Nothing to clamp. The 20 tps budget is therefore intact by
construction.

## 7. Audit — TASK 6

Final sweeps over `src/client/java`:

| Pattern | Remaining hits |
| --- | --- |
| `.setYRot(` / `.setXRot(` | 2, both in `AimPipeline.apply` |
| `ServerboundMovePlayerPacket.Rot` | 0 |
| `gameMode.attack(` / `gameMode.piercingAttack(` | 3, all in `Stealth` |
| `isWithinEntityInteractionRange` | 0 |
| `isWithinBlockInteractionRange` | 7, all `+0.5` buffers matching `Stealth.blockReachLimit` |
| `gameMode.useItemOn(` | 6, all behind `Placement.facing`/`rayIntersects` or a real `mc.hitResult` |

`Stealth.attack` followed by a bare `mc.player.swing` was removed at 11 sites
(ApexImpl ×7, AutoBreachSwap ×2, ShieldBreaker ×2) — the arbiter already swings,
so the extra call was a duplicate animation packet per hit.

## 8. Per-module notes

### Combat

| Module | Rotation | Attack | Swap | Notes |
| --- | --- | --- | --- | --- |
| KillAura | `rotateTo`, 4-tick floor | two-phase, `AIM_TOLERANCE = 3.0°` | — | range clamped to arbiter; autoBlock behind `strengthReady` |
| Triggerbot | `rotateTo` deferral | `Stealth.attack`, `max(0.95, attackCooldown)` | — | defers any tick that rotated |
| Reach | `rotateTo` | two-phase aim-then-hit | — | **no range extension** — capped at the arbiter limit |
| Aimbot | `rotateTo` | — | — | rotate only; target range clamped |
| AimAssist | `rotateTo` from `onTick` (was `onRenderFrame`) | — | — | rotation no longer frame-rate coupled |
| BowAimbot | `steer`, 14°/tick | — | — | hard snap removed |
| AutoXbow | `aimShot` → `fireShot` | use packet, no rotation tick | phased | quantised miss offset, stepped pitch restore |
| AutoCrossbow | `tickRotate` / `steer` | two-tick miss sequence | — | manual Rot packet removed; the player's own movement packet carries it |
| AutoMace | EQUIP → AIM → ATTACK | `Stealth.attack` | phased | 0.95 floor, range 3.0 (max 3.5) |
| AutoStunSlam | aim tick then hit tick | `Stealth.attack` | phased | miss branch uses `Stealth.swing` |
| LungeSwap | AIM phase, one quantised step | `piercingAttack` | phased | arbiter-routed both ways |
| AutoBreachSwap | — | `Stealth.attack` | swap → swing → restore | fallback range now arbiter-clamped |
| ShieldBreaker | — | `Stealth.attackUncharged` (burst) / `Stealth.attack` (follow-up) | EQUIP → ATTACK → SPAM → RETURN | mace only; one attack packet per tick with a `Stealth.swing` between hits |
| HitSelect | — | `Stealth.attack` | — | — |
| AutoClicker | — | `Stealth.attack(mc, target, swing)` | skip on swap/rotate tick | high CPS degrades to swing, never a second attack packet |
| AutoCrystal | — | `Stealth.attack`, `inEntityReach` | — | placement via `Placement` |
| AutoAnchor | `rotateTo` on miss | use-on-block via `Placement.facing` | — | real face, not a fabricated UP |
| AutoCart | `Ignition.aimServerSide` gated | `Stealth.attack` gated | — | ignite only on an aimed tick |
| AutoBucket | `rotateTo` on miss | pickup via `Placement.facing` | — | — |
| WebDrain | — | `useItem` (pour) | — | skips rotation and swap ticks |
| AutoWeb | — | `Placement` | — | — |
| AutoPearlCatch | AIM_CHARGE, `AIM_TOLERANCE = 2.0°` | use packets only | 7 phases | snap-restore removed |
| Velocity | — | — | — | client-side motion only, no packets (see residuals) |
| SmartWTap / AutoJumpReset | — | — | — | input-state only, no packets |
| AntiMiss | — | filter only | — | reach test is now the arbiter's |
| AutoPot | AIM phase, 2.0° | use packet | 4 phases | — |
| ApexImpl (15 sites) | `rotate`/`pitch` return "aimed" | gated by that return | — | no site can attack on the tick it turned |

### Player / automation / movement

| Module | Change |
| --- | --- |
| AutoTotem | gated on `swapBlocked() \|\| attackedThisTick()` |
| InvManager | gated on `rotatedThisTick() \|\| attackedThisTick() \|\| swapBlocked()` |
| CartGrabber | same gate plus `rotatedThisTick()` |
| AutoEat | hotbar switch routed through the arbiter |
| AutoInstacart | placement via `Placement`, swaps phase-marked |
| NoFall | predicted landing |
| Speed | vanilla-derived ceiling |
| Flight | vanilla-derived ceiling |
| StepUp / WaterWalk / AutoWalk / Baritone | no packets outside the movement the player already sends |

## 9. Residuals

These are not rotation / reach / swap / placement defects; they are properties of
what the modules do.

- **Velocity** scales incoming knockback client-side. Grim predicts knockback
  displacement from the hurt packet and will flag large reductions. The module
  cannot be made prediction-consistent while it still reduces knockback. 100 %
  keeps it silent.
- **ML SAC** is statistical rather than packet-shape based. GCD quantisation,
  multi-tick travel and the pixel-space drift walk are what it measures, and all
  three are in place; a wide FOV with a high aim speed will still look
  mechanical, which is a settings question rather than a code one.
- **AutoCrossbow** and **AutoXbow** fire on the tick after the aim lands, so a
  target that breaks line of sight inside that tick produces a shot at empty air.
  That is deliberate: the alternative is a rotation and a use packet in one slice.
- **Placement** returns `WAITING` when the ray misses, so a module whose support
  block is behind the player will spend ticks turning rather than placing. The
  stage machines already treat `WAITING` as "retry next tick".

## 10. Verification

```
.\gradlew.bat compileClientJava --offline
BUILD SUCCESSFUL
```

No stubs, no `FILL`, no commented-out paths. The four sweeps in §7 are the
audit: nothing outside `AimPipeline` writes rotation, nothing outside `Stealth`
sends an attack, no module carries a hand-set interaction range, and no rotation
packet is constructed by hand.

## 11. 2026-12-28 revisions (supersede some earlier notes)

The last anti-cheat pass changed several contracts described above. Read this
section as the current state where the two disagree:

- **`Stealth.attackDirected` is a staged silent aim, not a same-tick packet
  burst.** Aim rotation goes out alone on tick T (server-only `Rot`, local camera
  untouched), the hit is allowed only after the arbiter's rotation gap, and the
  visible rotation is restored by `beginTick()` on a later tick. `AutoMace` and
  `AutoStunSlam` drive it every tick and cancel on disable. A drift over 2°
  re-aims on a fresh rotation tick; 12 ticks without delivery or 2 ticks without
  the caller driving abandons the aim and restores the view.
- **`Stealth.useItemSelected`** returns `PASS` on the swap tick; the use is on a
  later tick once the slot is held. `lungeAttack` likewise swaps first and
  stabs later. `LungeSwap`'s state machine is tick-split, not the single
  EQUIP→AIM→ATTACK row in §4.
- **Charge floor everywhere.** The 4-arg `Stealth.attack` floors `minimumCharge`
  at `0.95`; `ShieldBreaker`'s burst and `AutoBreachSwap` use the charged path,
  not `attackUncharged`. `AttackUncharged` has no callers. Jitter in `Triggerbot`
  can only lengthen the interval above the CPS cap.
- **`AutoClicker` ownership.** `ownsAttack` is consulted by
  `GameplayHooks.blockClick`; `ownsUse` by the new `blockUse` and the
  `MinecraftMixin.startUseItem` cancellation. The first hold tick is deferred so
  the vanilla press is not duplicated, and right-click only swings when the
  result asks for the client swing.
- **`AutoJumpReset`** holds the real jump key across the input pass rather than
  calling `jumpFromGround`; the binding is restored to the synthetic state only.
- **`Stealth.releaseUsingItem`** is used by AutoEat/AutoXbow/AutoCrossbow/Apex;
  blocked releases are retained and retried. `AutoCrossbow.restoreAimAndDisable`
  restores the view in one step because disabled modules do not tick.
- **Reach**. `blockReachLimit = blockInteractionRange() + BLOCK_REACH_BUFFER` is
  the single definition; extra `+0.5` literals are gone. Entity reach remains
  `entityInteractionRange() + 0.5`.
- **Non-combat**: `AutoMine` routes start/continue/stop through `canInteract`
  with a `pendingAbort` retry; `AutoEat` retries its stop; `AutoInstacart`
  waits for manual selection when `autoSwap=false`; `AutoBucket` refuses
  occluded sources; `WaterWalk` uses a velocity nudge instead of position/
  on-ground spoofing; `MouseTweaks` right-drag uses real `QUICK_CRAFT` phases.
- **Docs.** `docs/bug-check.md` is the current fix/residual list. The §7 sweeps
  are historical: the staged aim makes `Stealth` itself construct a server-only
  `Rot` packet, and `AimPipeline` remains the only class that writes the local
  camera rotation.
