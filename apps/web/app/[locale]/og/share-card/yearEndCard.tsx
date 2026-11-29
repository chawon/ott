/** biome-ignore-all lint/performance/noImgElement: ImageResponse renders standard image elements. */
/** biome-ignore-all lint/suspicious/noArrayIndexKey: Keys describe fixed positions in the generated bitmap. */
import fs from "node:fs/promises";
import path from "node:path";
import { ImageResponse } from "next/og";
import { getTranslations } from "next-intl/server";
import sharp from "sharp";
import { z } from "zod";
import type { Occasion, Place } from "@/lib/types";
import { OCCASION_LABELS, PLACE_LABELS } from "@/lib/utils";
import { RECAP_MEDIA, YEAR_END_RECAP_KEY } from "@/lib/yearEndRecap";
import {
  yearEndCoverUrl,
  type YearEndShareCardPayload,
} from "@/lib/yearEndShare";

const count = z.number().int().nonnegative();

export const yearEndShareCard = z
  .object({
    cardType: z.literal("recap"),
    recapKind: z.literal("year-end"),
    recapKey: z.literal(YEAR_END_RECAP_KEY),
    theme: z.enum(["film", "postcard"]),
    format: z.enum(["story", "feed"]).optional(),
    totalLogs: count.positive(),
    typeCounts: z.object({ movie: count, series: count, book: count }),
    posterItems: z
      .array(
        z.object({
          title: z.string().trim().min(1).max(240),
          titleType: z.enum(RECAP_MEDIA),
          posterUrl: z.string().max(2048).nullish(),
        }),
      )
      .min(1)
      .max(6),
    moment: z
      .object({
        place: z.enum(Object.keys(PLACE_LABELS) as Place[]).optional(),
        occasion: z.enum(Object.keys(OCCASION_LABELS) as Occasion[]).optional(),
      })
      .optional(),
  })
  .refine(
    ({ totalLogs, typeCounts, posterItems }) =>
      RECAP_MEDIA.reduce((total, type) => total + typeCounts[type], 0) ===
        totalLogs && posterItems.length <= totalLogs,
  );

type CardItem = YearEndShareCardPayload["posterItems"][number] & {
  image: { src: string; width: number; height: number } | null;
};
const CREAM = "#F8F6F2";
const NAVY = "#1E4D8C";
const AMBER = "#FF9933";
const PAPER = "#F3EEE4";
const DARK = "#12100E";
const FILM_STRIP = "#090807";
const FILM_TRACK_WIDTH = 28;
const SPROCKET_BAR_HEIGHT = 28;
const FILM_PADDING_X = 57;
const FILM_PADDING_Y = 23;
const FILM_STAGE_MARGIN = 16;
const FILM_STAGE_GAP = 24;
const STRIP_PADDING = 10;
const STRIP_TRACK_GAP = 8;
const STRIP_FRAME_GAP = 12;
const STRIP_CAPTION_HEIGHT = 36;
const BOOK_COVER_MAX_SCALE = 2.5;
const MAX_COVER_BYTES = 6 * 1024 * 1024;

async function loadCover(source: string | null | undefined) {
  const url = yearEndCoverUrl(source);
  if (!url) return null;
  try {
    const response = await fetch(url, {
      redirect: "error",
      signal: AbortSignal.timeout(4_000),
      cache: "no-store",
    });
    if (
      !response.ok ||
      !response.body ||
      !response.headers.get("content-type")?.startsWith("image/") ||
      Number(response.headers.get("content-length")) > MAX_COVER_BYTES
    ) {
      await response.body?.cancel();
      return null;
    }
    const reader = response.body.getReader();
    const chunks: Uint8Array[] = [];
    let size = 0;
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > MAX_COVER_BYTES) {
        await reader.cancel();
        return null;
      }
      chunks.push(value);
    }
    const { data, info } = await sharp(Buffer.concat(chunks), {
      limitInputPixels: 20_000_000,
    })
      .rotate()
      .resize({
        width: 780,
        height: 1170,
        fit: "inside",
        withoutEnlargement: true,
      })
      .png()
      .toBuffer({ resolveWithObject: true });
    return {
      src: `data:image/png;base64,${data.toString("base64")}`,
      width: info.width,
      height: info.height,
    };
  } catch {
    return null;
  }
}

