// language: JavaScript, file: supervisor.mjs
// Process manager for the automated audit: starts the dev client, waits for the
// in-game bridge, and tears the whole process tree down again.
//
// The client is launched through Gradle because that is the only path that has
// the remapped Minecraft jar, the assets and the mod already on the classpath.
// The two properties the audit needs are passed with -P and wired into the
// runClient task in build.gradle, so this file never has to know how Loom
// assembles a command line.

import { spawn, execFile } from 'node:child_process';
import { createServer } from 'node:net';
import { existsSync, readFileSync, writeFileSync, mkdirSync, appendFileSync, readdirSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { Bridge, sleep } from './bridge.mjs';

const IS_WINDOWS = process.platform === 'win32';

/** Reserves a free TCP port by binding 0 and releasing it. */
export function freePort() {
  return new Promise((resolvePort, reject) => {
    const probe = createServer();
    probe.unref();
    probe.on('error', reject);
    probe.listen(0, '127.0.0.1', () => {
      const { port } = probe.address();
      probe.close(() => resolvePort(port));
    });
  });
}

export class Supervisor {
  /**
   * @param {object} options
   * @param {string} options.root repository root (the directory holding gradlew)
   * @param {number} [options.port] bridge port; a free one is chosen when omitted
   * @param {string} [options.world] singleplayer world folder under run/saves
   * @param {string} [options.multiplayer] host:port to quick-play into instead
   * @param {boolean} [options.unpause] force pauseOnLostFocus=false in options.txt
   */
  constructor({ root, port = null, world = null, multiplayer = null, unpause = true }) {
    this.root = resolve(root);
    this.port = port;
    this.world = world;
    this.multiplayer = multiplayer;
    this.unpause = unpause;
    this.child = null;
    this.bridge = null;
    this.launchPromise = null;
    this.readyController = null;
    this.stdout = [];
    this.stderr = [];
    this.startedAt = 0;
    this.logPath = join(this.root, 'tools', 'mcp', 'minecraft-headless', 'last-client.log');
  }

  get gradlew() {
    return join(this.root, IS_WINDOWS ? 'gradlew.bat' : 'gradlew');
  }

  /**
   * The singleplayer world folders under run/saves.
   *
   * Quick-play takes the *directory* name, not the display name in level.dat.
   * The launcher argument is resolved as a path first, so passing "New World"
   * when the folder is also "New World" happens to work - but a renamed world
   * would silently fail to load, which is why the folder is what is listed here.
   */
  listWorlds() {
    const saves = join(this.root, 'run', 'saves');
    if (!existsSync(saves)) return [];
    try {
      return readdirSync(saves, { withFileTypes: true })
        .filter((entry) => entry.isDirectory())
        .map((entry) => entry.name);
    } catch {
      return [];
    }
  }

  /**
   * Forces pauseOnLostFocus=false.
   *
   * A paused singleplayer game stops calling the client tick, and every module
   * then reads as dead. The audit runs while the window is unfocused, so this is
   * not a preference - without it the whole run is a false negative.
   */
  prepareOptions() {
    if (!this.unpause) return;
    const optionsPath = join(this.root, 'run', 'options.txt');
    try {
      const existing = existsSync(optionsPath) ? readFileSync(optionsPath, 'utf8') : '';
      const line = 'pauseOnLostFocus:false';
      if (existing.includes('pauseOnLostFocus:')) {
        const updated = existing.replace(/^pauseOnLostFocus:.*$/m, line);
        if (updated !== existing) writeFileSync(optionsPath, updated, 'utf8');
      } else {
        writeFileSync(optionsPath, `${existing}${existing.endsWith('\n') || !existing ? '' : '\n'}${line}\n`, 'utf8');
      }
    } catch {
      // A read-only profile is not worth failing a launch over; the audit reports
      // the paused flag from /state instead.
    }
  }

  /**
   * Starts the client and waits for the bridge.
   *
   * @param {object} [options]
   * @param {number} [options.timeoutMs] how long to wait for the bridge
   * @returns {Promise<Bridge>}
   */
  launch(options = {}) {
    if (this.launchPromise) return this.launchPromise;
    this.launchPromise = this.launchOnce(options).catch(async (failure) => {
      // Refusing a second launch must not tear down the healthy client that is
      // already running: only stop a child spawned by this attempt.
      if (failure?.code !== 'UC_ALREADY_RUNNING') await this.stop();
      throw failure;
    }).finally(() => { this.launchPromise = null; });
    return this.launchPromise;
  }

  async launchOnce({ timeoutMs = 420_000 } = {}) {
    if (this.child) {
      const running = new Error('client already running');
      running.code = 'UC_ALREADY_RUNNING';
      throw running;
    }

    this.port = this.port ?? (await freePort());
    this.prepareOptions();

    const args = ['runClient', '--offline', '--console=plain', `-PbridgePort=${this.port}`];
    if (this.world) args.push(`-PquickPlay=${this.world}`);
    if (this.multiplayer) args.push(`-PquickPlayMultiplayer=${this.multiplayer}`);

    const command = IS_WINDOWS ? 'cmd.exe' : this.gradlew;
    const commandArgs = IS_WINDOWS
      ? ['/c', this.gradlew, ...args]
      : args;

    mkdirSync(join(this.root, 'tools', 'mcp', 'minecraft-headless'), { recursive: true });
    // Truncate the launch log. A reader that still holds the handle - a `tee` in
    // another shell, an open editor - makes this fail on Windows, and a locked
    // convenience log is not worth refusing to start the client over.
    try {
      writeFileSync(this.logPath, '', 'utf8');
    } catch {
      // Append-only from here; the audit reads /log from the client anyway.
    }

    this.child = spawn(command, commandArgs, {
      cwd: this.root,
      windowsHide: true,
      detached: !IS_WINDOWS,
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    let rejectLaunch;
    const launchFailure = new Promise((resolve, reject) => { rejectLaunch = reject; });
    const launchedChild = this.child;
    launchedChild.once('error', (failure) => {
      if (this.child === launchedChild) this.exitCode = -1;
      rejectLaunch(new Error('client launch failed: ' + failure.message));
    });
    this.exitCode = undefined;
    this.startedAt = Date.now();

    const MAX_LOG_BYTES = 64 * 1024;
    const capture = (bucket) => {
      let bytes = 0;
      return (chunk) => {
        const text = chunk.toString();
        bucket.push(text);
        bytes += Buffer.byteLength(text);
        // Bound retained output by bytes rather than chunk count: a few large
        // pipe chunks could otherwise hold hundreds of megabytes per stream.
        while (bucket.length > 0 && bytes > MAX_LOG_BYTES) {
          bytes -= Buffer.byteLength(bucket.shift());
        }
        try {
          appendFileSync(this.logPath, text, 'utf8');
        } catch {
          // The launch log is a convenience; the audit reads /log from the client.
        }
      };
    };
    this.child.stdout?.on('data', capture(this.stdout));
    this.child.stderr?.on('data', capture(this.stderr));
    this.child.on('exit', (code) => {
      if (this.child === launchedChild) this.exitCode = code;
      rejectLaunch(new Error('client exited before bridge readiness (code ' + code + ')'));
    });

    const controller = new AbortController();
    this.readyController = controller;
    try {
      this.bridge = await Promise.race([Bridge.waitFor(this.port, { timeoutMs, signal: controller.signal }), launchFailure]);
      return this.bridge;
    } finally {
      controller.abort();
      if (this.readyController === controller) this.readyController = null;
    }
  }

  /** Waits until the client is actually in a world, not just at the main menu. */
  async waitForWorld({ timeoutMs = 240_000, intervalMs = 1000 } = {}) {
    if (!this.bridge) throw new Error('client not launched');
    const deadline = Date.now() + timeoutMs;
    while (Date.now() < deadline) {
      try {
        const state = await this.bridge.state();
        if (state.inWorld) return state;
      } catch {
        // Bridge busy loading; keep waiting.
      }
      await sleep(intervalMs);
    }
    throw new Error(`client did not enter a world within ${timeoutMs}ms`);
  }

  /** True while the launched process is alive. */
  isRunning() {
    return this.child !== null && this.exitCode === undefined;
  }

  status() {
    return {
      running: this.isRunning(),
      port: this.port,
      pid: this.child?.pid ?? null,
      exitCode: this.exitCode ?? null,
      uptimeMs: this.startedAt ? Date.now() - this.startedAt : 0,
      logPath: this.logPath,
      tail: this.stderr.slice(-8).join('').split('\n').filter(Boolean).slice(-8),
    };
  }

  /** Kills the whole tree. Gradle spawns the game JVM, so a bare kill orphans it. */
  async stop() {
    this.readyController?.abort();
    const child = this.child;
    this.child = null;
    this.bridge = null;
    if (!child?.pid) return;
    let killError = null;
    if (IS_WINDOWS) {
      if (child.exitCode === null)
        await new Promise((done) => execFile('taskkill', ['/pid', String(child.pid), '/T', '/F'], (error) => {
          if (error) killError = error;
          done();
        }));
    } else {
      const groupAlive = () => {
        try { process.kill(-child.pid, 0); return true; } catch { return false; }
      };
      try { process.kill(-child.pid, 'SIGTERM'); } catch { child.kill('SIGTERM'); }
      const deadline = Date.now() + 5000;
      while (groupAlive() && Date.now() < deadline) await sleep(100);
      if (groupAlive()) { try { process.kill(-child.pid, 'SIGKILL'); } catch { child.kill('SIGKILL'); } }
    }
    if (child.exitCode === null)
      await Promise.race([new Promise((done) => child.once('exit', done)), sleep(3000)]);
    if (killError && child.exitCode === null)
      throw new Error('could not confirm client termination: ' + killError.message);
  }
}
