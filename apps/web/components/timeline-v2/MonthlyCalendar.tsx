"use client";

import { ArrowRight, CalendarDays, ChevronLeft, ChevronRight, List, X } from "lucide-react";
import { useLocale, useTranslations } from "next-intl";
import { type KeyboardEvent, useEffect, useId, useLayoutEffect, useMemo, useRef, useState } from "react";
import { Link } from "@/i18n/routing";
import {
  calendarDayCover,
  calendarDayFormatter,
  calendarWeeks,
  groupCalendarRecords,
  shiftCalendarDay,
  shiftCalendarMonth,
  type CalendarLoadState,
  type CalendarMedia,
  type CalendarNavigation,
} from "@/lib/timelineCalendar";
import type { RecallWindow } from "@/lib/timelineCalendarApi";
import type { WatchLog } from "@/lib/types";
import { formatNoteInline, statusLabel } from "@/lib/utils";
import { monthLabel, RecordMoment, RecordPoster } from "./RecordParts";
import styles from "./monthlyCalendar.module.css";

export type CalendarAction = "month" | "day";
const MEDIA = ["ALL", "video", "book"] as const satisfies readonly CalendarMedia[];

function readDayButton(table: HTMLTableElement | null, day: string) {
  return table?.querySelector<HTMLButtonElement>(`button[data-calendar-day="${day}"]`);
}

function useCalendarImpression(onVisible: () => void) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    let visible = typeof IntersectionObserver === "undefined";
    let reported = false;
    function check() {
      if (reported || !visible || document.visibilityState !== "visible") return;
      reported = true;
      onVisible();
    }
    const observer = typeof IntersectionObserver === "undefined" ? null :
      new IntersectionObserver(([entry]) => {
        visible = entry.isIntersecting;
        check();
      }, { threshold: 0.2 });
    observer?.observe(element);
    document.addEventListener("visibilitychange", check);
    check();
    return () => {
      observer?.disconnect();
      document.removeEventListener("visibilitychange", check);
    };
  }, [onVisible]);
  return ref;
}

export function CalendarViewSwitch({
  calendar,
  onChange,
  onVisible,
}: {
  calendar: boolean;
  onChange: (calendar: boolean) => void;
  onVisible: () => void;
}) {
  const t = useTranslations("TimelineCalendar");
  const ref = useCalendarImpression(onVisible);
  return (
    <div ref={ref} className={styles.viewSwitch} role="group" aria-label={t("viewLabel")} data-calendar-view-switch>
      <button type="button" className={styles.viewChoice} aria-pressed={!calendar} onClick={() => onChange(false)}>
        <List size={18} aria-hidden="true" />
        {t("list")}
      </button>
      <button type="button" className={styles.viewChoice} aria-pressed={calendar} onClick={() => onChange(true)}>
        <CalendarDays size={18} aria-hidden="true" />
        {t("calendar")}
      </button>
    </div>
  );
}

