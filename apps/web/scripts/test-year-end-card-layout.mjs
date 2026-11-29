/** Captures actual PNG responses from an isolated Web runtime. */
import assert from "node:assert/strict";
import { mkdir, writeFile } from "node:fs/promises";
import { join } from "node:path";
import sharp from "sharp";
import { artwork } from "./recap-artwork-fixtures.mjs";

if (process.argv[2] === "--download-covers") {
  const output = process.argv[3];
  assert.ok(output, "Pass a fixture directory");
  await mkdir(output, { recursive: true });
  for (const [key, url] of Object.entries(artwork)) {
    const result = await fetch(url, { signal: AbortSignal.timeout(15_000) });
    assert.ok(result.ok, `${url} returned ${result.status}`);
    const cover = Buffer.from(await result.arrayBuffer());
    const { format, width, height } = await sharp(cover).metadata();
    assert.equal(format, "jpeg");
    assert.ok(width && height);
    if (key === "book")
      assert.ok(width <= 150, "Use a low-resolution book cover");
    await writeFile(join(output, `${key}.jpg`), cover);
    console.log(`Downloaded ${key} cover at ${width}x${height}`);
  }
  process.exit(0);
}

const base = new URL(process.env.WEB_RUNTIME_URL ?? "http://127.0.0.1:3000");
assert.ok(["localhost", "127.0.0.1", "[::1]"].includes(base.hostname));
const stage = process.env.WEB_RECAP_CAPTURE_STAGE ?? "after";
assert.ok(["before", "after"].includes(stage));
const output = join(
  process.env.WEB_RECAP_QA_OUTPUT ?? "/tmp/ottline-year-end-recap",
  stage,
);
await mkdir(output, { recursive: true });

const titles = {
  ko: [
    "사피엔스",
    "듄: 파트 두",
    "표지 없는 시리즈",
    "여름밤의 책",
    "다시 본 영화",
    "마지막 여섯 번째 작품",
  ],
  en: [
    "Sapiens",
    "Dune: Part Two",
    "A series without a cover",
    "Summer reading",
    "A movie revisited",
    "The sixth title",
  ],
};
const types = ["book", "movie", "series", "book", "movie", "series"];

function cardBody(locale, theme, format, amount) {
  const posterItems = titles[locale].slice(0, amount).map((title, index) => ({
    title,
    titleType: types[index],
    posterUrl: [artwork.book, artwork.movie][index] ?? null,
  }));
  const typeCounts = { movie: 0, series: 0, book: 0 };
  for (const poster of posterItems) typeCounts[poster.titleType]++;
  return {
    cardType: "recap",
    recapKind: "year-end",
    recapKey: "2026-YEAR",
    theme,
    format,
    totalLogs: amount,
    typeCounts,
    posterItems,
  };
}

async function render(locale, body) {
  const response = await fetch(new URL(`/${locale}/og/share-card`, base), {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(20_000),
  });
  assert.equal(response.status, 200);
  assert.equal(response.headers.get("content-type"), "image/png");
  assert.match(response.headers.get("cache-control"), /private, no-store/);
  assert.equal(response.headers.get("set-cookie"), null);
  const bytes = Buffer.from(await response.arrayBuffer());
  const { width, height, format } = await sharp(bytes).metadata();
  assert.deepEqual(
    [width, height, format],
    [1080, body.format === "feed" ? 1350 : 1920, "png"],
  );
  return bytes;
}

async function pixels(bytes) {
  const { data, info } = await sharp(bytes)
    .removeAlpha()
    .raw()
    .toBuffer({ resolveWithObject: true });
  return (x, y) => {
    const start = (y * info.width + x) * info.channels;
    return data.subarray(start, start + info.channels).toString("hex");
  };
}

function ticketTop(sample, height) {
  // This margin sits inside the ticket, outside its writing and perforation.
  let y = height - 80;
  while (y > height / 2 && sample(83, y) === "ffffff") y--;
  return y + 1;
}

async function capture(locale, theme, format, amount) {
  const body = cardBody(locale, theme, format, amount);
  const key = `${locale}-${theme}-${format}-${amount}`;
  const off = await render(locale, body);
  const on = await render(locale, {
    ...body,
    moment: { place: "HOME", occasion: "ALONE" },
  });
  assert.notDeepEqual(off, on, `${key} must render the opted-in moment`);
  await writeFile(join(output, `${key}-off.png`), off);
  await writeFile(join(output, `${key}-on.png`), on);

  if (theme === "film" && format === "story" && amount === 1) {
    const sample = await pixels(off);
    // The cover's cream stock at its center proves the artwork was loaded.
    assert.notEqual(sample(500, 600), "211f1c", "Missing the Sapiens cover");
    if (stage === "after") {
      assert.notEqual(
        sample(410, 660),
        "211f1c",
        "The small book cover should fill more of its frame",
      );
      const red = Number.parseInt(sample(71, 37).slice(0, 2), 16);
      assert.ok(red >= 95, "Horizontal film perforations should be visible");
    }
  }
  if (
    stage === "after" &&
    theme === "film" &&
    format === "story" &&
    amount === 6
  ) {
    const sample = await pixels(off);
    assert.equal(
      sample(620, 900),
      "211f1c",
      "Frame 06A belongs in the left column",
    );
    assert.equal(
      sample(810, 900),
      "090807",
      "Frame 06A stays clear of the right column",
    );
    for (const x of [591, 999]) {
      let perforations = 0;
      let bright = false;
      for (let y = 77; y < 1253; y += 2) {
        const lit = Number.parseInt(sample(x, y).slice(0, 2), 16) >= 95;
        if (lit && !bright) perforations++;
        bright = lit;
      }
      assert.equal(perforations, 12, `Film strip perforations near x=${x}`);
    }
  }
  if (stage === "after" && theme === "postcard") {
    const height = format === "story" ? 1920 : 1350;
    const onTop = ticketTop(await pixels(on), height);
    const offTop = ticketTop(await pixels(off), height);
    assert.ok(offTop - onTop >= 50, "The ticket is shorter with the moment off");
  }

  return `${stage} ${key} off/on`;
}

for (const locale of ["ko", "en"]) {
  for (const theme of ["film", "postcard"]) {
    for (const format of ["story", "feed"]) {
      const cases = await Promise.all(
        [1, 3, 6].map((amount) => capture(locale, theme, format, amount)),
      );
      for (const result of cases) console.log(`PASS ${result}`);
    }
  }
}

const original = cardBody("ko", "postcard", "story", 1);
const standard = await render("ko", original);
const { format: _explicitFormat, ...implicitStory } = original;
assert.deepEqual(await render("ko", implicitStory), standard);
assert.deepEqual(
  await render("ko", {
    ...original,
    note: "PRIVATE_CARD_QA_NOTE",
    noteFillPct: 100,
    pairingCode: "PRIVATE_CARD_QA_CODE",
    profileNickname: "PRIVATE_CARD_QA_PROFILE",
    moment: {},
  }),
  standard,
);
console.log("PASS native request defaults and private fields");
