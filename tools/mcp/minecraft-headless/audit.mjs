// language: JavaScript, file: audit.mjs
//
// Description-driven module audit.
//
// For every registered module: read its description, switch it on with its
// counters zeroed, let the client tick, read the observable effect, switch it
// off, and decide whether the description was true.
//
// The verdict is not "did the tick handler run". A module whose hook returns
// immediately is running and useless, and the old liveness sweep called that
// healthy because a counter moved. Four things are checked instead:
//
//   1. did enabling take at all                     -> ENABLE_REFUSED
//   2. did any hook throw                            -> EXCEPTION
//   3. did the hook run at all                       -> NO_TICK
//   4. does the observed signal match the words      -> MISMATCH_*
//
// A module whose kit is not in the hotbar is SKIP, not BROKEN: "no obsidian in
// the inventory" is a fact about the world, not a defect in the code, and
// reporting it as broken would bury the real failures under forty false ones.

import { writeFileSync, mkdirSync, existsSync, readdirSync } from 'node:fs';
import { join, dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { Bridge, sleep } from './lib/bridge.mjs';
import { Supervisor } from './lib/supervisor.mjs';

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(HERE, '..', '..', '..');

// ---- signal expectations from the description ----

/** Words that promise something on screen. */
const RENDER_HINT = new RegExp(
  [
    'render', 'draw', 'overlay', 'hud', 'esp', 'highlight', 'tracer', 'nametag',
    'indicator', 'visual', 'shows?', 'displays?', 'board', 'watermark', 'fullbright',
    'gamma', 'colou?rs?', 'outline', 'preview', 'target ?hud', 'list', 'marker',
    'glow', 'tint', 'box', 'beam', 'label',
  ].join('|'),
  'i',
);

/** Words that promise something on the wire or in the world. */
const WORLD_HINT = new RegExp(
  [
    'place', 'swap', 'attack', '\\buse[sd]?\\b', 'send', 'throw', 'fire',
    // `\bauto` would also match "automation", which classified Debug - an overlay
    // that shows each module's stage - as a world module.
    '\\bauto(matic(ally)?)?\\b',
    'click', 'mine', 'eat', 'walk', 'jump', 'sprint', 'aim', 'detect', 'interact',
    'detonate', 'charge', 'spawn', '\\bdrops?\\b', 'pickup', 'farm',
    'fish', 'breach', 'stab', 'punch', 'hit', 'break', 'build', 'bridge',
    'scaffold', 'clutch',
    // `heal(?!th)`: a bare `heal` also matches inside "health", which classified every
    // health-bar module as a world module and reported its correct rendering as a
    // missing world effect.
    'pearl', 'totem', 'pot', 'heal(?!th)', 'feed', 'toss', 'rotate', 'path', 'follow',
  ].join('|'),
  'i',
);

/**
 * Items a description can name as a prerequisite.
 *
 * Matched against the hotbar before the module is judged. A module that needs
 * obsidian and finds none has not failed; it has nothing to work with.
 */
const KIT_HINTS = [
  // Enchantment-specific entries come first: a module that names BREACH or Lunge is
  // not satisfied by a plain mace or spear, and `requiredItems` keeps the first entry
  // that claims an item.
  //
  // `item` is what the hotbar scan looks for (`ModuleUtils.findHotbarItem` and friends
  // match on the registry id), `spec` is the full argument for `/item replace`. A
  // component-bearing spec is the only way to provision an enchanted stack: `/give`
  // and `/item replace` take no NBT, so the enchantment has to travel in the item
  // argument itself.
  //
  // The component value is a flat map of enchantment id to level. `{levels:{...}}`
  // is not the shape - the server refuses it and `item replace` leaves the slot
  // untouched, which reads exactly like a successful provision if the slot was not
  // cleared first. Verified against a live 26.2 client: a flat map lands, an unknown
  // enchantment id is refused, and an enchantment that cannot go on the item (breach
  // on a spear) is refused - so the component is genuinely parsed and validated.
  {
    pattern: /breach/i,
    item: 'mace',
    spec: 'minecraft:mace[minecraft:enchantments={"minecraft:breach":4}]',
  },
  {
    pattern: /lunge/i,
    item: 'spear',
    spec: 'minecraft:iron_spear[minecraft:enchantments={"minecraft:lunge":3}]',
  },
  { pattern: /obsidian/i, item: 'obsidian' },
  { pattern: /end.?crystal|\bcrystal/i, item: 'end_crystal' },
  { pattern: /respawn.?anchor|\banchor/i, item: 'respawn_anchor' },
  { pattern: /glowstone/i, item: 'glowstone' },
  { pattern: /totem/i, item: 'totem_of_undying' },
  // There is no `minecraft:spear` item in 26.2 - spears are `*_spear` and all of them
  // carry PIERCING_WEAPON. Provisioning the bare name was refused by the server and
  // four spear modules read NO_KIT against a hotbar that could never have held one.
  { pattern: /spear/i, item: 'spear', spec: 'minecraft:iron_spear' },
  { pattern: /crossbow/i, item: 'crossbow' },
  { pattern: /ender.?pearl|\bpearl/i, item: 'ender_pearl' },
  { pattern: /\bbucket|water ?bucket|lava ?bucket/i, item: 'bucket' },
  { pattern: /\bbow\b/i, item: 'bow' },
  // Ammunition lives in the inventory, not the hotbar scan, but a bow or crossbow with
  // nothing to fire is the same as no weapon: provisioned next to the launcher.
  { pattern: /\bbow\b|crossbow|arrow/i, item: 'arrow' },
  // AutoEat needs something to eat before "eats food" can be measured.
  { pattern: /\b(food|eat|eats|eating|hunger)\b/i, item: 'cooked_beef' },
  { pattern: /\bweb\b|cobweb/i, item: 'cobweb' },
  { pattern: /\bmace\b/i, item: 'mace' },
  { pattern: /\btnt\b/i, item: 'tnt' },
  { pattern: /rail/i, item: 'rail' },
  { pattern: /minecart/i, item: 'minecart' },
  { pattern: /wind.?charge/i, item: 'wind_charge' },
  { pattern: /firework/i, item: 'firework_rocket' },
  { pattern: /elytra/i, item: 'elytra' },
];

/**
 * Modules that only do anything once a third-party mod is on the classpath.
 *
 * Baritone reaches its API through `Class.forName`, warns once and does nothing when
 * it is missing. That is a correct implementation of an optional integration, not a
 * defect, and measuring it against a client without Baritone installed reports the
 * absence of a dependency as a broken module.
 */
const OPTIONAL_DEPENDENCY = /install a matching|separately|optional .*api/i;

/** Modules that are labels by design; they carry a description but no behaviour. */
const LABEL_CLASSES = new Set(['ApexModule']);

/**
 * Modules whose only observable is a *second player*.
 *
 * Reach picks its target with `instanceof Player`, HitSelect's `playersOnly`
 * default skips every mob, ShieldBreaker and SmartWTap react to a player's swing,
 * AutoBucket steals water out of an opponent's placement. A summoned zombie is a
 * `LivingEntity` and not a `Player`, so in a single-player world these have nothing
 * to act on no matter how the world is prepared - the measurement is impossible,
 * not the module broken. Reported as SKIP/NEEDS_PLAYER rather than BROKEN so a real
 * defect is not buried under a harness limit.
 *
 * Derived from the sources that filter targets with `instanceof Player`.
 */
const PLAYER_ONLY_CLASSES = new Set([
  'AutoClicker',
  'AutoStunSlam',
  'HitSelect',
  'Reach',
  'ShieldBreaker',
  'SmartWTap',
  'AutoMace',
  'AutoBucket',
  'WebDrain',
  // These pick their anchor/crystal position off `ModuleUtils.nearestPlayer`, so the
  // whole cycle is gated on a player existing before a single block is placed.
  'AutoAnchor',
  'AutoCrystal',
  'AutoCart',
]);

/**
 * Commands that build a testable world once per run.
 *
 * Kept to things that make the measurement valid rather than convenient: a fixed
 * time of day so render modules see a stable image, no mob spawning so the entity
 * count is the audit's own doing, and a silent no-AI target standing a few blocks
 * away so every combat module has something to aim at.
 */
const WORLD_PREP = [
  // Gamerules are namespaced in 26.2: a bare `gamerule doMobSpawning false` is
  // rejected with "Incorrect argument for command" and silently leaves the world
  // spawning mobs, which makes the entity count useless as a signal.
  'gamerule minecraft:doMobSpawning false',
  'gamerule minecraft:doDaylightCycle false',
  'gamerule minecraft:doWeatherCycle false',
  'gamerule minecraft:randomTickSpeed 0',
  'gamerule minecraft:doFireTick false',
  // Clear the area first. A dev world accumulates passive mobs and dropped items,
  // and an entity count that drifts on its own makes every module look like it did
  // something. After this the only entity that is not the player is the target the
  // audit summoned, so a change in the count is a real signal.
  'kill @e[type=!minecraft:player]',
  // A guaranteed flat, open platform. A dev world spawns the player wherever the
  // world was last left - sometimes inside a hollow, sometimes against a wall - and a
  // movement module measured there reports "did nothing" for a reason that has nothing
  // to do with the module. Fill is relative to the command source, which is the player.
  'fill ~-8 ~-1 ~-8 ~8 ~-1 ~8 minecraft:stone',
  'fill ~-8 ~ ~-8 ~8 ~4 ~8 minecraft:air',
  // Face south with a block three out at eye height, so a placement or throw module
  // has something under the crosshair. Without a crosshair target they all correctly
  // refuse to act and report as doing nothing.
  'tp @s ~ ~ ~ 0 0',
  'setblock ~ ~1 ~3 minecraft:stone',
  'time set noon',
  'weather clear',
  // Two blocks out, not four: an entity at 5.6 blocks is outside every module's
  // interaction range, so a combat module that works correctly would still have
  // nothing it is allowed to hit. 2.8 blocks is inside vanilla reach and outside the
  // player's own bounding box.
  'summon minecraft:zombie ~2 ~ ~2 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Invulnerable:0b,Tags:["uc_audit_target"]}',
  'effect give @s minecraft:resistance 999999 4 true',
];

/**
 * Keys the audit may hold during a module's test window.
 *
 * Only `attack` is here on purpose. It does not move the player or touch a block,
 * but it can kill the summoned zombie and let the player pick up the drop, so the
 * entity count and inventory/hotbar keys are excluded while it is held. `use` and
 * `forward` are not here: both change blocks or position by themselves and would
 * make every module look alive.
 *
 * The trailing `\w*` matters: a bare `\battack\b` does not match "attacking", so
 * Aimbot - which is gated on `keyAttack.isDown()` and whose description says "while
 * attacking" - was measured with the button up and reported as doing nothing.
 */
const INPUT_HINT = /\b(attack|hit|swing|click|stab|punch|aura|reach|crit|kill)\w*/i;

/**
 * Modules that only react to damage arriving.
 *
 * AutoJumpReset watches for a health drop between ticks and Velocity scales an
 * incoming knockback; a world where nothing hits the player never produces the input
 * either module exists for. `4` damage clears the resistance IV the world prep
 * applies and still leaves the player standing.
 */
const DAMAGE_HINT =
  /\b(get|gets|getting|take|takes|taking)\s+(a\s+)?(hit|hits|damage)\b|\bincoming\s+(damage|knockback|hit)\b|\bwhen\s+(hit|damaged)\b|\bknockback\b|\btaken\s+from\b/i;

/**
 * Modules that only act once hunger drops.
 *
 * AutoEat compares the food level against a threshold; a player who just loaded a
 * world is at full food and the module correctly does nothing, which is not a defect.
 */
const HUNGER_HINT = /\b(hunger|food|eat|eating)\b/i;

function expectationFor(description, className) {
  if (LABEL_CLASSES.has(className)) return 'label';
  const text = description ?? '';
  const render = RENDER_HINT.test(text);
  const world = WORLD_HINT.test(text);
  if (render && !world) return 'render';
  if (world) return 'world';
  if (render) return 'render';
  return 'passive';
}

function missingKit(description, hotbar) {
  const items = hotbar ?? [];
  const has = (needle) => items.some((id) => id && id.includes(needle));
  for (const hint of KIT_HINTS) {
    if (!hint.pattern.test(description ?? '')) continue;
    if (!has(hint.item)) return hint.item;
  }
  return null;
}

/**
 * Every prerequisite a description names.
 *
 * A module can need more than one item - AutoCrystal wants obsidian, a crystal and
 * glowstone - and provisioning only the first would leave it correctly refusing to
 * act. Returned in declaration order so the same description always fills the same
 * hotbar slots.
 */
function requiredItems(description) {
  const text = description ?? '';
  const out = [];
  const claimed = new Set();
  for (const hint of KIT_HINTS) {
    if (!hint.pattern.test(text)) continue;
    if (claimed.has(hint.item)) continue;
    claimed.add(hint.item);
    out.push(hint);
  }
  return out;
}

/**
 * Puts the items a module needs into its hotbar.
 *
 * `/item replace entity @s hotbar.N` rather than `/give`, because `give` drops the
 * stack into the first free slot of the whole inventory and the modules only ever
 * search slots 0-8 (`ModuleUtils.findHotbarItem`). A kit given to slot 20 is a kit
 * the module cannot see.
 *
 * The argument comes from `hint.spec` when the hint has one, so an enchanted stack
 * can be written straight into the slot. An item that does not exist in this version
 * is refused by the server, stays absent, and the module still reads NO_KIT - the
 * honest answer, not a false pass.
 */
async function provision(bridge, hints) {
  // Clear first. Without this the kit a previous module needed is still in the hotbar,
  // so the same module is measured against a different baseline every run and the
  // verdict flaps between runs for no reason that belongs to the code.
  for (let slot = 0; slot < 9; slot++) {
    await bridge.command(`item replace entity @s hotbar.${slot} with minecraft:air`).catch(() => {});
  }
  for (let index = 0; index < Math.min(hints.length, 9); index++) {
    const hint = hints[index];
    const spec = hint.spec ?? `minecraft:${hint.item}`;
    await bridge.command(`item replace entity @s hotbar.${index} with ${spec}`).catch(() => {});
  }
  await sleep(200);
}

/** Builds the test world. Returns whether commands were accepted at all. */
async function prepareWorld(bridge) {
  for (const command of WORLD_PREP) await bridge.command(command).catch(() => {});
  await sleep(1500);

  // Cheats are the gate, and an entity count cannot prove them: the world may have
  // had mobs before the audit touched it, and a refused `/summon` looks exactly like
  // one that ran. A written hotbar slot is proof - the item is either there or the
  // server ignored the command.
  await bridge.command('item replace entity @s hotbar.8 with minecraft:stone').catch(() => {});
  await sleep(400);
  const probed = await bridge.state().catch(() => ({}));
  const cheats = (probed.hotbar ?? [])[8] === 'minecraft:stone';
  await bridge.command('item replace entity @s hotbar.8 with minecraft:air').catch(() => {});
  await sleep(300);

  const world = await bridge.world(8).catch(() => ({}));
  return {
    cheats,
    entities: world.entities ?? 0,
    paused: Boolean(probed.paused),
  };
}

// ---- observation ----

/**
 * Waits until the client is actually keeping up before any module is measured.
 *
 * <p>The first full run reported 116 SKIP/BRIDGE because it started measuring
 * while the client was still loading chunks: the log said "Can't keep up! Running
 * 30890ms or 617 ticks behind", every marshalled call timed out, and a module
 * measured against a frozen tick loop reads as doing nothing.
 *
 * <p>Ticks are the signal, not FPS and not uptime. A client that is rendering but
 * not ticking still cannot run a single module, and the whole audit is a delta
 * over ticks.
 *
 * @returns {Promise<{tps: number, waitedMs: number}>}
 */
async function waitForStable(bridge, { timeoutMs = 180_000, windowMs = 2_000, minTps = 8 } = {}) {
  const startedAt = Date.now();
  let last = null;

  while (Date.now() - startedAt < timeoutMs) {
    let before;
    try {
      before = await bridge.health(10_000);
    } catch {
      await sleep(1_000);
      continue;
    }
    await sleep(windowMs);
    let after;
    try {
      after = await bridge.health(10_000);
    } catch {
      await sleep(1_000);
      continue;
    }

    const ticks = (after.clientTicks ?? 0) - (before.clientTicks ?? 0);
    const tps = ticks / (windowMs / 1000);
    last = tps;
    if (tps >= minTps) return { tps, waitedMs: Date.now() - startedAt };
    await sleep(1_000);
  }

  return { tps: last ?? 0, waitedMs: Date.now() - startedAt, timedOut: true };
}

/**
 * A cheap fingerprint of everything the audit treats as "the world moved".
 *
 * Split in two. `core` is what only a module can change: position, rotation,
 * selected slot, held item, hotbar, step height, the block hash and the inventory
 * hash. `volatile` is what the player's own vanilla input can also change, and it
 * is only compared when the audit is holding no key - a held attack damages the
 * target through vanilla code alone, and counting that as the module's effect is
 * how a liveness sweep ends up passing everything.
 */
function fingerprint(state, world) {
  return {
    core: {
      x: state?.x, y: state?.y, z: state?.z,
      yaw: state?.yaw, pitch: state?.pitch,
      food: state?.food,
      sprinting: state?.sprinting, sneaking: state?.sneaking,
      onGround: state?.onGround, vehicle: state?.vehicle,
      selectedSlot: state?.selectedSlot, heldItem: state?.heldItem,
      hotbar: state?.hotbar,
      stepHeight: state?.stepHeight,
      worldHash: world?.hash,
      inventoryHash: world?.inventoryHash,
      entities: world?.entities,
    },
    volatile: {
      health: state?.health,
      // Health of everything else nearby, so a module whose whole effect is damage
      // dealt is visible at all. Volatile for the same reason as the player's own
      // health: a held attack key and a provoked hit both move it by themselves, and
      // counting either as the module's effect would pass a module that does nothing.
      entityHealth: world?.entityHealth,
    },
  };
}

function diff(before, after, { includeVolatile = false, exclude = [] } = {}) {
  const ignored = new Set(exclude);
  const changed = [];
  const groups = includeVolatile ? ['core', 'volatile'] : ['core'];
  for (const group of groups) {
    for (const key of Object.keys(before[group])) {
      if (ignored.has(key)) continue;
      // Serialised comparison: `hotbar` is an array and reference equality would
      // report it changed on every single read.
      if (JSON.stringify(before[group][key]) !== JSON.stringify(after[group][key])) {
        changed.push(key);
      }
    }
  }
  return changed;
}

/**
 * One module: enable, observe, disable.
 *
 * @returns {Promise<object>} the per-module record
 */
async function testModule(bridge, module, options) {
  try { return await measureModule(bridge, module, options); }
  finally {
    for (const key of ['attack', 'use', 'forward', 'back', 'left', 'right', 'jump', 'sprint'])
      await bridge.input(key, false).catch(() => {});
    await safeToggle(bridge, module.name, false);
    if (HUNGER_HINT.test(module.description ?? ''))
      await bridge.command('effect clear @s minecraft:hunger').catch(() => {});
  }
}

async function measureModule(bridge, module, { dwellMs, provision: mayProvision, singleplayer }) {
  const name = module.name;
  const record = {
    name,
    className: module.class,
    category: module.category,
    description: module.description,
    expectation: expectationFor(module.description, module.class),
    status: 'UNKNOWN',
    reason: null,
    detail: null,
    inputHeld: null,
    provisioned: [],
    observed: {},
  };

  // A module that needs an opponent has no opponent. Settled before the enable so
  // the report says why instead of guessing at a mismatch it cannot measure.
  if (singleplayer && PLAYER_ONLY_CLASSES.has(module.class)) {
    record.status = 'SKIP';
    record.reason = 'NEEDS_PLAYER';
    record.detail = 'needs a second player in the world; single-player has one';
    return record;
  }

  // A module whose whole purpose is an optional integration cannot be measured
  // without the integration. Baritone reaches its API by reflection and does
  // nothing when it is absent, which is correct behaviour for an optional bridge.
  if (OPTIONAL_DEPENDENCY.test(module.description ?? '')) {
    record.status = 'SKIP';
    record.reason = 'OPTIONAL_DEPENDENCY';
    record.detail = 'requires a third-party mod that is not installed in this client';
    return record;
  }

  // A combat module that only fires while the button is down never sees its input
  // unless the audit presses it. The key is released before the module is switched
  // off, so a module that leaves state behind on disable still shows up.
  const holdKey = INPUT_HINT.test(module.description ?? '') ? 'attack' : null;
  record.inputHeld = holdKey;

  // A module that reacts to being damaged never sees its input in a prepared world
  // where nothing attacks the player.
  const provokeDamage = DAMAGE_HINT.test(module.description ?? '');
  record.damageProvoked = provokeDamage;

  // A module that reacts to hunger never sees its input either: a freshly loaded
  // player is at full food. Amplifier 9 drains fast enough to cross a typical
  // threshold inside the window; the effect is cleared when the module is switched off.
  const drainHunger = HUNGER_HINT.test(module.description ?? '');
  record.hungerDrained = drainHunger;
  if (drainHunger) {
    await bridge.command('effect give @s minecraft:hunger 999999 9 true').catch(() => {});
  }

  // Baseline, with the module off and no key held.
  let baselineState;
  let baselineWorld;
  try {
    baselineState = await read(() => bridge.state());
    baselineWorld = await read(() => bridge.world(8));
  } catch (failure) {
    record.status = 'SKIP';
    record.reason = 'BRIDGE';
    record.detail = failure.message;
    return record;
  }

  let kit = missingKit(module.description, baselineState.hotbar);
  if (kit && mayProvision) {
    const wanted = requiredItems(module.description);
    await provision(bridge, wanted);
    record.provisioned = wanted.map((hint) => hint.item);
    // Re-read: provisioning changes the inventory hash, so the baseline has to be
    // taken after it or every provisioned module would look like it moved the world.
    try {
      baselineState = await read(() => bridge.state());
      baselineWorld = await read(() => bridge.world(8));
    } catch (failure) {
      record.status = 'SKIP';
      record.reason = 'BRIDGE';
      record.detail = failure.message;
      return record;
    }
    kit = missingKit(module.description, baselineState.hotbar);
  }
  if (kit) {
    record.status = 'SKIP';
    record.reason = 'NO_KIT';
    record.detail = `needs ${kit} in the hotbar`;
    return record;
  }

  // Enable with counters zeroed: the read afterwards describes this window only.
  let enabled;
  try {
    enabled = await bridge.toggle(name, true, { reset: true });
  } catch (failure) {
    record.status = 'BROKEN';
    record.reason = 'ENABLE_THREW';
    record.detail = failure.message;
    return record;
  }
  if (enabled.accepted === false) {
    // A catalogue entry refuses setEnabled because it has no body to run. That is
    // the design of the entry, not a defect in it, so the label check settles it
    // before the refusal is allowed to read as broken.
    if (record.expectation === 'label') {
      record.status = 'STUB';
      record.reason = 'LABEL_ONLY';
      record.detail = 'catalogue entry: description promises behaviour, the class implements none';
      return record;
    }
    record.status = 'BROKEN';
    record.reason = 'ENABLE_REFUSED';
    record.detail = `setEnabled(true) left enabled=${enabled.enabled}`;
    return record;
  }

  if (holdKey) {
    // Recorded rather than swallowed: "the module did nothing" and "the button never
    // went down" produce the same empty fingerprint, and only one of them is a finding
    // about the module.
    const pressed = await bridge.input(holdKey, true).catch((failure) => ({ ok: false, error: failure.message }));
    record.inputAcknowledged = pressed?.down === true;
    if (!record.inputAcknowledged) record.inputError = pressed?.error ?? null;
  }
  if (provokeDamage) {
    // Mid-window, so the module has settled and the reaction is inside the sample.
    const lead = Math.floor(dwellMs * 0.4);
    await sleep(lead);
    await bridge.command('damage @s 4').catch(() => {});
    await sleep(dwellMs - lead);
  } else {
    await sleep(dwellMs);
  }
  if (holdKey) await bridge.input(holdKey, false).catch(() => {});

  let observed;
  let afterState;
  let afterWorld;
  try {
    observed = await read(() => bridge.modules());
    afterState = await read(() => bridge.state());
    afterWorld = await read(() => bridge.world(8));
  } catch (failure) {
    record.status = 'SKIP';
    record.reason = 'BRIDGE';
    record.detail = failure.message;
    await safeToggle(bridge, name, false);
    return record;
  }

  // Always turn it back off, whatever the observation said.
  await safeToggle(bridge, name, false);
  if (drainHunger) await bridge.command('effect clear @s minecraft:hunger').catch(() => {});

  const row = observed.modules?.find((entry) => entry.name === name) ?? {};
  const before = fingerprint(baselineState, baselineWorld);
  const after = fingerprint(afterState, afterWorld);
  // Health is excluded while a key is held: vanilla damages the target on its own,
  // and counting that as the module's effect would pass a module that does nothing.
  // It is excluded when the audit provoked damage for the same reason, from the other
  // direction - the drop the audit caused is not the module's doing either. The
  // hunger effect the audit applies before the baseline drains food and can cost
  // health during the window, and a held attack can kill the zombie and let its
  // drop land in the inventory; those keys are the audit's own doing, not a module's.
  const auditInduced = new Set();
  if (holdKey) {
    auditInduced.add('entities');
    auditInduced.add('inventoryHash');
    auditInduced.add('hotbar');
  }
  if (drainHunger) {
    auditInduced.add('food');
    auditInduced.add('health');
  }
  const changed = diff(before, after, {
    includeVolatile: !holdKey && !provokeDamage,
    exclude: [...auditInduced],
  });

  const ticks = row.ticks ?? 0;
  const renders = row.renders ?? 0;
  const errors = row.errors ?? 0;
  const transitions = row.transitions ?? 0;
  const stage = row.stage ?? null;

  record.observed = {
    ticks,
    renders,
    errors,
    transitions,
    stage,
    history: row.history ?? [],
    changed,
    lastError: row.lastError ?? null,
  };

  // 1. An exception is a defect regardless of anything else.
  if (errors > 0) {
    record.status = 'BROKEN';
    record.reason = 'EXCEPTION';
    record.detail = `${errors}x ${row.lastError ?? 'unknown'}`;
    return record;
  }

  // 2. A label-only entry describes behaviour it does not have.
  if (record.expectation === 'label') {
    record.status = ticks > 0 || renders > 0 || transitions > 0 ? 'UNKNOWN' : 'STUB';
    record.reason = record.status === 'STUB' ? 'LABEL_ONLY' : 'NO_FEATURE_ASSERTION';
    record.detail = record.status === 'STUB'
      ? 'catalogue entry: description promises behaviour, the class implements none'
      : null;
    return record;
  }

  // 3. Neither hook ran at all.
  if (ticks === 0 && renders === 0) {
    record.status = 'BROKEN';
    record.reason = 'NO_TICK';
    record.detail = 'enabled, client ticked, neither onTick nor onRenderFrame advanced';
    return record;
  }

  // 4. The signal has to match what the description promised.
  const moved = changed;

  if (record.expectation === 'render') {
    if (renders === 0 && transitions === 0 && moved.length === 0) {
      record.status = 'BROKEN';
      record.reason = 'MISMATCH_NO_RENDER';
      record.detail = 'description promises drawing; no render frame, no stage, no state change';
      return record;
    }
    record.status = 'UNKNOWN';
    record.reason = 'NO_RENDER_OUTPUT_EVIDENCE';
    record.detail = 'hook counters and state changes do not establish that pixels were drawn';
    return record;
  }

  if (record.expectation === 'world') {
    const acted = transitions > 0 || moved.length > 0;
    if (!acted) {
      record.status = 'BROKEN';
      record.reason = 'MISMATCH_NO_EFFECT';
      record.detail = 'description promises an action; no stage transition and nothing changed';
      return record;
    }
    record.status = 'UNKNOWN';
    record.reason = 'NO_ACTION_SPECIFIC_EVIDENCE';
    record.detail = 'Stage/fingerprint changes alone cannot establish the advertised action; an action-specific assertion and disabled input control are required';
    return record;
  }

  // Passive: only liveness is checkable.
  record.status = ticks > 0 || renders > 0 ? 'PASS' : 'BROKEN';
  record.reason = record.status === 'BROKEN' ? 'NO_TICK' : null;
  return record;
}

/**
 * A bridge read that tolerates a transient stall.
 *
 * <p>The client is a game with a render thread, and a chunk rebuild or a garbage
 * collection can push a single marshalled call past its bound. That is not a
 * finding about the module under test, so it is retried rather than recorded as
 * SKIP: three attempts a second and a half apart covers a stutter without hiding a
 * bridge that is genuinely gone.
 */
async function read(work, { attempts = 3, gapMs = 1_500 } = {}) {
  let lastError;
  for (let attempt = 0; attempt < attempts; attempt++) {
    try {
      return await work();
    } catch (failure) {
      lastError = failure;
      if (attempt < attempts - 1) await sleep(gapMs);
    }
  }
  throw lastError;
}

async function safeToggle(bridge, name, on) {
  try {
    await bridge.toggle(name, on, { reset: false });
  } catch {
    // The client may have dropped mid-run; the report records what was seen.
  }
}

// ---- report ----

function summarise(records) {
  const counts = { PASS: 0, BROKEN: 0, STUB: 0, SKIP: 0, UNKNOWN: 0 };
  for (const record of records) counts[record.status] = (counts[record.status] ?? 0) + 1;
  return counts;
}

function renderMarkdown(records, meta) {
  const counts = summarise(records);
  const lines = [];

  lines.push('# Module audit');
  lines.push('');
  lines.push(`- run at: ${meta.startedAt}`);
  lines.push(`- bridge: ${meta.port ? `127.0.0.1:${meta.port}` : 'external'}`);
  lines.push(`- world: ${meta.world ?? '(unspecified)'}`);
  lines.push(`- dwell: ${meta.dwellMs} ms per module`);
  lines.push(`- player-only skip: ${meta.playerOnly
    ? 'on (modules that need a second player are SKIP)'
    : 'off (those modules were measured against a summoned zombie)'}`);
  lines.push('- per-module reading of the BROKEN rows: broken-analysis.md');
  lines.push(`- modules measured: ${records.length}`);
  lines.push(`- client ticks during run: ${meta.clientTicks ?? 'n/a'}`);
  if (meta.prepared) {
    lines.push(`- world prepared: ${meta.prepared.cheats
      ? `yes (${meta.prepared.entities} entities)`
      : 'no - /summon was refused, cheats are off'}`);
  }
  lines.push('');
  lines.push('| verdict | count |');
  lines.push('| --- | --- |');
  for (const key of ['PASS', 'BROKEN', 'STUB', 'SKIP', 'UNKNOWN']) {
    lines.push(`| ${key} | ${counts[key] ?? 0} |`);
  }
  lines.push('');

  const broken = records.filter((record) => record.status === 'BROKEN');
  lines.push(`## BROKEN (${broken.length})`);
  lines.push('');
  lines.push('A module is here because its description promised something the client did');
  lines.push('not do while it was enabled: a hook threw, the enable did not stick, or the');
  lines.push('hooks ran and neither the world nor the screen moved. `ticks` and `renders`');
  lines.push('are the module\'s own counters, `input` is the key the audit held, `dmg` marks');
  lines.push('a provoked hit. A row with a high tick count, a held input and an empty change');
  lines.push('list is the shape of a module that is gated on a condition this world does not');
  lines.push('create - read the detail column against the source before treating it as a');
  lines.push('defect.');
  lines.push('');
  if (broken.length === 0) {
    lines.push('None.');
  } else {
    lines.push('| module | class | reason | detail | ticks | renders | transitions | stage | input |');
    lines.push('| --- | --- | --- | --- | --- | --- | --- | --- | --- |');
    for (const record of broken) {
      const o = record.observed;
      lines.push(
        `| ${record.name} | ${record.className} | ${record.reason} | ${escape(record.detail)} `
        + `| ${o.ticks ?? 0} | ${o.renders ?? 0} | ${o.transitions ?? 0} | ${o.stage ?? '-'} `
        + `| ${record.inputHeld ?? '-'} |`,
      );
    }
  }
  lines.push('');

  const stubs = records.filter((record) => record.status === 'STUB');
  if (stubs.length > 0) {
    lines.push(`## STUB (${stubs.length})`);
    lines.push('');
    lines.push('Catalogue entries: a description with no implementation behind it.');
    lines.push('');
    for (const record of stubs) {
      lines.push(`- **${record.name}** (${record.category}) - ${escape(record.description)}`);
    }
    lines.push('');
  }

  const unknown = records.filter((record) => record.status === 'UNKNOWN');
  if (unknown.length > 0) {
    lines.push('## UNKNOWN (' + unknown.length + ')', '', '| module | reason | detail |', '| --- | --- | --- |');
    for (const record of unknown) lines.push('| ' + record.name + ' | ' + (record.reason ?? '-') + ' | ' + escape(record.detail) + ' |');
    lines.push('');
  }

  const skipped = records.filter((record) => record.status === 'SKIP');
  if (skipped.length > 0) {
    lines.push(`## SKIP (${skipped.length})`);
    lines.push('');
    lines.push('Not a verdict on the code: the world did not offer the conditions to test it.');
    lines.push('');
    lines.push('| module | reason | detail |');
    lines.push('| --- | --- | --- |');
    for (const record of skipped) {
      lines.push(`| ${record.name} | ${record.reason} | ${escape(record.detail)} |`);
    }
    lines.push('');
  }

  lines.push(`## PASS (${counts.PASS ?? 0})`);
  lines.push('');
  lines.push('| module | expectation | ticks | renders | transitions | stage |');
  lines.push('| --- | --- | --- | --- | --- | --- |');
  for (const record of records.filter((entry) => entry.status === 'PASS')) {
    const o = record.observed;
    lines.push(
      `| ${record.name} | ${record.expectation} | ${o.ticks ?? 0} | ${o.renders ?? 0} `
      + `| ${o.transitions ?? 0} | ${o.stage ?? '-'} |`,
    );
  }
  lines.push('');

  return lines.join('\n');
}

function escape(value) {
  if (value === null || value === undefined) return '';
  return String(value).replace(/\|/g, '\\|').replace(/\n/g, ' ');
}

// ---- cli ----

function parseArgs(argv) {
  const options = {
    port: null,
    root: ROOT,
    world: null,
    dwellMs: 2500,
    filter: null,
    launch: false,
    keepOpen: false,
    prepare: true,
    provision: true,
    singleplayer: false,
    out: join(HERE, 'report'),
  };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    const next = () => argv[++i];
    switch (arg) {
      case '--port': options.port = Number(next()); break;
      case '--root': options.root = resolve(next()); break;
      case '--world': options.world = next(); break;
      case '--dwell': options.dwellMs = Number(next()); break;
      case '--filter': options.filter = new RegExp(next(), 'i'); break;
      case '--launch': options.launch = true; break;
      case '--keep-open': options.keepOpen = true; break;
      case '--singleplayer': options.singleplayer = true; break;
      case '--no-prepare': options.prepare = false; break;
      case '--no-provision': options.provision = false; break;
      case '--out': options.out = resolve(next()); break;
      case '--help':
      case '-h':
        console.log(usage());
        process.exit(0);
        break;
      default:
        if (arg.startsWith('--')) {
          console.error(`unknown option: ${arg}`);
          process.exit(2);
        }
    }
  }
  return options;
}

