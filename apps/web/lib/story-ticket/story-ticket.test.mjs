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

test("direct and Kakao thumbnail covers project the same verified Daum original", () => {
  const original =
    "https://t1.daumcdn.net/lbook/image/532683?timestamp=20261107110839";
  const thumbnail = (source) =>
    `https://search1.kakaocdn.net/thumb/R120x174.q85/?${new URLSearchParams({ fname: source })}`;

  assert.equal(model.ticketCover(original), original);
  assert.equal(
    model.ticketCover(thumbnail(original.replace("https:", "http:"))),
    original,
  );
  assert.equal(
    model.ticketCover(`${original}&extra=ignored#fragment`),
    original,
  );
  for (const source of [
    thumbnail("https://example.org/lbook/image/532683"),
    "https://t1.daumcdn.net/other/532683",
    "https://t1.daumcdn.net.example.org/lbook/image/532683",
  ]) {
    assert.equal(model.ticketCover(source), undefined);
  }
});

test("canonicalizes the other cover formats allowed by the ticket API", () => {
  assert.equal(
    model.ticketCover("https://image.tmdb.org/t/p/w342/film.jpg?extra=ignored"),
    "https://image.tmdb.org/t/p/w342/film.jpg",
  );
  assert.equal(
    model.ticketCover(
      "https://bookthumb-phinf.pstatic.net/cover/book.jpg?type=w120",
    ),
    "https://bookthumb-phinf.pstatic.net/cover/book.jpg",
  );
  assert.equal(
    model.ticketCover(
      "https://books.google.com/books/content?id=book_1&zoom=4",
    ),
    "https://books.google.com/books/content?id=book_1&printsec=frontcover&img=1&zoom=1",
  );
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

test("local ticket drafts use the same bounded catalog key without Web Crypto", async (t) => {
  const title = {
    name: "인셉션 ".repeat(60).trim(),
    type: "movie",
    year: 2010,
  };
  const draft = await model.ticketDraft(title);
  assert.equal(draft.provider, "LOCAL");
  assert.match(draft.providerId, /^story-[A-Za-z0-9_-]{43}$/);
  assert.ok(draft.providerId.length <= 64, "titles.provider_id is varchar(64)");

  t.mock.getter(globalThis, "crypto", () => undefined);
  const withoutWebCrypto = await model.ticketDraft({ ...title });
  assert.equal(withoutWebCrypto.providerId, draft.providerId);
  assert.notEqual(
    (await model.ticketDraft({ ...title, year: 2011 })).providerId,
    draft.providerId,
  );
});

test("ticket drafts preserve public provider identifiers and ISBN keys", async () => {
  const film = await model.ticketDraft({
    name: "Inception",
    type: "movie",
    provider: "TMDB",
    providerId: "27205",
  });
  assert.deepEqual([film.provider, film.providerId], ["TMDB", "27205"]);

  const book = {
    name: "Synthetic book",
    type: "book",
    isbn13: "9788936434120",
  };
  const publicDraft = await model.ticketDraft({
    ...book,
    provider: "GOOGLE_BOOKS",
    providerId: "book-volume",
  });
  assert.deepEqual(
    [publicDraft.provider, publicDraft.providerId, publicDraft.isbn13],
    ["GOOGLE_BOOKS", "book-volume", book.isbn13],
  );
  const localDraft = await model.ticketDraft(book);
  assert.deepEqual(
    [localDraft.provider, localDraft.providerId, localDraft.isbn13],
    ["LOCAL", `story-${book.isbn13}`, book.isbn13],
  );
});
