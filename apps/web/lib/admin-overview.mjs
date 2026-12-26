import { z } from "zod";
import { completedWindow, isCompletedEnd, matchesCompletedWindow, seoulDate } from "./admin-analytics.mjs";

const count = z.number().int().nonnegative();
const dateString = z.string().regex(/^\d{4}-\d{2}-\d{2}$/);
const timestamp = z.iso.datetime({ offset: true });
const window = z.object({ from: timestamp, to: timestamp });
const sourceError = z.string().nullish();
const activity = z.object({
  rawAppOpenEvents: count,
  appOpenSessions: count,
  activeClients: count,
  qualifiedActors: count,
});
const reach = z.object({
  titleSearchActors: count,
  titleSelectActors: count,
  loginActors: count,
  firstLogCreateActors: count,
  logCreateActors: count,
});
const internal = z.object({
  dau: count.optional(),
  titleSearchUsers: count.optional(),
  titleSelectUsers: count.optional(),
  loginUsers: count.optional(),
  firstLogCreateUsers: count.optional(),
  logCreateUsers: count.optional(),
  dbLogCreateCount: count,
  activity: activity.nullish(),
  reach: reach.nullish(),
});
const dailyCloudflare = z.object({
  requests: count,
  visits: count.optional(),
  uniqueVisitors: count.optional(),
  pageViews: count,
  error: sourceError,
});
const dailyGa4 = z.object({
  sessions: count,
  activeUsers: count,
  pageViews: count,
  newUsers: count,
  error: sourceError,
});
const pods = z.object({
  name: z.string(),
  phase: z.string(),
  imageTag: z.string().nullish(),
  cpuUsage: z.string().nullish(),
  memoryUsage: z.string().nullish(),
});
const kubernetes = z.object({
  pods: z.array(pods),
  error: sourceError,
});
const previous7Days = window.extend({
  average: z.object({
    qualifiedActors: z.number().nonnegative(),
    appOpenSessions: z.number().nonnegative(),
    firstLogCreateUsers: z.number().nonnegative(),
    logCreateUsers: z.number().nonnegative(),
    dbLogCreateCount: z.number().nonnegative(),
    loginUsers: z.number().nonnegative(),
  }),
});
const platformActivity = z.array(z.object({
  platform: z.string(),
  events: count,
  appOpenSessions: count.nullish(),
  activeClients: count.nullish(),
}));
const aiActivity = z.record(z.string(), z.object({
  value: z.number().nonnegative().nullable(),
  availability: z.enum(["measured", "partial_window", "not_collected", "not_estimable"]),
  collectedFrom: dateString.nullish(),
  reasonCode: z.string().nullish(),
  numerator: count.nullish(),
  denominator: count.nullish(),
}));

export const dailyReportSchema = z.object({
  date: dateString,
  generatedAt: timestamp.optional(),
  window: window.optional(),
  cloudflare: dailyCloudflare.optional().catch(undefined),
  ga4: dailyGa4.optional().catch(undefined),
  internal: internal.optional().catch(undefined),
  kubernetes: kubernetes.optional().catch(undefined),
  previous7Days: previous7Days.optional().catch(undefined),
  feedback: z.object({ createdOnDateCount: count }).optional().catch(undefined),
  resolvedPlatforms: platformActivity.optional().catch(undefined),
  aiActivity: aiActivity.optional().catch(undefined),
  currentStatus: z.object({
    asOf: timestamp,
    openFeedbackCount: count,
    openFeedbackOver24hCount: count,
    apiVersion: z.string().nullish(),
  }).optional().catch(undefined),
});

export const adminActivitySummarySchema = window.extend({
  days: count,
  activity: z.object({ period: activity.optional(), today: activity.optional() }).optional(),
  reach: reach.optional(),
  daily: z.array(z.object({ day: dateString, activity: activity.nullish(), reach: reach.nullish() })).optional(),
  todayFrom: timestamp.optional(),
  todayTo: timestamp.optional(),
  resolvedPlatforms: platformActivity.optional(),
});

export const migrationStatusSchema = z.object({
  totalActiveUsers: count,
  migratedUsers: count,
  notMigratedUsers: count,
  migrationRate: z.number().min(0).max(100),
  recentMigrations: z.array(z.object({ date: dateString, count })),
  generatedAt: timestamp.optional(),
}).refine((status) => status.migratedUsers + status.notMigratedUsers === status.totalActiveUsers);

/** @param {string | string[] | undefined} rawDate @param {Date} [now] */
export function completedReportSelection(rawDate, now = new Date()) {
  const latestDate = completedWindow(seoulDate(now), 1).last;
  const valid = typeof rawDate === "string" && Number(rawDate.slice(0, 4)) > 0 && isCompletedEnd(rawDate, latestDate);
  const date = valid ? rawDate : latestDate;
  const nextDay = new Date(Date.parse(`${date}T00:00:00Z`) + 86_400_000);
  return { date, latestDate, end: nextDay.toISOString().slice(0, 10), invalid: rawDate !== undefined && !valid };
}

/** @param {string | string[] | undefined} date */
export function adminOverviewHref(date) {
  if (date === undefined) return "/admin";

  const query = new URLSearchParams();
  for (const value of Array.isArray(date) ? date : [date]) query.append("date", value);
  return query.size ? `/admin?${query}` : "/admin";
}

/** @param {string} end @param {number} days @param {string} [section] */
export function adminAnalysisHref(end, days, section) {
  const query = new URLSearchParams({ days: String(days), end });
  return `/admin/analytics?${query}${section ? `#${section}` : ""}`;
}

/** @param {unknown} value @param {{date: string, end: string}} selection */
export function readDailyReport(value, { date, end }) {
  const { data } = dailyReportSchema.safeParse(value);
  if (!data || data.date !== date || (data.window && !matchesCompletedWindow(data.window, end, 1))) return null;
  if (data.previous7Days && !matchesCompletedWindow(data.previous7Days, date, 7)) {
    return { ...data, previous7Days: undefined };
  }
  return data;
}

/** @param {unknown} value @param {string} end @param {number} days */
export function readOverviewActivity(value, end, days) {
  const { data } = adminActivitySummarySchema.safeParse(value);
  return data?.days === days && matchesCompletedWindow(data, end, days) ? data : null;
}

/** @param {z.infer<typeof migrationStatusSchema>} value */
export function migrationParticipation(value) {
  return value.totalActiveUsers > 0 ? value.migrationRate : null;
}
