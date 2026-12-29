# Module audit

- run at: 2026-11-13T16:15:43.803Z
- bridge: 127.0.0.1:57339
- world: New World
- dwell: 3000 ms per module
- player-only skip: on (modules that need a second player are SKIP)
- per-module reading of the BROKEN rows: broken-analysis.md
- modules measured: 119
- client ticks during run: 7769
- world prepared: yes (131 entities)

| verdict | count |
| --- | --- |
| PASS | 98 |
| BROKEN | 7 |
| STUB | 1 |
| SKIP | 13 |

## BROKEN (7)

A module is here because its description promised something the client did
not do while it was enabled: a hook threw, the enable did not stick, or the
hooks ran and neither the world nor the screen moved. `ticks` and `renders`
are the module's own counters, `input` is the key the audit held, `dmg` marks
a provoked hit. A row with a high tick count, a held input and an empty change
list is the shape of a module that is gated on a condition this world does not
create - read the detail column against the source before treating it as a
defect.

| module | class | reason | detail | ticks | renders | transitions | stage | input |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Triggerbot | Triggerbot | MISMATCH_NO_EFFECT | description promises an action; no stage transition and nothing changed | 62 | 284 | 0 | - | attack |
| Velocity | Velocity | MISMATCH_NO_EFFECT | description promises an action; no stage transition and nothing changed | 63 | 473 | 0 | - | attack |
| AimAssist | AimAssist | MISMATCH_NO_EFFECT | description promises an action; no stage transition and nothing changed | 61 | 536 | 0 | - | - |
| AutoPearlCatch | AutoPearlCatch | MISMATCH_NO_EFFECT | description promises an action; no stage transition and nothing changed | 61 | 485 | 0 | - | - |
| KillAura | KillAura | MISMATCH_NO_EFFECT | description promises an action; no stage transition and nothing changed | 64 | 580 | 0 | - | attack |
| AutoPot | AutoPot | MISMATCH_NO_EFFECT | description promises an action; no stage transition and nothing changed | 61 | 91 | 0 | - | - |
| AutoTotem | AutoTotem | MISMATCH_NO_EFFECT | description promises an action; no stage transition and nothing changed | 61 | 91 | 0 | - | - |

## STUB (1)

Catalogue entries: a description with no implementation behind it.

- **ClickGUI** (APEX) - Theme and styling controls for the menu.

## SKIP (13)

Not a verdict on the code: the world did not offer the conditions to test it.

| module | reason | detail |
| --- | --- | --- |
| AutoClicker | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| Reach | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| ShieldBreaker | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| AutoMace | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| AutoStunSlam | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| AutoBucket | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| WebDrain | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| AutoCrystal | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| AutoAnchor | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| AutoCart | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| Baritone | OPTIONAL_DEPENDENCY | requires a third-party mod that is not installed in this client |
| HitSelect | NEEDS_PLAYER | needs a second player in the world; single-player has one |
| SmartWTap | NEEDS_PLAYER | needs a second player in the world; single-player has one |

## PASS (98)

