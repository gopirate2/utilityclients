// language: JavaScript, file: bridge.mjs
// HTTP client for the in-game test bridge (com.baggute.cheatclient.testing.TestBridge).
//
// No dependencies: `fetch` is global in Node 18+, and the bridge speaks plain
// JSON over loopback. Every method returns the parsed body and throws on a
// transport failure, so a caller never has to distinguish "no answer" from
// "answer with ok:false".

const DEFAULT_HOST = '127.0.0.1';
/** Cap for response bodies: the bridge only ever returns small JSON documents. */
const MAX_RESPONSE_BYTES = 8 * 1024 * 1024;

async function readTextCapped(response, limit) {
  const declared = Number(response.headers.get('content-length') ?? NaN);
  if (Number.isFinite(declared) && declared > limit) {
    throw new Error(`response exceeds ${limit} bytes`);
  }
  if (!response.body || typeof response.body.getReader !== 'function') {
    const text = await response.text();
    if (Buffer.byteLength(text, 'utf8') > limit) throw new Error(`response exceeds ${limit} bytes`);
    return text;
  }
  const reader = response.body.getReader();
  const chunks = [];
  let total = 0;
  try {
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > limit) {
        try { await reader.cancel(); } catch { /* already closed */ }
        throw new Error(`response exceeds ${limit} bytes`);
      }
      chunks.push(Buffer.from(value));
    }
  } finally {
    try { reader.releaseLock(); } catch { /* stream already released */ }
  }
  return Buffer.concat(chunks).toString('utf8');
}

export class BridgeError extends Error {
  constructor(message, { status = 0, body = null } = {}) {
    super(message);
    this.name = 'BridgeError';
    this.status = status;
    this.body = body;
  }
}

export class Bridge {
  /**
   * @param {number} port port the client bound the bridge to
   * @param {string} host loopback address; the bridge only ever binds loopback
   */
  constructor(port, host = DEFAULT_HOST) {
    if (!Number.isInteger(port) || port <= 0 || port > 65535) {
      throw new BridgeError(`invalid bridge port: ${port}`);
    }
    this.port = port;
    this.host = host;
    const hostPart = host.includes(':') && !host.startsWith('[') ? `[${host}]` : host;
    this.base = `http://${hostPart}:${port}`;
  }

  async #request(method, path, { timeoutMs = 15_000, signal } = {}) {
    const controller = new AbortController();
    const abort = () => controller.abort(signal.reason);
    if (signal?.aborted) abort();
    else signal?.addEventListener('abort', abort, { once: true });
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    let response, text;
    try {
      response = await fetch(`${this.base}${path}`, {
        method,
        signal: controller.signal,
        headers: { accept: 'application/json' },
      });
      text = await readTextCapped(response, MAX_RESPONSE_BYTES);
    } catch (failure) {
      throw new BridgeError(`${method} ${path} failed: ${failure?.message ?? failure}`);
    } finally {
      clearTimeout(timer);
      signal?.removeEventListener('abort', abort);
    }

    let body;
    try {
      body = text.length ? JSON.parse(text) : {};
    } catch {
      throw new BridgeError(`${method} ${path} returned non-JSON`, {
        status: response.status,
        body: text.slice(0, 400),
      });
    }

    if (!response.ok || (body && body.ok === false)) {
      throw new BridgeError(`${method} ${path}: ${body?.error ?? `HTTP ${response.status}`}`, {
        status: response.status,
        body,
      });
    }
    return body;
  }

  /** Liveness. Does not touch the world, so it answers while a world loads. */
  health(timeoutMs = 5_000, signal) {
    return this.#request('GET', '/health', { timeoutMs, signal });
  }

  /** Player and world snapshot. */
  state() {
    return this.#request('GET', '/state', { timeoutMs: 40_000 });
  }

  /** Rolling block / entity / hotbar hashes around the player. */
  world(radius = 8) {
    return this.#request('GET', `/world?radius=${radius}`, { timeoutMs: 40_000 });
  }

  /** Every registered module with counters, stage and settings. */
  modules() {
    return this.#request('GET', '/modules', { timeoutMs: 45_000 });
  }

  /** Stage board: overlay lines plus per-module history and transition counts. */
  stages() {
    return this.#request('GET', '/stages');
  }

  /** Tail of the client's own log file. */
  log(lines = 200) {
    return this.#request('GET', `/log?lines=${lines}`, { timeoutMs: 20_000 });
  }

  /**
   * Switches one module on or off.
   * `reset` zeroes its counters and stage history first, which is what makes the
   * next read a delta over the window the caller just opened.
   */
  toggle(name, on, { reset = true } = {}) {
    const query = new URLSearchParams({ name, on: String(Boolean(on)), reset: reset ? '1' : '0' });
    return this.#request('POST', `/module?${query}`, { timeoutMs: 45_000 });
  }

  /** Zeroes counters for one module, or for every module when `name` is omitted. */
  reset(name) {
    const query = name ? `?name=${encodeURIComponent(name)}` : '';
    return this.#request('POST', `/reset${query}`, { timeoutMs: 45_000 });
  }

  /**
   * Holds or releases a vanilla key.
   *
   * Sets the `KeyMapping` state, which is the same call the input handler makes, so
   * every consumer - vanilla and module alike - reads it as a real press.
   */
  input(key, down) {
    const query = new URLSearchParams({ key, down: String(Boolean(down)) });
    return this.#request('POST', `/input?${query}`, { timeoutMs: 30_000 });
  }

  /** Runs a vanilla command as the player. Requires cheats in the world. */
  command(cmd) {
    return this.#request('POST', `/command?${new URLSearchParams({ cmd })}`, { timeoutMs: 30_000 });
  }

  /** Polls health until the bridge answers or the deadline passes. */
  static async waitFor(port, { timeoutMs = 180_000, intervalMs = 500, host = DEFAULT_HOST, signal } = {}) {
    const bridge = new Bridge(port, host);
    const deadline = Date.now() + timeoutMs;
    let lastError = null;
    while (Date.now() < deadline) {
      signal?.throwIfAborted();
      try {
        await bridge.health(Math.max(1, Math.min(2_000, deadline - Date.now())), signal);
        signal?.throwIfAborted();
        return bridge;
      } catch (failure) {
        signal?.throwIfAborted();
        lastError = failure;
        await sleep(Math.min(intervalMs, Math.max(0, deadline - Date.now())), signal);
      }
    }
    throw new BridgeError(
      `bridge on ${host}:${port} did not answer within ${timeoutMs}ms`
        + (lastError ? ` (last: ${lastError.message})` : ''),
    );
  }
}

export function sleep(ms, signal) {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) { reject(signal.reason); return; }
    const abort = () => { clearTimeout(timer); reject(signal.reason); };
    const timer = setTimeout(() => { signal?.removeEventListener('abort', abort); resolve(); }, ms);
    signal?.addEventListener('abort', abort, { once: true });
  });
}
