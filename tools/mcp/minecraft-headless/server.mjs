#!/usr/bin/env node
// language: JavaScript, file: server.mjs
//
// MCP server for the headless Minecraft audit rig.
//
// Transport: stdio, newline-delimited JSON-RPC 2.0. That is the transport every
// MCP client speaks to a `command` entry, so it needs no socket and no port of
// its own - the client owns this process's stdin/stdout.
//
// The server is a thin layer: it owns one Supervisor (the game process) and one
// Bridge (the in-game HTTP surface), and exposes them as tools. It does not
// decide what "working" means - that lives in audit.mjs, so a human running the
// CLI and an agent calling the tool get the same verdict from the same code.

import { createInterface } from 'node:readline';
import { spawn } from 'node:child_process';
import { dirname, resolve, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { sleep } from './lib/bridge.mjs';
import { Supervisor } from './lib/supervisor.mjs';

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(HERE, '..', '..', '..');

const PROTOCOL_VERSION = '2024-11-05';
const SERVER_INFO = { name: 'minecraft-headless', version: '1.0.0' };

// audit_run bounds: retain only the newest 2,097,152 characters of child output,
// and stop a wedged audit after 15 minutes so it cannot hold the tool queue.
const AUDIT_OUTPUT_CAP = 2 * 1024 * 1024;
const AUDIT_TIMEOUT_MS = 15 * 60 * 1000;
const AUDIT_KILL_GRACE_MS = 10 * 1000;

/** Long-lived process state. One client per server process. */
const state = {
  supervisor: null,
  bridge: null,
};

// ---- tool catalogue ----

const TOOLS = [
  {
    name: 'client_launch',
    description:
      'Start the dev client with the loopback test bridge enabled and quick-play into a '
      + 'singleplayer world. Waits until the client is actually in a world before returning. '
      + 'Idempotent: a second call while a client is running returns the existing status.',
    inputSchema: {
      type: 'object',
      properties: {
        world: { type: 'string', description: 'world folder under run/saves; the first one is used when omitted' },
        port: { type: 'integer', description: 'bridge port; a free one is chosen when omitted' },
        timeoutMs: { type: 'integer', description: 'how long to wait for the client to reach a world (default 420000)' },
      },
    },
  },
  {
    name: 'client_status',
    description: 'Whether the client process is alive, on which port, and the tail of its stderr.',
    inputSchema: { type: 'object', properties: {} },
  },
  {
    name: 'client_stop',
    description: 'Kill the client process tree and drop the bridge connection.',
    inputSchema: { type: 'object', properties: {} },
  },
  {
    name: 'client_state',
    description:
      'Player and world snapshot: position, rotation, health, food, sprint, held item, hotbar, '
      + 'pause flag, client tick and frame counters.',
    inputSchema: { type: 'object', properties: {} },
  },
  {
    name: 'client_world',
    description:
      'Change detector for the world around the player: rolling block hash, entity count and '
      + 'hotbar hash. Compare two reads to see whether anything was placed, broken or swapped.',
    inputSchema: {
      type: 'object',
      properties: { radius: { type: 'integer', description: 'cube radius in blocks (default 8, max 16)' } },
    },
  },
  {
    name: 'module_list',
    description:
      'Every registered module with its description, category, concrete class, enabled flag, '
      + 'tick/render/error counters, current stage and settings.',
    inputSchema: { type: 'object', properties: {} },
  },
  {
    name: 'module_toggle',
    description:
      'Switch one module on or off. With reset=true (the default) its counters and stage history '
      + 'are zeroed first, so the next read is a delta from this call.',
    inputSchema: {
      type: 'object',
      properties: {
        name: { type: 'string', description: 'exact module name' },
        on: { type: 'boolean', description: 'true to enable, false to disable' },
        reset: { type: 'boolean', description: 'zero counters before toggling (default true)' },
      },
      required: ['name', 'on'],
    },
  },
  {
    name: 'stage_board',
    description:
      'The Debug stage board: current line per module plus the bounded history and transition count '
      + 'that shows a cycle completed rather than stalled.',
    inputSchema: { type: 'object', properties: {} },
  },
  {
    name: 'client_log',
    description: 'Tail of the client\'s own log file.',
    inputSchema: {
      type: 'object',
      properties: { lines: { type: 'integer', description: 'how many trailing lines (default 200)' } },
    },
  },
  {
    name: 'audit_run',
    description:
      'Run the full description-driven audit: for every module, enable, observe, disable and classify '
      + 'as PASS, BROKEN, STUB or SKIP. Writes report.md and report.json and returns the summary.',
    inputSchema: {
      type: 'object',
      properties: {
        filter: { type: 'string', description: 'regex on module name' },
        dwellMs: { type: 'integer', description: 'milliseconds each module stays enabled (default 2500)' },
        launch: { type: 'boolean', description: 'launch a client first if none is running' },
        world: { type: 'string', description: 'world folder to launch into' },
      },
    },
  },
];

// ---- handlers ----

async function requireBridge() {
  if (state.bridge) return state.bridge;
  throw new Error('no client attached: call client_launch first');
}

async function toolClientLaunch(args = {}) {
  if (state.supervisor?.isRunning()) {
    return { content: [{ type: 'text', text: JSON.stringify(state.supervisor.status(), null, 2) }] };
  }
  const supervisor = new Supervisor({
    root: ROOT,
    port: args.port ?? null,
    world: args.world ?? null,
  });
  // Quick-play needs a world folder; the first one on disk is the sane default.
  supervisor.world = supervisor.world ?? supervisor.listWorlds()[0] ?? null;
  if (!supervisor.world) throw new Error('no singleplayer world under run/saves; pass world');

  state.supervisor = supervisor;
  let worldState;
  try {
    state.bridge = await supervisor.launch({ timeoutMs: args.timeoutMs ?? 420_000 });
    worldState = await supervisor.waitForWorld({ timeoutMs: args.timeoutMs ?? 240_000 });
  } catch (failure) {
    await supervisor.stop();
    state.supervisor = null;
    state.bridge = null;
    throw failure;
  }

  return {
    content: [{
      type: 'text',
      text: JSON.stringify({
        ok: true,
        port: supervisor.port,
        world: supervisor.world,
        dimension: worldState.dimension,
        position: { x: worldState.x, y: worldState.y, z: worldState.z },
        status: supervisor.status(),
      }, null, 2),
    }],
  };
}

async function toolClientStop() {
  const supervisor = state.supervisor;
  state.supervisor = null;
  state.bridge = null;
  if (!supervisor) return text({ ok: true, stopped: false, note: 'no client was running' });
  await supervisor.stop();
  return text({ ok: true, stopped: true });
}

async function toolClientStatus() {
  if (!state.supervisor) return text({ running: false });
  return text(state.supervisor.status());
}

async function toolClientState() {
  return text(await (await requireBridge()).state());
}

async function toolClientWorld(args = {}) {
  return text(await (await requireBridge()).world(args.radius ?? 8));
}

async function toolModuleList() {
  return text(await (await requireBridge()).modules());
}

async function toolModuleToggle(args = {}) {
  if (!args.name) throw new Error('name is required');
  const bridge = await requireBridge();
  const result = await bridge.toggle(args.name, Boolean(args.on), { reset: args.reset !== false });
  // A short settle so the counters reflect at least one tick before the caller reads.
  await sleep(150);
  return text(result);
}

async function toolStageBoard() {
  return text(await (await requireBridge()).stages());
}

async function toolClientLog(args = {}) {
  return text(await (await requireBridge()).log(args.lines ?? 200));
}

/**
 * Runs audit.mjs as a child process.
 *
 * Deliberately a subprocess rather than an import: the audit takes minutes, and a
 * tool call that blocks this event loop would stop the server answering the
 * client's own keepalives. The child streams, and the summary comes back whole.
 */
function toolAuditRun(args = {}) {
  return new Promise((resolveTool, rejectTool) => {
    const cliArgs = [join(HERE, 'audit.mjs')];
    if (state.supervisor?.isRunning() && state.bridge) {
      cliArgs.push('--port', String(state.bridge.port));
      // An attached client launched by this server is singleplayer, so modules that
      // need an opponent must be classified as such rather than measured against a
      // world that cannot contain one.
      if (state.supervisor.world && !state.supervisor.multiplayer) cliArgs.push('--singleplayer');
    } else if (args.launch) {
      cliArgs.push('--launch');
      if (args.world) cliArgs.push('--world', args.world);
    } else {
      rejectTool(new Error('no client attached: pass launch=true or call client_launch first'));
      return;
    }
    if (args.filter) cliArgs.push('--filter', args.filter);
    if (args.dwellMs) cliArgs.push('--dwell', String(args.dwellMs));

    const child = spawn(process.execPath, cliArgs, {
      cwd: ROOT,
      stdio: ['ignore', 'pipe', 'pipe'],
    });

    let stdout = '';
    let stderr = '';
    let settled = false;
    let timedOut = false;
    let timeoutTimer = null;
    let killTimer = null;

    // Keep only the newest bytes across both streams so a chatty child cannot
    // grow the server's memory without bound.
    const trimCaptured = () => {
      let excess = stdout.length + stderr.length - AUDIT_OUTPUT_CAP;
      while (excess > 0) {
        const trimStdout = stdout.length >= stderr.length;
        const buffer = trimStdout ? stdout : stderr;
        const cut = Math.min(excess, buffer.length);
        if (trimStdout) stdout = stdout.slice(cut);
        else stderr = stderr.slice(cut);
        excess -= cut;
      }
    };
    const settle = (finish) => {
      if (settled) return;
      settled = true;
      clearTimeout(timeoutTimer);
      clearTimeout(killTimer);
      finish();
    };

    timeoutTimer = setTimeout(() => {
      timedOut = true;
      child.kill('SIGTERM');
      // If the child ignores the signal, fail the call so the serialized queue
      // is released instead of waiting on a process that never exits.
      killTimer = setTimeout(() => {
        child.kill('SIGKILL');
        settle(() => rejectTool(new Error(
          `audit_run timed out after ${AUDIT_TIMEOUT_MS / 60000} minutes and the child did not exit`,
        )));
      }, AUDIT_KILL_GRACE_MS);
    }, AUDIT_TIMEOUT_MS);

    child.stdout.on('data', (chunk) => {
      stdout += chunk.toString();
      trimCaptured();
    });
    child.stderr.on('data', (chunk) => {
      stderr += chunk.toString();
      trimCaptured();
    });
    child.on('error', (failure) => settle(() => rejectTool(failure)));
    child.on('exit', (code, signal) => {
      settle(() => {
        const summary = stdout.split('\n').filter((line) => line.startsWith('[audit]')).join('\n');
        resolveTool({
          content: [{
            type: 'text',
            text: JSON.stringify({
              exitCode: code,
              timedOut,
              signal: signal ?? null,
              summary: summary || stdout.slice(-4000),
              stderr: stderr.slice(-2000),
              report: join(HERE, 'report', 'report.md'),
            }, null, 2),
          }],
          isError: timedOut || (code !== 0 && code !== 1),
        });
      });
    });
  });
}

function text(value) {
  return { content: [{ type: 'text', text: JSON.stringify(value, null, 2) }] };
}

const HANDLERS = {
  client_launch: toolClientLaunch,
  client_status: toolClientStatus,
  client_stop: toolClientStop,
  client_state: toolClientState,
  client_world: toolClientWorld,
  module_list: toolModuleList,
  module_toggle: toolModuleToggle,
  stage_board: toolStageBoard,
  client_log: toolClientLog,
  audit_run: toolAuditRun,
};

// ---- json-rpc ----

function send(message) {
  process.stdout.write(`${JSON.stringify(message)}\n`);
}

function reply(id, result) {
  send({ jsonrpc: '2.0', id, result });
}

function fail(id, code, message) {
  send({ jsonrpc: '2.0', id, error: { code, message } });
}

let operationQueue = Promise.resolve();
function serialize(work) {
  const next = operationQueue.then(work);
  operationQueue = next.catch(() => {});
  return next;
}

async function dispatch(message) {
  const { id, method, params } = message;

  // Notifications carry no id and get no answer.
  if (id === undefined) return;

  switch (method) {
    case 'initialize':
      reply(id, {
        protocolVersion: PROTOCOL_VERSION,
        capabilities: { tools: { listChanged: false } },
        serverInfo: SERVER_INFO,
      });
      return;

    case 'ping':
      reply(id, {});
      return;

    case 'tools/list':
      reply(id, { tools: TOOLS });
      return;

    case 'resources/list':
      reply(id, { resources: [] });
      return;

    case 'prompts/list':
      reply(id, { prompts: [] });
      return;

    case 'tools/call': {
      const name = params?.name;
      const handler = HANDLERS[name];
      if (!handler) {
        fail(id, -32602, `unknown tool: ${name}`);
        return;
      }
      try {
        reply(id, await serialize(() => handler(params?.arguments ?? {})));
      } catch (failure) {
        reply(id, {
          content: [{ type: 'text', text: `error: ${failure?.message ?? failure}` }],
          isError: true,
        });
      }
      return;
    }

    default:
      fail(id, -32601, `method not found: ${method}`);
  }
}

function main() {
  const rl = createInterface({ input: process.stdin, crlfDelay: Infinity });
  rl.on('line', (line) => {
    const trimmed = line.trim();
    if (!trimmed) return;
    let message;
    try {
      message = JSON.parse(trimmed);
    } catch {
      fail(null, -32700, 'parse error');
      return;
    }
    dispatch(message).catch((failure) => {
      fail(message?.id ?? null, -32603, `internal error: ${failure?.message ?? failure}`);
    });
  });

  rl.on('close', async () => {
    await operationQueue;
    if (state.supervisor) await state.supervisor.stop().catch(() => {});
    process.exit(0);
  });
}

main();
