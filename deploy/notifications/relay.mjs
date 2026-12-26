import { readFileSync } from 'node:fs';
import { createServer } from 'node:http';

function credentials() {
  const read = key => readFileSync('/run/telegram/' + key, 'utf8').trim();
  const token = read('token');
  const chat = read('chat');
  if (!/^\d+:[\w-]{20,}$/.test(token) || !/^-?\d+$/.test(chat)) throw Error('Invalid configuration');
  return { token, chat };
}

// The notifications engine logs webhook URLs. Keep the provider URL inside this process.
export function relay(load = credentials, send = fetch) {
  return createServer({ requestTimeout: 10000 }, async (req, res) => {
    const end = code => res.writeHead(code, { 'Content-Length': 0 }).end();
    try {
      if (req.method === 'GET' && req.url === '/ready') {
        load();
        return end(200);
      }
      if (req.method !== 'POST' || req.url !== '/notify') return end(404);
      if (req.headers['content-type']?.split(';')[0] !== 'application/json') return end(415);
      let payload;
      try {
        const chunks = [];
        let size = 0;
        for await (const chunk of req) {
          size += chunk.length;
          if (size > 32768) return end(413);
          chunks.push(chunk);
        }
        payload = JSON.parse(Buffer.concat(chunks).toString());
      } catch {
        return end(400);
      }
      if (typeof payload?.text !== 'string' || !payload.text.trim() ||
          payload.text.length > 4096 || Object.keys(payload).length !== 1) return end(400);

      const { token, chat } = load();
      const response = await send('https://api.telegram.org/bot' + token + '/sendMessage', {
        method: 'POST', redirect: 'error', signal: AbortSignal.timeout(8000),
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ chat_id: chat, text: payload.text })
      });
      const ok = response.ok && (await response.json()).ok === true;
      if (!response.ok) await response.body?.cancel();
      return end(ok ? 200 : 502);
    } catch {
      // Network errors can include the full URL. Never return or log their contents.
      return end(502);
    }
  });
}

if (import.meta.main) {
  relay().listen(18083, '127.0.0.1');
}
