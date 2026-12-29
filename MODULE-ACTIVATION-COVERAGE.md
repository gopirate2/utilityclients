# Module activation coverage

All 119 registered modules and all 8 owned secondary action bindings are represented below. This pass reviewed source routing, activation conditions, lifecycle cleanup and tick/frame/packet/render consumers. The common dispatcher and essential injection sites are exercised by automated regressions; AutoXbow, LungeSwap, AutoPearlCatch, the repaired Apex sequences, delegated ownership and HUD have dedicated game-boundary fixtures. This matrix does not claim that every gameplay feature was tested in a live Minecraft session.

| Module | Action bindings | Activation/body route | Source |
|---|---|---|---|
| AimAssist | Primary bind | onTick | [AimAssist.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AimAssist.java>) |
| Aimbot | Primary bind | onTick | [Aimbot.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/Aimbot.java>) |
| AlienWC | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AntiBot | Primary bind | ApexModule.onTick → ApexImpl.tick; consumed by Apex target/aim helpers | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AntiMiss | Primary bind | GameplayHooks.blockAttack and Stealth attack checks | [AntiMiss.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AntiMiss.java>) |
| AntiVanish | Primary bind | onTick | [AntiVanish.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/AntiVanish.java>) |
| ArmorIndicators | Primary bind | IndicatorExtractor.emit | [ArmorIndicators.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/ArmorIndicators.java>) |
| ArrayList | Primary bind | onRenderFrame; HudRenderer.drawArrayList | [ArrayListModule.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/ArrayListModule.java>) |
| AutoAlienWC | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoAnchor | Primary bind | onTick | [AutoAnchor.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoAnchor.java>) |
| AutoBreachSwap | Primary bind | onTick | [AutoBreachSwap.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoBreachSwap.java>) |
| AutoBucket | Primary bind | onTick | [AutoBucket.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoBucket.java>) |
| AutoCart | Primary bind | onTick | [AutoCart.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoCart.java>) |
| AutoChorus | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoClicker | Primary bind | onTick | [AutoClicker.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoClicker.java>) |
| AutoCrossbow | Xbow | onTick, onRawKey | [AutoCrossbow.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoCrossbow.java>) |
| AutoCrystal | Primary bind | onTick | [AutoCrystal.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoCrystal.java>) |
| AutoDrain | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoEat | Primary bind | onTick | [AutoEat.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/automation/AutoEat.java>) |
| AutoElytra | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoExtinguish | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoGapple | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoHeal | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoHitCrystal | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoInstacart | Primary bind | onTick | [AutoInstacart.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoInstacart.java>) |
| AutoJumpReset | Primary bind | onTick | [AutoJumpReset.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoJumpReset.java>) |
| AutoLunge | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoMace | Primary bind | onTick | [AutoMace.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoMace.java>) |
| AutoMine | Primary bind | onTick | [AutoMine.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/automation/AutoMine.java>) |
| AutoPearl | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoPearlCatch | PearlCatch | onTick, onRawKey | [AutoPearlCatch.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoPearlCatch.java>) |
| AutoPot | Primary bind | onTick | [AutoPot.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/automation/AutoPot.java>) |
| AutoShield | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoShieldBreak | Primary bind | ApexModule.onTick → ApexImpl.tick → ShieldBreaker; shared controls and ownership cleanup | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoSprint | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoStunSlam | Primary bind | onTick | [AutoStunSlam.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoStunSlam.java>) |
| AutoTool | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| AutoTotem | Primary bind | onTick | [AutoTotem.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/player/AutoTotem.java>) |
| AutoWalk | Primary bind | onTick | [AutoWalk.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/automation/AutoWalk.java>) |
| AutoWeb | Web | onTick, onRawKey | [AutoWeb.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoWeb.java>) |
| AutoXbow | Fire | onTick, onRawKey | [AutoXbow.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/AutoXbow.java>) |
| Backtrack | Primary bind | ApexModule.onTick → ApexImpl.tick; LateBridge packet hooks and BacktrackBuffer | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| Baritone | Primary bind | startup Fabric loading, configured command, disable cancellation | [Baritone.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/automation/Baritone.java>) |
| BlockESP | Primary bind | BlockEspExtractor.emitGizmos | [BlockESP.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/BlockESP.java>) |
| BowAimbot | Primary bind | onTick | [BowAimbot.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/BowAimbot.java>) |
| BowSpam | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| BreachSwap | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| CartGrabber | Primary bind | onTick | [CartGrabber.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/player/CartGrabber.java>) |
| CartRefill | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| ChestSteal | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| ChompzaInstaCatch | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| ClickGUI | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| ConfigBind | Primary bind | ApexModule.onTick → ApexImpl.tick → PresetSwitch; shared controls and ownership cleanup | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| DashTrails | Primary bind | ApexModule.onTick → ApexImpl.tick; ApexRender.emit | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| Debug | Primary bind | debug stage/counter board and TestBridge | [Debug.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/misc/Debug.java>) |
| ElytraSwap | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| ESP | Primary bind | EspExtractor.emitGizmos | [ESP.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/ESP.java>) |
| FastCart | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| FastExp | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| FastPlace | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| Flight | Primary bind | onTick | [Flight.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/movement/Flight.java>) |
| Freecam | Primary bind | onTick, onRenderFrame | [Freecam.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/Freecam.java>) |
| Fullbright | Primary bind | onTick | [Fullbright.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/Fullbright.java>) |
| GamemodeDetector | Primary bind | onTick | [GamemodeDetector.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/misc/GamemodeDetector.java>) |
| HealthIndicators | Primary bind | IndicatorExtractor.emit | [HealthIndicators.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/HealthIndicators.java>) |
| HitSelect | Primary bind | onTick; Stealth and GameplayHooks attack filters | [HitSelect.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/HitSelect.java>) |
| Hud | Primary bind | HudRenderer; visibility and widget settings | [Hud.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/misc/Hud.java>) |
| Humanization | Primary bind | ApexModule.onTick → ApexImpl.tick; consumed by Apex target/aim helpers | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| InvCleaner | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| InvManager | Primary bind | onTick | [InvManager.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/player/InvManager.java>) |
| ItemESP | Primary bind | ApexModule.onTick → ApexImpl.tick → ESP; shared controls and ownership cleanup | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| KillAura | Primary bind | onTick | [KillAura.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/KillAura.java>) |
| LavaMacro | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| LungeSwap | Lunge | onTick, onRawKey | [LungeSwap.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/LungeSwap.java>) |
| MaceDoubleTap | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| MaceImpact | Primary bind | ApexModule.onTick → ApexImpl.tick; ApexRender.emit | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| MaceShieldDrain | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| MobESP | Primary bind | ApexModule.onTick → ApexImpl.tick → ESP; shared controls and ownership cleanup | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| MouseTweaks | Primary bind | ContainerMouseHooks.handle | [MouseTweaks.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/player/MouseTweaks.java>) |
| Nametags | Primary bind | NametagRenderer.emit; optional HUD widget | [Nametags.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/Nametags.java>) |
| NoBreakDelay | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| NoFall | Primary bind | onTick | [NoFall.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/movement/NoFall.java>) |
| Notifications | Primary bind | Notifications.render through HudRenderer | [Notifications.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/misc/Notifications.java>) |
| ObsidianGlow | Primary bind | ApexModule.onTick → ApexImpl.tick; ApexRender.emit | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| Panic | panic | onRawKey | [Panic.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/misc/Panic.java>) |
| PearlCatch | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| PearlChase | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| PearlDisrupter | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| PearlGrapple | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| PerfectWindcharge | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| PlateWeb | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| PotRefill | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| PresetSwitch | nextPreset, prevPreset | onRawKey | [PresetSwitch.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/misc/PresetSwitch.java>) |
| Reach | Primary bind | onTick | [Reach.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/Reach.java>) |
| Replenish | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| SafeAnchor | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| SeedCrackerX | Primary bind | onTick | [SeedCrackerX.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/misc/SeedCrackerX.java>) |
| ShaderESP | Primary bind | ApexModule.onTick → ApexImpl.tick → ESP; shared controls and ownership cleanup | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| ShieldBreaker | Primary bind | onTick | [ShieldBreaker.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/ShieldBreaker.java>) |
| SmartWTap | Primary bind | onTick | [SmartWTap.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/SmartWTap.java>) |
| Snaptap | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| SpearAssist | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| SpearMaceDtap | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| Speed | Primary bind | onTick | [Speed.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/movement/Speed.java>) |
| SprintReset | Primary bind | ApexModule.onTick → ApexImpl.tick → SmartWTap; shared controls and ownership cleanup | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| StepUp | Primary bind | onTick; GameplayHooks.stepHeight | [StepUp.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/movement/StepUp.java>) |
| StorageESP | Primary bind | StorageEspExtractor.emitGizmos | [StorageESP.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/StorageESP.java>) |
| StreamProof | Primary bind | onTick | [StreamProof.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/misc/StreamProof.java>) |
| SwordHit | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| TargetHud | Primary bind | HudRenderer TARGET_HUD widget; Hud and widget must be on | [TargetHud.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/TargetHud.java>) |
| Trajectory | Primary bind | HudRenderer TRAJECTORY widget; Hud and widget must be on | [Trajectory.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/render/Trajectory.java>) |
| Triggerbot | Primary bind | onTick | [Triggerbot.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/Triggerbot.java>) |
| Velocity | Primary bind | LateBridge motion/knockback/explosion hooks | [Velocity.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/Velocity.java>) |
| Watermark | Primary bind | WatermarkRenderer.draw | [Watermark.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/misc/Watermark.java>) |
| WaterWalk | Primary bind | onTick | [WaterWalk.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/movement/WaterWalk.java>) |
| WebDrain | Primary bind | onTick | [WebDrain.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/combat/WebDrain.java>) |
| WebEscape | Primary bind | ApexModule.onTick → ApexImpl.tick | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| Xray | Primary bind | ApexModule.onTick → ApexImpl.tick → BlockESP; shared controls and ownership cleanup | [ApexImpl.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/apex/ApexImpl.java>) |
| Zoom | Primary bind | GameplayHooks camera/scroll/hand hooks | [Zoom.java](<C:/Users/shahl/Desktop/importnat/utilityclient/src/client/java/com/baggute/cheatclient/module/player/Zoom.java>) |
