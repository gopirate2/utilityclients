import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { Bridge, BridgeError } from '../lib/bridge.mjs';

async function withServer(handler, run) {
  const server = createServer(handler);
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  try { await run(new Bridge(server.address().port)); }
  finally {
    server.closeAllConnections();
    await new Promise((resolve) => server.close(resolve));
  }
}

test('timeout remains active after headers while response body stalls', async () => {
  await withServer((_req, res) => {
    res.writeHead(200, { 'content-type': 'application/json' });
    res.write('{"ok":');
  }, async (bridge) => {
    const start = Date.now();
    await assert.rejects(bridge.health(100), BridgeError);
    assert.ok(Date.now() - start < 2000);
  });
});

test('HTTP failure is rejected even when JSON lacks ok:false', async () => {
  await withServer((_req, res) => {
    res.writeHead(503, { 'content-type': 'application/json' });
    res.end('{"message":"unavailable"}');
  }, async (bridge) => {
    await assert.rejects(bridge.health(), (error) => error instanceof BridgeError && error.status === 503);
  });
});

test('successful response and application-level rejection remain distinct', async () => {
  let requests = 0;
  await withServer((_req, res) => res.end(++requests === 1 ? '{"ok":true}' : '{"ok":false,"error":"busy"}'),
    async (bridge) => {
      assert.deepEqual(await bridge.health(), { ok: true });
      await assert.rejects(bridge.health(), /busy/);
    });
});
