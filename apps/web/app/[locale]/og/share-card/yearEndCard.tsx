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
  const fontSize = Math.round(width / 9);
  const { image } = item;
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
          width={
            item.titleType === "book" ? Math.min(width, image.width) : width
          }
          height={
            item.titleType === "book" ? Math.min(height, image.height) : height
          }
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
  title,
  width,
  fontSize,
}: {
  title: string;
  width: number;
  fontSize: number;
}) {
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
      {title}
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
        width: vertical ? 30 : "100%",
        height: vertical ? "100%" : 28,
      }}
    >
      {Array.from({ length: count }, (_, i) => (
        <div
          key={i}
          style={{
            width: vertical ? 22 : 29,
            height: vertical ? 28 : 18,
            backgroundColor: "#090807",
            border: "2px solid #3A332B",
            borderRadius: 4,
          }}
        />
      ))}
    </div>
  );
}

function FilmFrames({ items, height }: { items: CardItem[]; height: number }) {
  const [lead, ...rest] = items;
  const single = rest.length === 0;
  const leadWidth = Math.min(
    single ? 740 : 554,
    Math.floor((height - 180) / 1.5),
  );
  const columns = rest.length > 3 ? 2 : 1;
  const rows = Math.ceil(rest.length / columns);
  const smallWidth = Math.min(
    columns === 1 ? 275 : 155,
    Math.floor(((height - 152) / Math.max(1, rows) - 52) / 1.5),
  );
  return (
    <div
      style={{
        display: "flex",
        height,
        flexShrink: 0,
        flexDirection: "column",
        justifyContent: "space-between",
        padding: "23px 57px",
        backgroundColor: DARK,
        color: CREAM,
      }}
    >
      <Sprockets />
      <div
        style={{
          display: "flex",
          flex: 1,
          minHeight: 0,
          justifyContent: "center",
          alignItems: "center",
          gap: single ? 28 : 24,
          margin: "16px 0",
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
          <FrameTitle title={lead.title} width={leadWidth} fontSize={35} />
        </div>
        {!single && (
          <div
            style={{
              display: "flex",
              width: (smallWidth + 14) * columns,
              flexWrap: "wrap",
              alignItems: "center",
              alignContent: "center",
              justifyContent: "center",
              gap: 13,
            }}
          >
            {rest.map((item, index) => (
              <div
                key={index}
                style={{
                  display: "flex",
                  width: smallWidth,
                  flexDirection: "column",
                  gap: 4,
                }}
              >
                <Cover item={item} width={smallWidth} film />
                <FrameTitle
                  title={item.title}
                  width={smallWidth}
                  fontSize={17}
                />
                <span
                  style={{ color: AMBER, fontSize: 14, letterSpacing: 2 }}
                >{`0${index + 2}A`}</span>
              </div>
            ))}
          </div>
        )}
        <Sprockets vertical count={12} />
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
  const outerWidth = tileWidth + 30;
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
              border: "1px solid #ECEBE9",
              transform: `rotate(${angle}deg)`,
            }}
          >
            <Cover item={item} width={tileWidth} />
            <FrameTitle
              title={item.title}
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
  const ticketHeight = feed ? 334 : 430;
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
