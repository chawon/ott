import assert from "node:assert/strict";
import test from "node:test";
import { fileURLToPath } from "node:url";
import { build } from "esbuild";
import { normalizeStoryTicketPath } from "./path.mjs";

const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./model.ts", import.meta.url))],
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const model = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].contents).toString("base64")}`
);
const code = "A".repeat(43);

test("accepts API snapshots that omit unselected fields and an unavailable cover", () => {
  const ticket = model.issuedTicket.parse({
    code,
    ticket: {
      title: { name: "Synthetic book", type: "book" },
      status: "IN_PROGRESS",
      watchedOn: "2026-12-14",
    },
  });
  assert.equal(ticket.ticket.personaKey, undefined);
  assert.equal(ticket.ticket.title.provider, undefined);
  assert.equal(ticket.ticket.title.posterUrl, undefined);
  assert.equal(ticket.ticket.watchedOn, "2026-12-14");
});

test("the preview projection drops optional personal data and catalog identifiers", () => {
  const preview = model.publicTicketPreview.parse({
    title: {
      name: "Synthetic film",
      type: "movie",
      provider: "TMDB",
      providerId: "123",
    },
    status: "DONE",
    ott: "Netflix",
    rating: 5,
    note: "private memo",
    nickname: "private name",
    place: "HOME",
    occasion: "FAMILY",
  });
  assert.deepEqual(preview, {
    title: { name: "Synthetic film", type: "movie" },
    status: "DONE",
    ott: "Netflix",
  });
});

test("only known local and English ticket paths keep a masked landing path", () => {
  assert.equal(normalizeStoryTicketPath(`/t/${code}`), "/t/[ticket]");
  assert.equal(
    normalizeStoryTicketPath(`/ko/t/${code}/preview`),
    "/t/[ticket]",
  );
  assert.equal(normalizeStoryTicketPath(`/en/t/${code}`), "/en/t/[ticket]");
  assert.equal(normalizeStoryTicketPath("/en/timeline"), "/en/timeline");
});
