import { z } from "zod";
import { analyticsPeriods, isCompletedEnd, matchesCompletedWindow, seoulDate } from "./admin-analytics.mjs";

const count = z.number().int().nonnegative();
const decimal = z.number().nonnegative().nullable();
const day = z.string().regex(/^\d{4}-\d{2}-\d{2}$/);
const month = z.string().regex(/^\d{4}-(?:0[1-9]|1[0-2])$/);
const timestamp = z.iso.datetime({ offset: true });
const titleType = z.enum(["movie", "series", "book"]);
const limitation = z.enum([
  "retained_records_only",
  "server_sync_required",
  "historical_deletion_and_restore_limits",
  "merged_history_origin_unavailable",
  "current_device_registrations",
]);

export const retentionScope = z.enum(["all", "movie", "series", "book"]);

export const retentionRate = z.object({
  numerator: count.nullable(),
  denominator: count,
  rate: z.number().min(0).max(100).nullable(),
  availability: z.enum(["measured", "empty", "not_reached", "indeterminate"]),
}).refine(({ numerator, denominator, rate, availability }) => {
  if (availability === "measured") {
    return numerator !== null && numerator <= denominator && denominator > 0 && rate !== null;
  }
  if (availability === "not_reached") return numerator === null && rate === null;
  return numerator === 0 && denominator === 0 && rate === null;
});

const windowSchema = z.object({ days: count, from: timestamp, to: timestamp, end: day });
const monthWindow = z.object({ month, from: timestamp, to: timestamp });
const holdingBucket = z.object({
  key: z.enum(["1", "2_4", "5_9", "10_29", "30_plus"]),
  users: count,
  share: retentionRate,
});
const firstDayBucket = z.object({
  key: z.enum(["single", "batch_2_4", "batch_5_plus"]),
  users: count,
  share: retentionRate,
});
const completionStage = z.object({
  startedRecords: count,
  completedRecords: count,
  medianDaysToDone: decimal,
  reach: retentionRate,
});

export const retentionResponse = z.object({
  locale: z.literal("ko"),
  generatedAt: timestamp,
  window: windowSchema,
  months: z.object({
    anchorCompletedMonth: month,
    displayedCompletedMonths: z.array(month),
    m1EligibleCohortMonths: z.array(month),
    partialMonth: monthWindow.nullable(),
  }),
  scope: retentionScope,
  comparisonScope: z.literal("all"),
  totalRecordedUsers: count,
  totalActiveRecords: count,
  settled5PlusUsers: count,
  medianRecordsPerUser: decimal,
  depthBuckets: z.array(holdingBucket),
  recordsByStatus: z.object({
    DONE: count,
    IN_PROGRESS: count,
    WISHLIST: count,
    indeterminateStatusRecords: count,
  }),
  connectionSnapshot: z.object({
    registeredAt: timestamp,
    approvalBefore: timestamp,
    multiRegisteredDeviceUsers: retentionRate,
    currentAiRegisteredUsers: retentionRate,
    approvedAiOauthUsers: retentionRate,
  }),
  firstDayBatch: z.object({
    cohortNewRecorders: count,
    buckets: z.array(firstDayBucket),
    batchTypeUsers: z.object({
      withCompleted: count,
      wishlistOnly: count,
      inProgressWithoutDone: count,
      indeterminateBatchTypeUsers: count,
    }),
  }),
  periodBatch: z.object({
    periodCreateUsers: count,
    periodCreatedRecords: count,
    day3PlusUsers: retentionRate,
    day5PlusUsers: retentionRate,
    recordsOn3PlusDays: retentionRate,
  }),
  monthlySeries: z.array(monthWindow.extend({
    partial: z.boolean(),
    createUsers: count,
    progressOnlyUsers: count,
    activeRecorders: count,
    firstMonthRecorders: count,
    returningRecorders: count,
    completedTransitionUsers: count,
  })),
  steadySummary: z.object({
    consecutive2MonthsUsers: count,
    consecutive3PlusMonthsUsers: count,
    steady2Of3MonthsUsers: count,
  }),
  cohortMatrix: z.array(z.object({
    month,
    m0Users: count,
    m1: retentionRate,
    m2: retentionRate,
    m3: retentionRate,
  })),
  batchRetentionComparison: z.array(z.object({
    key: z.enum(["single", "batch_2_plus", "batch_5_plus"]),
    m1: retentionRate,
  })),
  completionPacing: z.array(z.object({
    titleType,
    indeterminateInitialHistoryRecords: count,
    inProgress: completionStage,
    wishlist: completionStage,
  })),
  genreMixComparison: z.array(z.object({
    key: z.enum(["movie_only", "series_only", "book_only", "video_both", "video_and_book"]),
    currentHoldings: z.object({
      users: count,
      share: retentionRate,
      medianRecordsPerUser: decimal,
      averageRecordsPerUser: decimal,
    }),
    priorToLastMonthRetention: retentionRate,
    firstMonthToM1Retention: retentionRate,
  })),
  entryGenreBreakdown: z.array(z.object({
    titleType,
    users: count,
    share: retentionRate,
    expandedToOtherGenreUsers: count,
  })),
  limitations: z.array(limitation),
});

/** @param {string | null | undefined} value */
export function normalizeRetentionScope(value) {
  return retentionScope.safeParse(value?.trim().toLowerCase()).data;
}

/** @param {URLSearchParams} params @param {Date} [now] */
export function readRetentionQuery(params, now = new Date()) {
  const rawDays = params.get("days") ?? "28";
  const days = Number(rawDays);
  if (!/^\d+$/.test(rawDays) || !analyticsPeriods.includes(days)) {
    return { error: "unsupported_analytics_window" };
  }
  const today = seoulDate(now);
  const end = params.get("end") ?? today;
  if (!isCompletedEnd(end, today)) return { error: "invalid_analytics_end" };
  const scope = normalizeRetentionScope(params.get("scope") ?? "all");
  if (!scope) return { error: "unsupported_retention_scope" };
  return { days, end, scope };
}

/**
 * @param {unknown} value
 * @param {{ days: number, end: string, scope: z.infer<typeof retentionScope> }} expected
 */
export function readRetentionResponse(value, expected) {
  const parsed = retentionResponse.safeParse(value);
  if (!parsed.success) return null;
  const data = parsed.data;
  if (
    data.scope !== expected.scope ||
    data.window.days !== expected.days ||
    data.window.end !== expected.end ||
    !matchesCompletedWindow(data.window, expected.end, expected.days)
  ) return null;
  return data;
}