function usage() {
  return [
    'usage: node audit.mjs [options]',
    '',
    '  --port <n>        attach to a client already running the bridge on this port',
    '  --launch          start the dev client first (implies --port auto)',
    '  --singleplayer    the attached world has one player; player-only modules are SKIP',
    '  --world <folder>  singleplayer world folder under run/saves (with --launch)',
    '  --dwell <ms>      how long to leave each module on (default 2500)',
    '  --filter <regex>  only audit modules whose name matches',
    '  --keep-open       leave the client running after the run',
    '  --no-prepare      do not build the test world (fixed time, a target entity)',
    '  --no-provision    do not put required items in the hotbar before each module',
    '  --out <dir>       where to write report.md / report.json (default tools/mcp/minecraft-headless/report)',
  ].join('\n');
}

/** Picks a world folder to quick-play into when the caller did not name one. */
function pickWorld(root) {
  const saves = join(root, 'run', 'saves');
  if (!existsSync(saves)) return null;
  try {
    const worlds = readdirSync(saves, { withFileTypes: true })
      .filter((entry) => entry.isDirectory())
      .map((entry) => entry.name);
    return worlds[0] ?? null;
  } catch {
    return null;
  }
}

async function main() {
  const options = parseArgs(process.argv.slice(2));
  const startedAt = new Date().toISOString();

  let supervisor = null;
  let bridge;
  let fatal = false;

  try {
  if (options.launch) {
    const world = options.world ?? pickWorld(options.root);
    if (!world) {
      console.error('no singleplayer world under run/saves; create one or pass --world');
      process.exit(1);
    }
    supervisor = new Supervisor({ root: options.root, port: options.port, world });
    console.log(`[audit] launching client into "${world}" (bridge on port ${supervisor.port ?? 'auto'})`);
    bridge = await supervisor.launch();
    console.log(`[audit] bridge up on ${bridge.port}`);
    const state = await supervisor.waitForWorld();
    console.log(`[audit] in world: ${state.dimension}`);
  } else {
    if (!options.port) {
      console.error('pass --port <n> to attach, or --launch to start a client');
      console.error(usage());
      process.exit(2);
    }
    bridge = await Bridge.waitFor(options.port, { timeoutMs: 30_000 });
    console.log(`[audit] attached to bridge on ${bridge.port}`);
  }

  // A paused game stops ticking and every module would read as dead.
  const opening = await bridge.state();
  if (opening.paused) {
    console.error('[audit] client is paused; ticks are frozen and no module can be measured');
    if (supervisor && !options.keepOpen) await supervisor.stop();
    process.exitCode = 3;
    return;
  }
  if (!opening.inWorld) {
    console.error('[audit] client is not in a world; nothing to measure');
    if (supervisor && !options.keepOpen) await supervisor.stop();
    process.exitCode = 4;
    return;
  }

  const listing = await bridge.modules();
  for (const module of listing.modules ?? []) await safeToggle(bridge, module.name, false);
  let modules = listing.modules ?? [];
  if (options.filter) modules = modules.filter((module) => options.filter.test(module.name));

  // Build a world the modules can act in. Without this every placement module reads
  // NO_KIT and every combat module reads MISMATCH_NO_EFFECT, and the report is a
  // list of the audit's own limitations dressed up as findings.
  let worldReady = { cheats: false, entities: 0 };
  if (options.prepare) {
    worldReady = await prepareWorld(bridge);
    console.log(`[audit] world prepared: ${worldReady.entities} entities,`
      + ` cheats ${worldReady.cheats ? 'on' : 'REFUSED'}`);
    if (!worldReady.cheats) {
      console.error('[audit] /summon was refused; the world has no target and combat'
        + ' modules will report SKIP. Enable cheats on the world to measure them.');
    }
  }

  console.log(`[audit] ${modules.length} modules to measure, ${options.dwellMs} ms each`);

  // Nothing is measured until the tick loop is running at speed. Starting earlier
  // measures a frozen client and reports every module as doing nothing.
  const stability = await waitForStable(bridge);
  if (stability.timedOut) {
    console.error(`[audit] client is still behind (${stability.tps.toFixed(1)} tps after`
      + ` ${stability.waitedMs} ms); results will be unreliable`);
  } else {
    console.log(`[audit] client stable at ${stability.tps.toFixed(1)} tps`
      + ` after ${stability.waitedMs} ms`);
  }

  // Everything starts off, so one module's effect cannot be read as another's.
  for (const module of modules) await safeToggle(bridge, module.name, false);
  await sleep(500);

  const records = [];
  let index = 0;
  for (const module of modules) {
    index++;
    process.stdout.write(`[${String(index).padStart(3)}/${modules.length}] ${module.name.padEnd(24)} `);
    let record;
    try {
      record = await testModule(bridge, module, {
        dwellMs: options.dwellMs,
        provision: options.provision && worldReady.cheats,
        singleplayer: Boolean(options.launch || options.singleplayer),
      });
    } catch (failure) {
      record = {
        name: module.name,
        className: module.class,
        category: module.category,
        description: module.description,
        expectation: 'unknown',
        status: 'UNKNOWN',
        reason: 'AUDIT_ERROR',
        detail: failure.message,
        observed: {},
      };
    }
    records.push(record);
    console.log(`${record.status}${record.reason ? ` (${record.reason})` : ''}`);
  }

  // Leave the client the way it was found: everything off, no key held.
  await bridge.input('attack', false).catch(() => {});
  for (const module of modules) await safeToggle(bridge, module.name, false);

  const closing = await bridge.state().catch(() => ({}));
  const meta = {
    startedAt,
    port: bridge.port,
    world: options.world,
    dwellMs: options.dwellMs,
    clientTicks: closing.clientTicks,
    prepared: options.prepare ? worldReady : null,
    // Recorded because it changes the SKIP set: with the player-only skip on, the
    // modules that need a second player are never enabled, so they read SKIP instead
    // of a measurement taken against a summoned zombie.
    playerOnly: Boolean(options.launch || options.singleplayer),
  };

  mkdirSync(options.out, { recursive: true });
  const markdown = renderMarkdown(records, meta);
  writeFileSync(join(options.out, 'report.md'), `${markdown}\n`, 'utf8');
  writeFileSync(
    join(options.out, 'report.json'),
    `${JSON.stringify({ meta, counts: summarise(records), records }, null, 2)}\n`,
    'utf8',
  );

  const counts = summarise(records);
  console.log('');
  console.log(`[audit] PASS ${counts.PASS ?? 0}  BROKEN ${counts.BROKEN ?? 0}  `
    + `STUB ${counts.STUB ?? 0}  SKIP ${counts.SKIP ?? 0}  UNKNOWN ${counts.UNKNOWN ?? 0}`);
  console.log(`[audit] report: ${join(options.out, 'report.md')}`);

  if (supervisor && !options.keepOpen) await supervisor.stop();
  process.exitCode = (counts.BROKEN ?? 0) > 0 || (counts.UNKNOWN ?? 0) > 0 || (counts.STUB ?? 0) > 0 ? 1 : 0;
  } catch (failure) {
    fatal = true;
    throw failure;
  } finally {
    if (bridge) {
      for (const key of ['attack', 'use', 'forward', 'back', 'left', 'right', 'jump', 'sprint'])
        await bridge.input(key, false).catch(() => {});
    }
    if (supervisor && (!options.keepOpen || fatal)) await supervisor.stop();
  }
}

main().catch(async (failure) => {
  console.error(`[audit] failed: ${failure?.message ?? failure}`);
  process.exit(1);
});
