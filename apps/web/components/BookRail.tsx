import { BookOpen } from "lucide-react";
import { useTranslations } from "next-intl";
import { useState } from "react";
import GoogleBooksAttribution from "@/components/GoogleBooksAttribution";
import { originalBookCoverUrl } from "@/lib/bookCover";
import { googleBooksUrl } from "@/lib/googleBooks";
import type { TitleSearchItem } from "@/lib/types";

function Cover({ source }: { source: string }) {
  const [url, setUrl] = useState(() => originalBookCoverUrl(source) ?? source);
  return (
    <span className="flex aspect-[2/3] w-full items-center justify-center overflow-hidden rounded bg-ott-paper-strong">
      {url ? (
        <img
          alt=""
          src={url}
          loading="lazy"
          referrerPolicy="no-referrer"
          className="h-full w-full object-scale-down"
          onError={() => setUrl(url === source ? "" : source)}
        />
      ) : (
        <BookOpen aria-hidden="true" className="text-muted-foreground" />
      )}
    </span>
  );
}

export default function BookRail({
  heading,
  books,
  onSelect,
}: {
  heading: string;
  books: TitleSearchItem[];
  onSelect: (item: TitleSearchItem) => void;
}) {
  const t = useTranslations("TitleSearchBox");
  if (!books.length) return null;
  return (
    <section aria-label={heading} className="space-y-1">
      <div className="flex flex-wrap items-center justify-between gap-x-3">
        <h3 className="text-sm font-semibold text-foreground">{heading}</h3>
        {books.some(googleBooksUrl) && <GoogleBooksAttribution />}
      </div>
      <ul className="grid auto-cols-[116px] grid-flow-col gap-3 overflow-x-auto p-1 sm:auto-cols-[136px]">
        {books.map((item, index) => {
          const href = googleBooksUrl(item);
          return (
            <li
              key={item.titleId ?? `${item.provider}:${item.providerId}`}
              className="min-w-0"
            >
              <button
                type="button"
                onClick={() => onSelect(item)}
                className="block w-full rounded-lg p-1 text-left text-xs font-semibold leading-5 text-foreground hover:bg-ott-paper-strong focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-current"
              >
                <Cover key={item.posterUrl} source={item.posterUrl ?? ""} />
                <span className="mt-2 line-clamp-2">{item.name}</span>
                <span className="block truncate font-normal text-muted-foreground">
                  {[item.author, item.year].filter(Boolean).join(" · ")}
                </span>
              </button>
              {href && (
                <a
                  href={href}
                  aria-label={t("googleBooksResultLabel", {
                    title: item.name,
                    rank: index + 1,
                  })}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex min-h-12 items-center px-1 text-xs text-[#1E4D8C] underline underline-offset-4 dark:text-foreground"
                >
                  Google Books
                </a>
              )}
            </li>
          );
        })}
      </ul>
    </section>
  );
}
