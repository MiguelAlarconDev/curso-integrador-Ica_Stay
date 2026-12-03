import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import assert from 'node:assert/strict';

const config = JSON.parse(readFileSync(new URL('../vercel.json', import.meta.url), 'utf8'));

test('only the AI prefix proxies to the fixed Render target before the SPA fallback', () => {
  assert.deepEqual(config.rewrites, [
    { source: '/api/v1/ai/:path*', destination: 'https://icastay-backend.onrender.com/api/v1/ai/:path*' },
    { source: '/(.*)', destination: '/index.html' },
  ]);
  assert.equal(config.redirects, undefined);
  assert.equal(config.routes, undefined);
});

test('AI responses are not cached and browser security headers are not overwritten', () => {
  assert.deepEqual(config.headers, [{
    source: '/api/v1/ai/:path*', headers: [{ key: 'Cache-Control', value: 'no-store' }],
  }]);
});
