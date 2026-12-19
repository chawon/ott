"use client";

import { ArrowRight, MessageCircle } from "lucide-react";
import { useTranslations } from "next-intl";
import { type ComponentProps, useEffect, useState } from "react";
import FirstLogActivationPanel from "@/components/FirstLogActivationPanel";
import { Link } from "@/i18n/routing";
import { api } from "@/lib/api";
import { trackTogetherOpen } from "@/lib/homeLinkAnalytics";
import { readRecordState } from "@/lib/recordState";
import { selectPopularTitleFillers } from "@/lib/titleFallback";
import type { DiscussionListItem, TitleSearchItem } from "@/lib/types";
import styles from "./timeline.module.css";

const ACTIVATION_LIMIT = 6;

type ActivationProps = Omit<
  ComponentProps<typeof FirstLogActivationPanel>,
  | "recentVideoItems"
  | "popularVideoItems"
  | "recentBooks"
  | "popularBooks"
  | "loading"
>;

type Latest = {
  preview: Pick<DiscussionListItem, "id" | "titleName" | "commentCount">[];
  videos: DiscussionListItem[];
  books: DiscussionListItem[];
};

export default function EmptyHomeStories({
  activation,
}: {
  activation: ActivationProps | null;
}) {
  const t = useTranslations("HomePage");
  const [latest, setLatest] = useState<Latest | null>(null);
  const [popular, setPopular] = useState<TitleSearchItem[] | null>(null);
  const wantsActivation = activation !== null;
  const showBooks = activation?.contentType === "book";
  const [books, setBooks] = useState<TitleSearchItem[] | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    async function load() {
      try {
        if ((await readRecordState()) !== "empty" || signal.aborted) return;
        const items = await api<DiscussionListItem[]>(
          `/discussions/latest?limit=${ACTIVATION_LIMIT}&days=14`,
          { signal },
        );
        if (signal.aborted) return;
        setLatest({
          preview: items.slice(0, 4).map(({ id, titleName, commentCount }) => ({
            id,
            titleName,
            commentCount,
          })),
          books: items.filter(
            (item) =>
              item.titleType === "book" && item.titleId && item.posterUrl,
          ),
          videos: items.filter(
            (item) => item.titleType === "movie" || item.titleType === "series",
          ),
        });
      } catch {
        if (!signal.aborted) setLatest({ preview: [], videos: [], books: [] });
      }
    }
    void load();
    return () => controller.abort();
  }, []);

  useEffect(() => {
    if (!wantsActivation || !latest || latest.videos.length >= ACTIVATION_LIMIT)
      return;
    const controller = new AbortController();
    const { signal } = controller;
    const videos = latest.videos;
    async function load() {
      try {
        if ((await readRecordState()) !== "empty" || signal.aborted) return;
        const items = await api<TitleSearchItem[]>(
          `/titles/popular?limit=${ACTIVATION_LIMIT * 2}&includeLatestSeason=true`,
          { signal },
        );
        if (!signal.aborted)
          setPopular(
            selectPopularTitleFillers(
              videos,
              items.filter(
                (item) => item.type === "movie" || item.type === "series",
              ),
              ACTIVATION_LIMIT - videos.length,
            ),
          );
      } catch {
        if (!signal.aborted) setPopular([]);
      }
    }
    void load();
    return () => controller.abort();
  }, [wantsActivation, latest]);

  useEffect(() => {
    if (!showBooks || books !== null) return;
    const controller = new AbortController();
    const { signal } = controller;
    async function load() {
      try {
        if ((await readRecordState()) !== "empty" || signal.aborted) return;
        const items = await api<TitleSearchItem[]>(
          `/titles/popular?type=book&limit=${ACTIVATION_LIMIT}`,
          { signal },
        );
        // Older servers ignore type=book and send videos.
        if (!signal.aborted)
          setBooks(
            items.filter((item) => item.type === "book" && item.posterUrl),
          );
      } catch {
        if (!signal.aborted) setBooks([]);
      }
    }
    void load();
    return () => controller.abort();
  }, [showBooks, books]);

  const activationLoading =
    latest === null ||
    (latest.videos.length < ACTIVATION_LIMIT && popular === null);
  const preview = latest?.preview ?? [];

  return (
    <>
      {activation && (
        <div className={styles.activation}>
          <FirstLogActivationPanel
            {...activation}
            recentVideoItems={latest?.videos ?? []}
            popularVideoItems={popular ?? []}
            recentBooks={latest?.books ?? []}
            popularBooks={books}
            loading={activationLoading}
          />
        </div>
      )}
      {preview.length > 0 ? (
        <section
          className={styles.publicSection}
          aria-labelledby="home-together-heading"
          data-testid="home-together-preview"
        >
          <div className={styles.sectionHeading}>
            <h2 id="home-together-heading">{t("togetherHeading")}</h2>
            <Link
              href="/public"
              prefetch={false}
              className={styles.quietLink}
              onNavigate={() => void trackTogetherOpen("home_view_all")}
            >
              {t("viewAll")}
              <ArrowRight size={17} aria-hidden="true" />
            </Link>
          </div>
          <ul className={styles.homeStoryList}>
            {preview.map(({ id, titleName, commentCount }) => {
              const href = `/public/${encodeURIComponent(id)}`;
              return (
                <li key={id}>
                  <Link
                    href={href}
                    prefetch={false}
                    className={styles.homeStoryLink}
                    data-testid="home-together-story"
                    onNavigate={() =>
                      void trackTogetherOpen("home_preview", href)
                    }
                  >
                    <strong>{titleName}</strong>
                    <span>
                      {t("togetherComments", { count: commentCount })}
                    </span>
                    <ArrowRight size={16} aria-hidden="true" />
                  </Link>
                </li>
              );
            })}
          </ul>
        </section>
      ) : !activation ? (
        <div className={styles.publicSection}>
          <Link
            href="/public"
            prefetch={false}
            className={styles.quietLink}
            data-testid="home-together-link"
            onNavigate={() => void trackTogetherOpen("home_view_all")}
          >
            <MessageCircle size={18} aria-hidden="true" />
            {t("togetherLink")}
            <ArrowRight size={17} aria-hidden="true" />
          </Link>
        </div>
      ) : null}
    </>
  );
}