export function MonthlyCalendar({
  navigation,
  today,
  records,
  state,
  asOf,
  onChange,
  onRetry,
  recordHref,
  onOpenRecord,
}: {
  navigation: CalendarNavigation;
  today: string;
  records: WatchLog[];
  state: CalendarLoadState;
  asOf: string | null;
  onChange: (next: CalendarNavigation, action?: CalendarAction) => void;
  onRetry: () => void;
  recordHref: (log: WatchLog) => string;
  onOpenRecord: (log: WatchLog) => void;
}) {
  const t = useTranslations("TimelineCalendar");
  const tFilters = useTranslations("FiltersBar");
  const tStatus = useTranslations("Status");
  const locale = useLocale();
  const number = useMemo(() => new Intl.NumberFormat(locale), [locale]);
  const formatDay = useMemo(() => calendarDayFormatter(locale), [locale]);
  const { month, day, media, wishlist } = navigation;
  const headingId = useId();
  const dayId = useId();
  const table = useRef<HTMLTableElement>(null);
  const dayHeading = useRef<HTMLHeadingElement>(null);
  const focusNext = useRef<string | "selection" | null>(null);
  const [focusedDay, setFocusedDay] = useState<string | null>(null);
  const days = useMemo(() => groupCalendarRecords(records, month), [records, month]);
  const weeks = useMemo(() => calendarWeeks(month), [month]);
  const weekdays = useMemo(() => {
    const short = new Intl.DateTimeFormat(locale, { weekday: "short", timeZone: "UTC" });
    const long = new Intl.DateTimeFormat(locale, { weekday: "long", timeZone: "UTC" });
    return Array.from({ length: 7 }, (_, index) => {
      const date = new Date(Date.UTC(2024, 0, 7 + index));
      return { short: short.format(date), long: long.format(date) };
    });
  }, [locale]);
  const currentMonth = today.slice(0, 7);
  const tabDay = focusedDay?.startsWith(`${month}-`)
    ? focusedDay
    : day ?? (currentMonth === month ? today : `${month}-01`);
  const selected = day ? days.get(day) ?? [] : [];

  useLayoutEffect(() => {
    const target = focusNext.current;
    if (target === "selection") {
      if (!dayHeading.current) return;
      dayHeading.current.focus({ preventScroll: true });
      dayHeading.current.scrollIntoView({ block: "nearest", behavior: "instant" });
    } else if (target) {
      const button = readDayButton(table.current, target);
      if (!button) return;
      button.focus();
    }
    focusNext.current = null;
  }, [day, month]);

  function changeMonth(offset: number, focusDate?: string) {
    const next = shiftCalendarMonth(month, offset);
    if (next === month) return;
    focusNext.current = focusDate ?? null;
    setFocusedDay(focusDate ?? null);
    onChange({ ...navigation, month: next, day: null }, "month");
  }

  function selectDay(value: string) {
    setFocusedDay(value);
    if (value === day) {
      dayHeading.current?.focus();
      return;
    }
    focusNext.current = "selection";
    onChange({ ...navigation, day: value }, "day");
  }

  function closeDay() {
    if (!day) return;
    setFocusedDay(day);
    readDayButton(table.current, day)?.focus({ preventScroll: true });
    onChange({ ...navigation, day: null });
  }

  function onDayKey(event: KeyboardEvent<HTMLButtonElement>, value: string) {
    const offsets: Record<string, number> = {
      ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7,
    };
    let target = value;
    if (event.key === "Escape" && day) {
      event.preventDefault();
      closeDay();
      return;
    }
    if (event.key === "PageUp" || event.key === "PageDown") {
      event.preventDefault();
      const offset = event.key === "PageUp" ? -1 : 1;
      const next = shiftCalendarMonth(month, offset);
      const last = Number(shiftCalendarDay(`${shiftCalendarMonth(next, 1)}-01`, -1).slice(-2));
      const dayNumber = Math.min(last, Number(value.slice(-2)));
      changeMonth(offset, `${next}-${String(dayNumber).padStart(2, "0")}`);
      return;
    }
    if (event.key === "Home" || event.key === "End") {
      const weekday = new Date(`${value}T12:00:00`).getDay();
      const edge = shiftCalendarDay(value, (event.key === "Home" ? 0 : 6) - weekday);
      if (edge.startsWith(`${month}-`)) target = edge;
      else if (event.key === "Home") target = `${month}-01`;
      else target = shiftCalendarDay(`${shiftCalendarMonth(month, 1)}-01`, -1);
    } else if (Object.hasOwn(offsets, event.key)) {
      target = shiftCalendarDay(value, offsets[event.key]);
    } else return;
    event.preventDefault();
    if (target.slice(0, 7) !== month) {
      changeMonth(target < value ? -1 : 1, target);
    } else {
      setFocusedDay(target);
      readDayButton(table.current, target)?.focus();
    }
  }

  const needsRetry = state === "offline" || state === "partial" || state === "error";
  return (
    <section className={styles.calendar} aria-labelledby={headingId}>
      <div className={styles.filters}>
        <div className={styles.switch} role="group" aria-label={tFilters("contentLabel")}>
          {MEDIA.map((value) => (
            <button
              key={value}
              type="button"
              aria-pressed={media === value}
              onClick={() => media !== value && onChange({ ...navigation, media: value })}
            >
              {tFilters(value === "ALL" ? "all" : value)}
            </button>
          ))}
        </div>
        <label className={styles.wishlist}>
          <input
            type="checkbox"
            checked={wishlist}
            onChange={(event) => onChange({ ...navigation, wishlist: event.currentTarget.checked })}
          />
          {t("includeWishlist")}
        </label>
      </div>

      <div className={styles.spread}>
        <div className={styles.month}>
          <div className={styles.monthHeader}>
            <h2 id={headingId} aria-live="polite" aria-atomic="true">{monthLabel(month, locale)}</h2>
            <div className={styles.monthControls}>
              <button type="button" aria-label={t("previousMonth")} onClick={() => changeMonth(-1)}>
                <ChevronLeft size={20} aria-hidden="true" />
              </button>
              <button
                type="button"
                aria-label={t("currentMonth")}
                disabled={month === currentMonth}
                onClick={() => onChange({ ...navigation, month: currentMonth, day: null }, "month")}
              >
                {t("today")}
              </button>
              <button type="button" aria-label={t("nextMonth")} onClick={() => changeMonth(1)}>
                <ChevronRight size={20} aria-hidden="true" />
              </button>
            </div>
          </div>

          {state !== "complete" || records.length === 0 ? (
            <div className={styles.notice}>
              <div role="status">
                <p>{t(state === "complete" ? "emptyMonth" : state)}</p>
                {asOf && (state === "offline" || state === "partial" || state === "error") ? (
                  <p>{t("lastChecked", { date: new Intl.DateTimeFormat(locale, {
                    dateStyle: "short",
                    timeStyle: "short",
                  }).format(new Date(asOf)) })}</p>
                ) : null}
              </div>
              {state === "complete" || state === "unconnected" ? (
                <Link href="/?quick=1" className={styles.textLink}>
                  {t("leaveRecord")} <ArrowRight size={16} aria-hidden="true" />
                </Link>
              ) : needsRetry ? (
                <button type="button" className={styles.textLink} onClick={onRetry}>{t("retry")}</button>
              ) : null}
            </div>
          ) : null}

          <table ref={table} className={styles.grid} role="grid" aria-labelledby={headingId}>
            <thead>
              <tr>
                {weekdays.map(({ short, long }) => <th key={long} scope="col" aria-label={long}>{short}</th>)}
              </tr>
            </thead>
            <tbody>
              {weeks.map((week) => (
                <tr key={week.find(Boolean)}>
                  {week.map((value, index) => {
                    if (!value) return <td key={index} aria-hidden="true" />;
                    const items = days.get(value) ?? [];
                    const cover = calendarDayCover(items);
                    const date = formatDay(value);
                    return (
                      <td key={value} aria-selected={day === value}>
                        <button
                          type="button"
                          className={styles.day}
                          data-calendar-day={value}
                          tabIndex={value === tabDay ? 0 : -1}
                          aria-label={items.length ? t("dayCount", { date, count: items.length }) : date}
                          aria-current={value === today ? "date" : undefined}
                          aria-controls={day === value ? dayId : undefined}
                          onClick={() => selectDay(value)}
                          onFocus={() => setFocusedDay(value)}
                          onKeyDown={(event) => onDayKey(event, value)}
                        >
                          <span className={styles.dayNumber} aria-hidden="true">{number.format(Number(value.slice(-2)))}</span>
                          {cover ? (
                            <span className={styles.dayCover} aria-hidden="true">
                              <RecordPoster log={cover} variant="compact" className={styles.poster} />
                              {items.length > 1 ? <span className={styles.more}>+{number.format(items.length - 1)}</span> : null}
                            </span>
                          ) : null}
                        </button>
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {day ? (
          <section
            id={dayId}
            className={styles.dayPanel}
            aria-labelledby={`${dayId}-heading`}
            onKeyDown={(event) => {
              if (event.key === "Escape") {
                event.preventDefault();
                closeDay();
              }
            }}
          >
            <div className={styles.dayHeader}>
              <h3 ref={dayHeading} tabIndex={-1} id={`${dayId}-heading`}>{formatDay(day)}</h3>
              <button type="button" aria-label={t("closeDay")} onClick={closeDay}><X size={18} aria-hidden="true" /></button>
            </div>
            {selected.length ? (
              <ul className={styles.dayList}>
                {selected.map((log) => (
                  <li key={log.id}>
                    <RecordPoster log={log} variant="compact" className={styles.listPoster} />
                    <div>
                      <span className={styles.status}>{statusLabel(log.status, log.title.type, tStatus)}</span>
                      <Link
                        href={recordHref(log)}
                        id={`calendar-record-${log.id}`}
                        className={styles.titleLink}
                        onNavigate={() => onOpenRecord(log)}
                        prefetch={false}
                      >
                        {log.title.name}
                        <ArrowRight size={16} aria-hidden="true" />
                      </Link>
                      <RecordMoment log={log} />
                      {log.note?.trim() ? <p className={styles.note}>{formatNoteInline(log.note)}</p> : null}
                    </div>
                  </li>
                ))}
              </ul>
            ) : (
              <p className={styles.warmText}>{t(state === "complete" ? "emptyDay" : "unknownDay")}</p>
            )}
          </section>
        ) : (
          <aside className={styles.dayHint}><p>{t("selectDay")}</p></aside>
        )}
      </div>
    </section>
  );
}

const recallTimingKeys = {
  year: "recallYear",
  six_months: "recallSixMonths",
  month: "recallMonth",
} as const satisfies Record<RecallWindow, string>;

export function TimelineRecallCard({
  log, recallWindow, href, onVisible, onOpen, onDismiss,
}: {
  log: WatchLog;
  recallWindow?: RecallWindow;
  href: string;
  onVisible: () => void;
  onOpen: () => void;
  onDismiss: () => void;
}) {
  const t = useTranslations("TimelineCalendar");
  const ref = useCalendarImpression(onVisible);
  const labelId = useId();
  const timingKey = typeof recallWindow === "string" && Object.hasOwn(recallTimingKeys, recallWindow)
    ? recallTimingKeys[recallWindow]
    : null;
  const timingId = timingKey ? `${labelId}-timing` : undefined;
  return (
    <section aria-labelledby={labelId} aria-describedby={timingId}>
      <div className={styles.recall} ref={ref}>
        <RecordPoster log={log} variant="compact" className={styles.recallPoster} />
        <div>
          <div className={styles.recallLabels}>
            <p id={labelId} className={styles.recallLabel}>{t("recall")}</p>
            {timingKey ? <p id={timingId} className={styles.recallTiming}>{t(timingKey)}</p> : null}
          </div>
          <Link
            id={`calendar-recall-${log.id}`}
            className={styles.titleLink}
            href={href}
            onNavigate={onOpen}
            prefetch={false}
          >
            {log.title.name}
            <ArrowRight size={16} aria-hidden="true" />
          </Link>
          <RecordMoment log={log} showDate />
          {log.note?.trim() ? <p className={styles.note}>{formatNoteInline(log.note)}</p> : null}
        </div>
        <button type="button" className={styles.dismiss} aria-label={t("dismissRecall")} onClick={onDismiss}>
          <X size={18} aria-hidden="true" />
        </button>
      </div>
    </section>
  );
}
