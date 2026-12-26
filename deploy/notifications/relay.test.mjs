import { test } from 'node:test';
import assert from 'node:assert/strict';
import { relay } from './relay.mjs';

test('local notifications, rotation and failure handling without contacting Telegram', async t => {
  let key = 'first';
  const calls = [];
  const server = relay(
    () => ({ token: key, chat: 'synthetic' }),
    async (url, options) => {
      calls.push({ url, options });
      if (key === 'invalid') throw Error(url);
      return Response.json({ ok: key !== 'rejected' });
    }
  );
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  t.after(() => server.close());
  const origin = 'http://127.0.0.1:' + server.address().port;
  const post = body => fetch(origin + '/notify', {
    method: 'POST', body: JSON.stringify(body), headers: { 'Content-Type': 'application/json' }
  });
  assert.equal((await fetch(origin + '/ready')).status, 200);
  assert.equal((await fetch(origin + '/notify')).status, 404);
  for (const bad of [null, {}, { text: ' ' }, { text: 'x'.repeat(4097) }, { text: 'x', chat_id: 'other' }]) {
    assert.equal((await post(bad)).status, 400);
  }
  assert.equal(calls.length, 0);
  for (key of ['first', 'second', 'invalid', 'rejected']) {
    const text = '배포 ' + key;
    const response = await post({ text });
    assert.equal(response.status, ['invalid', 'rejected'].includes(key) ? 502 : 200);
    assert.equal(await response.text(), '');
    const { url, options } = calls.at(-1);
    assert.equal(url, 'https://api.telegram.org/bot' + key + '/sendMessage');
    assert.equal(options.redirect, 'error');
    assert.deepEqual(JSON.parse(options.body), { chat_id: 'synthetic', text });
  }
  assert.equal(calls.length, 4);
});

test('deployment events use the loopback relay without embedded routing data', async () => {
  const { readFile } = await import('node:fs/promises');
  const config = await readFile(new URL('../argocd-notifications-cm.yaml', import.meta.url), 'utf8');
  // Do not include any configuration content in failure messages.
  const urls = config.match(/^\s*url:.*$/gm) ?? [];
  assert.ok(urls.length === 1 && urls[0].trim() === 'url: http://127.0.0.1:18083/notify');
  assert.ok(!/api\.telegram\.org|chat_id|\d{5,}:[\w-]{20,}/i.test(config));
  assert.equal(config.match(/"text":/g)?.length, 2);
});
