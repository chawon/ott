import { readFile } from "node:fs/promises";
import path from "node:path";
import { ImageResponse } from "next/og";
import {
  fetchTicketPreview,
  ticketPrivateHeaders,
} from "@/lib/story-ticket/backend";
import { storyTicketCopy } from "@/lib/story-ticket/copy";
import { publicPlatformLabel } from "@/lib/story-ticket/links";
import type { TicketLocale } from "./model";

const size = { width: 1200, height: 630 };

async function artwork(url?: string) {
  if (!url) return null;
  try {
    const response = await fetch(url, {
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(3500),
    });
    const kind = response.headers.get("content-type")?.split(";")[0];
    if (!response.ok || !kind || !/^image\/(jpeg|png|webp)$/.test(kind))
      return null;
    const maxImageSize = 3_000_000;
    if (
      !response.body ||
      Number(response.headers.get("content-length")) > maxImageSize
    )
      return null;
    const reader = response.body.getReader();
    const parts: Uint8Array[] = [];
    let length = 0;
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      length += value.byteLength;
      if (length > maxImageSize) {
        await reader.cancel();
        return null;
      }
      parts.push(value);
    }
    return `data:${kind};base64,${Buffer.concat(parts).toString("base64")}`;
  } catch {
    return null;
  }
}

export async function storyTicketImage(
  { params }: { params: Promise<{ code: string }> },
  locale: TicketLocale,
) {
  const { code } = await params;
  const preview = await fetchTicketPreview(code);
  if (preview.kind !== "open") {
    return new Response(null, {
      status: preview.kind === "closed" ? preview.status : 503,
      headers: ticketPrivateHeaders,
    });
  }
  const copy = storyTicketCopy[locale];
  const { ticket } = preview;
  const { title } = ticket;
  const [cover, font, mark] = await Promise.all([
    artwork(title.posterUrl),
    readFile(path.join(process.cwd(), "public/fonts/NanumSquareB.ttf")),
    readFile(path.join(process.cwd(), "public/brand/v2/app-icon-64.png")),
  ]);
  const book = title.type === "book";
  const done = ticket.status === "DONE";
  const status =
    locale === "ko"
      ? book
        ? done
          ? "읽었어요"
          : "읽는 중"
        : done
          ? "봤어요"
          : "보는 중"
      : book
        ? done
          ? "Read"
          : "Reading"
        : done
          ? "Watched"
          : "Watching";
  const label = [
    copy[title.type],
    title.year,
    publicPlatformLabel(ticket, locale),
  ]
    .filter(Boolean)
    .join(" · ");
  const shortTitle = Array.from(title.name).slice(0, 90).join("");
  const compact = shortTitle.length > 44;

  return new ImageResponse(
    <div
      style={{
        width: "100%",
        height: "100%",
        display: "flex",
        padding: 54,
        background: "#e8dfd2",
        color: "#281f18",
        fontFamily: "Nanum",
      }}
    >
      <div
        style={{
          display: "flex",
          width: "100%",
          flexDirection: "column",
          borderRadius: 18,
          background: "#f8f6f2",
          border: "2px solid #cbb9a5",
        }}
      >
        <div
          style={{
            display: "flex",
            flex: 1,
            alignItems: "center",
            padding: "34px 44px",
            gap: 44,
          }}
        >
          <div
            style={{
              display: "flex",
              width: 206,
              height: 310,
              alignItems: "center",
              justifyContent: "center",
              flexShrink: 0,
              borderRadius: 8,
              overflow: "hidden",
              background: "#e7ded1",
              color: "#6a5645",
              fontSize: 26,
            }}
          >
            {cover ? (
              // biome-ignore lint/performance/noImgElement: ImageResponse renders the in-memory artwork directly.
              <img
                src={cover}
                alt=""
                width={206}
                height={310}
                style={{ objectFit: "contain" }}
              />
            ) : (
              copy[title.type]
            )}
          </div>
          <div
            style={{
              display: "flex",
              width: 660,
              height: 310,
              flexDirection: "column",
              justifyContent: "center",
              alignItems: "flex-start",
              gap: 15,
            }}
          >
            <div style={{ display: "flex", fontSize: 26, color: "#694f3c" }}>
              {copy.title} · {label}
            </div>
            <div
              style={{
                display: "flex",
                fontSize: compact ? 43 : 60,
                lineHeight: 1.14,
                maxHeight: 164,
                overflow: "hidden",
                wordBreak: "break-word",
              }}
            >
              {shortTitle}
            </div>
            <div
              style={{
                display: "flex",
                fontSize: 26,
                borderRadius: 8,
                border: "2px solid #9e8068",
                padding: "6px 14px",
                color: "#6d513e",
              }}
            >
              {status}
            </div>
          </div>
        </div>
        <div
          style={{
            display: "flex",
            height: 98,
            borderTop: "2px dashed #bba792",
            alignItems: "center",
            paddingInline: 44,
            gap: 16,
            fontSize: 28,
          }}
        >
          {/* biome-ignore lint/performance/noImgElement: ImageResponse renders the in-memory brand mark directly. */}
          <img
            src={`data:image/png;base64,${mark.toString("base64")}`}
            alt=""
            width={48}
            height={48}
          />
          {locale === "ko" ? "ottline · 오티티라인" : "ottline"}
        </div>
      </div>
    </div>,
    {
      ...size,
      fonts: [{ name: "Nanum", data: font }],
      headers: ticketPrivateHeaders,
    },
  );
}