function Cover({
  item,
  width,
  film,
}: {
  item: CardItem;
  width: number;
  film?: boolean;
}) {
  const height = Math.round(width * 1.5);
  const fontSize = Math.max(20, Math.round(width / 9));
  const { image } = item;
  const scale = image
    ? Math.min(
        width / image.width,
        height / image.height,
        item.titleType === "book" ? BOOK_COVER_MAX_SCALE : Infinity,
      )
    : 1;
  return (
    <div
      style={{
        display: "flex",
        width,
        height,
        flexShrink: 0,
        alignItems: "center",
        justifyContent: "center",
        backgroundColor: film ? "#211F1C" : CREAM,
        color: film ? CREAM : NAVY,
        overflow: "hidden",
      }}
    >
      {image ? (
        <img
          src={image.src}
          alt=""
          width={Math.max(1, Math.round(image.width * scale))}
          height={Math.max(1, Math.round(image.height * scale))}
          style={{ objectFit: "contain" }}
        />
      ) : (
        <div
          style={{
            display: "flex",
            width: "84%",
            height: "84%",
            alignItems: "center",
            justifyContent: "center",
            border: `2px solid ${film ? "#3A332B" : "#ECEBE9"}`,
            padding: Math.round(width / 16),
            textAlign: "center",
          }}
        >
          <span
            style={{
              fontSize,
              fontWeight: 700,
              lineHeight: 1.22,
              lineClamp: 4,
              wordBreak: "break-word",
            }}
          >
            {item.title}
          </span>
        </div>
      )}
    </div>
  );
}

function FrameTitle({
  item,
  width,
  fontSize,
}: {
  item: CardItem;
  width: number;
  fontSize: number;
}) {
  if (!item.image) return null;
  return (
    <span
      style={{
        width,
        fontSize,
        overflow: "hidden",
        textOverflow: "ellipsis",
        whiteSpace: "nowrap",
      }}
    >
      {item.title}
    </span>
  );
}

function Sprockets({
  vertical = false,
  count = 17,
}: {
  vertical?: boolean;
  count?: number;
}) {
  return (
    <div
      style={{
        display: "flex",
        flexDirection: vertical ? "column" : "row",
        justifyContent: "space-between",
        alignItems: "center",
        width: vertical ? FILM_TRACK_WIDTH : "100%",
        height: vertical ? "100%" : SPROCKET_BAR_HEIGHT,
        flexShrink: 0,
      }}
    >
      {Array.from({ length: count }, (_, i) => (
        <div
          key={i}
          style={{
            width: vertical ? 22 : 29,
            height: vertical ? 28 : 18,
            backgroundColor: "rgba(248, 246, 242, 0.40)",
            border: "1px solid rgba(248, 246, 242, 0.20)",
            borderRadius: 4,
          }}
        />
      ))}
    </div>
  );
}

function FilmStrip({
  items,
  columns,
  tileWidth,
  width,
}: {
  items: CardItem[];
  columns: number;
  tileWidth: number;
  width: number;
}) {
  const rows = Math.ceil(items.length / columns);
  return (
    <div
      style={{
        display: "flex",
        flexShrink: 0,
        width,
        height: "100%",
        padding: STRIP_PADDING,
        alignItems: "center",
        gap: STRIP_TRACK_GAP,
        backgroundColor: FILM_STRIP,
      }}
    >
      <Sprockets vertical count={12} />
      <div
        style={{
          display: "flex",
          flexDirection: "column",
          gap: STRIP_FRAME_GAP,
        }}
      >
        {Array.from({ length: rows }, (_, row) => (
          <div key={row} style={{ display: "flex", gap: STRIP_FRAME_GAP }}>
            {items
              .slice(row * columns, (row + 1) * columns)
              .map((item, column) => (
                <div
                  key={column}
                  style={{
                    display: "flex",
                    flexDirection: "column",
                    width: tileWidth,
                    flexShrink: 0,
                  }}
                >
                  <Cover item={item} width={tileWidth} film />
                  <div
                    style={{
                      display: "flex",
                      height: STRIP_CAPTION_HEIGHT,
                      alignItems: "center",
                      gap: 8,
                    }}
                  >
                    <span
                      style={{
                        width: 46,
                        flexShrink: 0,
                        color: AMBER,
                        fontSize: 22,
                        fontWeight: 700,
                        letterSpacing: 1.1,
                      }}
                    >
                      {`0${row * columns + column + 2}A`}
                    </span>
                    <FrameTitle
                      item={item}
                      width={tileWidth - 54}
                      fontSize={20}
                    />
                  </div>
                </div>
              ))}
          </div>
        ))}
      </div>
      <Sprockets vertical count={12} />
    </div>
  );
}

