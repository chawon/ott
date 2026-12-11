import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { stripTypeScriptTypes } from "node:module";
import test from "node:test";
import { SourceTextModule } from "node:vm";

function typescript(file) {
  return new SourceTextModule(
    stripTypeScriptTypes(readFileSync(new URL(file, import.meta.url), "utf8")),
  );
}

const utils = typescript("./utils.ts");
const csv = typescript("./export.ts");
await csv.link((specifier) => {
  assert.equal(specifier, "./utils");
  return utils;
});
await csv.evaluate();
const { ratingDisplay } = utils.namespace;
const { buildExportRows, rowsToCsv } = csv.namespace;

const samples = [
  [5, 5], [4.5, 5], [4.49, 3], [4, 3], [3, 3],
  [2.99, 1], [2.5, 1], [1.5, 1], [0.5, 1],
  [null, null], [0, null], [5.01, null], [NaN, null], [Infinity, null],
];
const timestamp = new Date(2026, 11, 9, 12).toISOString();
const movie = { id: "film", name: "Fixture movie", type: "movie" };
const book = { id: "book", name: "Fixture book", type: "book" };
function record(title, rating, fields = {}) {
  return { id: title.id, title, rating, status: "DONE", watchedAt: timestamp, ...fields };
}

test("applies the exact display boundaries and keeps invalid values unselected", () => {
  for (const [raw, feeling] of samples) {
    for (const type of ["movie", "series", "book"]) {
      assert.equal(ratingDisplay(raw, type)?.value ?? null, feeling, `${type} ${raw}`);
    }
  }
});

for (const [locale, header, movieFeelings, bookFeelings] of [
  ["ko", "날짜,구분,제목,상태,평점,장소,누구와,플랫폼,메모,느낌", { 5: "최고예요", 3: "볼만해요", 1: "아쉬워요" }, { 5: "인생책", 3: "무난해요", 1: "아쉬워요" }],
  ["en", "Date,Category,Title,Status,Rating,Place,Occasion,Platform,Note,Feeling", { 5: "Excellent", 3: "Worth watching", 1: "Disappointing" }, { 5: "Life-changing", 3: "Not bad", 1: "Disappointing" }],
]) {
  const messages = JSON.parse(readFileSync(new URL(`../messages/${locale}.json`, import.meta.url), "utf8"));
  const translate = (section) => (key) => key.split(".").reduce((value, part) => value[part], messages[section]);
  const exportCsv = (records) => rowsToCsv(
    buildExportRows(records, translate("Status"), translate("Common"), translate("QuickLogCard")),
    translate("CSV"),
  );

  test(`${locale} CSV preserves A–I and raw numeric E, with localized feeling at J`, () => {
    for (const [title, labels] of [[movie, movieFeelings], [book, bookFeelings]]) {
      const lines = exportCsv(samples.map(([raw]) => record(title, raw))).split("\r\n");
      assert.equal(lines.shift(), header);
      for (const [[raw, feeling], line] of samples.map((value, index) => [value, lines[index]])) {
        const cells = line.split(",");
        assert.equal(cells.length, 10);
        assert.equal(cells[0], "2026-12-09");
        assert.equal(cells[4], feeling === null ? "" : String(raw));
        assert.equal(cells[9], labels[feeling] ?? "");
      }
    }
  });

  test(`${locale} CSV escapes formula-leading strings and RFC 4180 quotes`, () => {
    const risky = { ...movie, name: "+Fixture" };
    const csv = exportCsv([
      record(risky, 4.5, { ott: "@Platform", note: '=SUM(1,2) "quote"' }),
      record(movie, null, { ott: "-Platform", note: "\tcell" }),
      record(movie, 3, { note: "\rcell" }),
    ]);
    assert.ok(csv.includes(",'+Fixture,"));
    assert.ok(csv.includes(",4.5,,,\'@Platform,\"'=SUM(1,2) \"\"quote\"\"\","));
    assert.ok(csv.includes(",,,,'-Platform,\"'\tcell\","));
    assert.ok(csv.includes(",\"'\rcell\","));
  });
}
