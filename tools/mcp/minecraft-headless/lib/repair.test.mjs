import assert from 'node:assert/strict';
import { mkdtemp, mkdir, writeFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { createServer } from 'node:http';
import { Bridge } from './bridge.mjs';
import { Supervisor } from './supervisor.mjs';

const server = createServer((request, response) => { response.writeHead(503); response.end('{}'); });
await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
try {
  const controller = new AbortController();
  const started = Date.now();
  const pending = Bridge.waitFor(server.address().port, { timeoutMs: 20_000, intervalMs: 10_000, signal: controller.signal });
  setTimeout(() => controller.abort(), 50);
  await assert.rejects(pending, error => error.name === 'AbortError');
  assert.ok(Date.now() - started < 1000, 'aborted bridge sleep must stop promptly');
  await assert.rejects(Bridge.waitFor(server.address().port, { timeoutMs: 80, intervalMs: 50 }), /did not answer/);
} finally { await new Promise(resolve => server.close(resolve)); }

const directory = await mkdtemp(join(tmpdir(), 'uc-supervisor-check-'));
try {
  const launch = join(directory, process.platform === 'win32' ? 'gradlew.bat' : 'gradlew');
  await mkdir(join(directory, 'run'));
  await writeFile(launch, process.platform === 'win32' ? '@exit /b 17\r\n' : '#!/bin/sh\nexit 17\n', { mode: 0o755 });
  const supervisor = new Supervisor({ root: directory, unpause: false });
  const started = Date.now();
  await assert.rejects(supervisor.launch({ timeoutMs: 20_000 }), /exited before bridge readiness/);
  assert.ok(Date.now() - started < 5000, 'process exit must beat the readiness timeout');
  assert.equal(supervisor.isRunning(), false);
  assert.equal(supervisor.readyController, null);
  assert.equal(supervisor.launchPromise, null);
} finally { await rm(directory, { recursive: true, force: true }); }
console.log('PASS: bridge abort/deadline and failed-launch readiness cleanup');