function FilmFrames({ items, height }: { items: CardItem[]; height: number }) {
  const [lead, ...rest] = items;
  const single = rest.length === 0;
  const columns = rest.length > 3 ? 2 : 1;
  const rows = Math.max(1, Math.ceil(rest.length / columns));
  const stageHeight =
    height - 2 * (FILM_PADDING_Y + FILM_STAGE_MARGIN + SPROCKET_BAR_HEIGHT);
  const tileWidth = Math.min(
    columns === 1 ? 265 : 176,
    Math.floor(
      ((stageHeight - 2 * STRIP_PADDING - (rows - 1) * STRIP_FRAME_GAP) / rows -
        STRIP_CAPTION_HEIGHT) /
        1.5,
    ),
  );
  const stripWidth = single
    ? 0
    : columns * tileWidth +
      (columns - 1) * STRIP_FRAME_GAP +
      2 * (FILM_TRACK_WIDTH + STRIP_TRACK_GAP + STRIP_PADDING);
  const leadWidth = Math.min(
    single ? 740 : 554,
    Math.floor((height - 180) / 1.5),
    1080 - 2 * FILM_PADDING_X - stripWidth - FILM_STAGE_GAP,
  );
  return (
    <div
      style={{
        display: "flex",
        height,
        flexShrink: 0,
        flexDirection: "column",
        justifyContent: "space-between",
        padding: `${FILM_PADDING_Y}px ${FILM_PADDING_X}px`,
        backgroundColor: DARK,
        color: CREAM,
      }}
    >
      <Sprockets />
      <div
        style={{
          display: "flex",
          height: stageHeight,
          flexShrink: 0,
          justifyContent: "center",
          alignItems: "center",
          gap: single ? 28 : FILM_STAGE_GAP,
          margin: `${FILM_STAGE_MARGIN}px 0`,
        }}
      >
        {single && <Sprockets vertical count={12} />}
        <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
          <span
            style={{
              color: AMBER,
              fontSize: 21,
              fontWeight: 700,
              letterSpacing: 3,
            }}
          >
            {single ? "▶ OTTLINE 400  ·  FRAME 01A" : "▶ SCENE 01  ·  2026"}
          </span>
          <Cover item={lead} width={leadWidth} film />
          <FrameTitle item={lead} width={leadWidth} fontSize={35} />
        </div>
        {single ? (
          <Sprockets vertical count={12} />
        ) : (
          <FilmStrip
            items={rest}
            columns={columns}
            tileWidth={tileWidth}
            width={stripWidth}
          />
        )}
      </div>
      <Sprockets />
    </div>
  );
}

const POSTCARD_ANGLES = [-3.5, 2.2, -2.8, 2.8, -2.2, 3.2];

function Postcards({ items, height }: { items: CardItem[]; height: number }) {
  const count = items.length;
  const columns = count >= 5 ? 3 : count === 1 ? 1 : 2;
  const rows = Math.ceil(count / columns);
  const tileWidth = Math.floor(
    Math.min(
      count === 1 ? 710 : count === 2 ? 393 : columns === 2 ? 372 : 271,
      ((height - (rows - 1) * 36) / rows - 88) / 1.5,
    ),
  );
  const outerWidth = tileWidth + 32;
  const tileHeight = Math.round(tileWidth * 1.5) + (count === 1 ? 85 : 71);
  const rowGap = 36;
  const columnGap = 35;
  const groupHeight = rows * tileHeight + (rows - 1) * rowGap;
  return (
    <div
      style={{
        display: "flex",
        position: "relative",
        width: 1080,
        height,
        flexShrink: 0,
      }}
    >
      {items.map((item, index) => {
        const row = Math.floor(index / columns);
        const column = index % columns;
        const inRow = Math.min(columns, count - row * columns);
        const rowWidth = inRow * outerWidth + (inRow - 1) * columnGap;
        const angle = count === 1 ? -2 : POSTCARD_ANGLES[index];
        const shift =
          count === 2 ? (column === 0 ? -60 : 60) : column % 2 ? 8 : -8;
        return (
          <div
            key={index}
            style={{
              display: "flex",
              position: "absolute",
              left: Math.round(
                (1080 - rowWidth) / 2 + column * (outerWidth + columnGap),
              ),
              top: Math.round(
                (height - groupHeight) / 2 +
                  row * (tileHeight + rowGap) +
                  shift,
              ),
              flexDirection: "column",
              alignItems: "center",
              gap: 11,
              width: outerWidth,
              height: tileHeight,
              padding: "14px 15px 18px",
              backgroundColor: "#FFFFFF",
              border: "1px solid #DFD8CB",
              boxShadow: "0 8px 18px rgba(74, 58, 39, 0.14)",
              transform: `rotate(${angle}deg)`,
            }}
          >
            <Cover item={item} width={tileWidth} />
            <FrameTitle
              item={item}
              width={tileWidth}
              fontSize={count === 1 ? 34 : 21}
            />
          </div>
        );
      })}
    </div>
  );
}