| module | expectation | ticks | renders | transitions | stage |
| --- | --- | --- | --- | --- | --- |
| Aimbot | world | 62 | 561 | 0 | - |
| AntiMiss | world | 61 | 602 | 0 | - |
| AutoJumpReset | world | 64 | 456 | 0 | - |
| AutoCrossbow | world | 61 | 65 | 0 | - |
| AutoInstacart | world | 61 | 78 | 0 | - |
| LungeSwap | world | 63 | 87 | 1 | IDLE |
| AutoWeb | world | 61 | 76 | 0 | - |
| AutoBreachSwap | world | 64 | 87 | 0 | - |
| AutoXbow | world | 62 | 83 | 1 | IDLE |
| AutoWalk | world | 61 | 85 | 0 | - |
| AutoMine | passive | 60 | 91 | 0 | - |
| AutoEat | world | 61 | 91 | 0 | - |
| Flight | passive | 60 | 90 | 0 | - |
| Speed | passive | 61 | 91 | 0 | - |
| StepUp | world | 61 | 88 | 0 | - |
| WaterWalk | world | 61 | 90 | 0 | - |
| NoFall | passive | 61 | 91 | 0 | - |
| CartGrabber | world | 61 | 91 | 0 | - |
| InvManager | world | 60 | 91 | 0 | - |
| MouseTweaks | passive | 61 | 88 | 0 | - |
| Zoom | passive | 61 | 91 | 0 | - |
| ESP | render | 61 | 90 | 0 | - |
| ArrayList | render | 60 | 91 | 0 | - |
| Notifications | passive | 61 | 91 | 0 | - |
| BlockESP | render | 61 | 78 | 0 | - |
| StorageESP | render | 61 | 91 | 0 | - |
| Fullbright | passive | 60 | 91 | 0 | - |
| Freecam | passive | 61 | 90 | 0 | - |
| HealthIndicators | render | 61 | 91 | 0 | - |
| ArmorIndicators | render | 61 | 91 | 0 | - |
| AntiVanish | render | 61 | 91 | 0 | - |
| Hud | render | 61 | 90 | 0 | - |
| PresetSwitch | passive | 60 | 91 | 0 | - |
| SeedCrackerX | passive | 61 | 91 | 0 | - |
| GamemodeDetector | render | 61 | 91 | 0 | - |
| Debug | render | 61 | 91 | 0 | - |
| Panic | passive | 61 | 90 | 0 | - |
| BowAimbot | world | 61 | 91 | 0 | - |
| Nametags | render | 61 | 91 | 0 | - |
| TargetHud | passive | 61 | 91 | 0 | - |
| Trajectory | render | 61 | 91 | 0 | - |
| StreamProof | passive | 60 | 89 | 0 | - |
| Watermark | passive | 61 | 91 | 0 | - |
| AlienWC | label | 61 | 91 | 0 | - |
| AutoAlienWC | label | 61 | 91 | 0 | - |
| AutoElytra | label | 62 | 92 | 0 | - |
| BreachSwap | label | 62 | 93 | 0 | - |
| ChompzaInstaCatch | label | 61 | 91 | 0 | - |
| MaceDoubleTap | label | 62 | 93 | 0 | - |
| PearlDisrupter | label | 60 | 90 | 0 | - |
| PerfectWindcharge | label | 61 | 91 | 0 | - |
| SpearMaceDtap | label | 62 | 91 | 0 | - |
| AutoHitCrystal | label | 63 | 92 | 0 | - |
| SafeAnchor | label | 61 | 91 | 0 | - |
| CartRefill | label | 61 | 86 | 0 | - |
| FastCart | label | 61 | 87 | 0 | - |
| Humanization | label | 61 | 91 | 0 | - |
| PearlCatch | label | 61 | 91 | 0 | - |
| PearlChase | label | 61 | 91 | 0 | - |
| PearlGrapple | label | 61 | 90 | 0 | - |
| SwordHit | label | 62 | 93 | 0 | - |
| AutoGapple | label | 61 | 89 | 0 | - |
| AutoPearl | label | 60 | 87 | 0 | - |
| AutoShield | label | 61 | 91 | 0 | - |
| AutoLunge | label | 61 | 91 | 0 | - |
| AutoSprint | label | 61 | 91 | 0 | - |
| Snaptap | label | 62 | 90 | 0 | - |
| SpearAssist | label | 60 | 90 | 0 | - |
| ShaderESP | label | 61 | 91 | 0 | - |
| AntiBot | label | 61 | 91 | 0 | - |
| AutoDrain | label | 62 | 93 | 0 | - |
| AutoExtinguish | label | 61 | 89 | 0 | - |
| AutoTool | label | 61 | 90 | 0 | - |
| ChestSteal | label | 62 | 93 | 0 | - |
| ElytraSwap | label | 61 | 91 | 0 | - |
| FastExp | label | 60 | 91 | 0 | - |
| InvCleaner | label | 61 | 91 | 0 | - |
| Replenish | label | 61 | 91 | 0 | - |
| WebEscape | label | 60 | 88 | 0 | - |
| AutoChorus | label | 62 | 91 | 0 | - |
| AutoHeal | label | 61 | 90 | 0 | - |
| AutoShieldBreak | label | 61 | 89 | 0 | - |
| BowSpam | label | 62 | 91 | 0 | - |
| ItemESP | label | 60 | 91 | 0 | - |
| LavaMacro | label | 61 | 90 | 0 | - |
| MobESP | label | 60 | 85 | 0 | - |
| PlateWeb | label | 63 | 93 | 0 | - |
| PotRefill | label | 60 | 91 | 0 | - |
| SprintReset | label | 63 | 94 | 0 | - |
| Xray | label | 61 | 90 | 0 | - |
| MaceShieldDrain | label | 62 | 93 | 0 | - |
| FastPlace | label | 63 | 93 | 0 | - |
| NoBreakDelay | label | 60 | 90 | 0 | - |
| Backtrack | label | 62 | 92 | 0 | - |
| ObsidianGlow | label | 61 | 91 | 0 | - |
| MaceImpact | label | 62 | 93 | 0 | - |
| DashTrails | label | 61 | 91 | 0 | - |
| ConfigBind | label | 61 | 90 | 0 | - |