export async function renderYearEndShareCard(
  body: YearEndShareCardPayload,
  locale: "ko" | "en",
  fonts: NonNullable<ConstructorParameters<typeof ImageResponse>[1]>["fonts"],
) {
  const [t, common, quick, logo, items] = await Promise.all([
    getTranslations({ locale, namespace: "YearEndRecap" }),
    getTranslations({ locale, namespace: "Common" }),
    getTranslations({ locale, namespace: "QuickLogCard" }),
    fs.readFile(path.join(process.cwd(), "public/brand/v2/lockup.svg")),
    Promise.all(
      body.posterItems.map(async (item) => ({
        ...item,
        image: await loadCover(item.posterUrl),
      })),
    ),
  ]);
  const brand = `data:image/svg+xml;base64,${logo.toString("base64")}`;
  const film = body.theme === "film";
  const feed = body.format === "feed";
  const height = feed ? 1350 : 1920;
  const filmHeight = feed ? 928 : 1330;
  const postcardHeader = feed ? 120 : 167;
  const signature = locale === "ko" ? "오티티라인" : "2026 RECAP";
  const labels = {
    movie: quick("typeMovie"),
    series: quick("typeSeriesModern"),
    book: quick("typeBook"),
  };
  const mediaLine = RECAP_MEDIA.filter((type) => body.typeCounts[type] > 0)
    .map((type) => `${labels[type]} ${body.typeCounts[type]}`)
    .join("  ·  ");
  const { place, occasion } = body.moment ?? {};
  const moments = [
    place ? common(`placeLabels.${place}`) : "",
    occasion ? common(`occasionLabels.${occasion}`) : "",
  ]
    .filter(Boolean)
    .join("  ·  ");
  const ticketHeight = feed ? (moments ? 334 : 280) : moments ? 430 : 342;
  return new ImageResponse(
    <div
      style={{
        width: "100%",
        height: "100%",
        display: "flex",
        flexDirection: "column",
        fontFamily: "NanumSquare, sans-serif",
        backgroundColor: film ? CREAM : PAPER,
        color: "#0F0F0F",
      }}
    >
      {film ? (
        <FilmFrames items={items} height={filmHeight} />
      ) : (
        <div
          style={{
            display: "flex",
            flexDirection: "column",
            height: height - ticketHeight,
            flexShrink: 0,
          }}
        >
          <div
            style={{
              display: "flex",
              height: postcardHeader,
              flexShrink: 0,
              padding: "31px 70px 0",
              alignItems: "center",
            }}
          >
            <img src={brand} alt="" width={276} height={97} />
          </div>
          <Postcards
            items={items}
            height={height - postcardHeader - ticketHeight}
          />
        </div>
      )}
      <div
        style={{
          display: "flex",
          flex: 1,
          flexDirection: "column",
          justifyContent: "space-between",
          margin: film ? "0" : "0 59px 49px",
          padding: film ? "38px 62px" : "30px 45px 28px",
          backgroundColor: film ? CREAM : "#FFFFFF",
          position: "relative",
          borderRadius: film ? 0 : 12,
        }}
      >
        {!film &&
          [-18, 944].map((left) => (
            <div
              key={left}
              style={{
                position: "absolute",
                left,
                bottom: 59,
                width: 36,
                height: 36,
                borderRadius: 18,
                backgroundColor: PAPER,
              }}
            />
          ))}
        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 20,
          }}
        >
          {film ? (
            <img src={brand} alt="" width={246} height={86} />
          ) : (
            <span style={{ fontSize: 49, color: NAVY, fontWeight: 700 }}>
              {t("ticketTitle")}
            </span>
          )}
          <span
            style={{
              display: "flex",
              padding: "11px 19px",
              borderRadius: 8,
              backgroundColor: AMBER,
              fontSize: 27,
              fontWeight: 700,
            }}
          >
            {t("count", { count: body.totalLogs })}
          </span>
        </div>
        <div
          style={{
            display: "flex",
            flexDirection: "column",
            gap: feed ? 12 : 17,
          }}
        >
          {film && (
            <span style={{ fontSize: feed ? 64 : 84, fontWeight: 700 }}>
              {t("filmTitle")}
            </span>
          )}
          <span style={{ fontSize: 32, color: NAVY, fontWeight: 700 }}>
            {mediaLine}
          </span>
          {moments && (
            <span style={{ fontSize: 29, color: "#4A4A4A" }}>{moments}</span>
          )}
        </div>
        <div
          style={{
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
            paddingTop: 17,
            borderTop: `2px ${film ? "solid" : "dashed"} #4A4A4A`,
            color: NAVY,
          }}
        >
          {film ? (
            <span style={{ fontSize: 23, color: "#4A4A4A" }}>2026</span>
          ) : (
            <span
              style={{ fontSize: 23, color: "#4A4A4A", letterSpacing: 2 }}
            >{`NO. ${String(body.totalLogs).padStart(2, "0")}`}</span>
          )}
          <span style={{ fontSize: 26, fontWeight: 700, letterSpacing: 2 }}>
            {signature}
          </span>
        </div>
      </div>
    </div>,
    {
      width: 1080,
      height,
      fonts,
      headers: { "Cache-Control": "private, no-store" },
    },
  );
}
