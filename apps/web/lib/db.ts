import Dexie, { type Table } from "dexie";
import type {
  BookClassification,
  Title,
  WatchLog,
  WatchLogHistory,
} from "./types";

export type LocalTitle = Title & { updatedAt: string };
export type LocalWatchLog = WatchLog & { titleId: string; updatedAt: string; cachedFor?: string };
export type LocalWatchLogHistory = WatchLogHistory & {
  cachedFor?: string;
  recoveredFor?: string;
  cachedFromServer?: boolean;
  acknowledgedEdit?: { userId: string; version: string; serverRating?: number | null };
};
export type DetachedRecord = {
  userId: string;
  logId: string;
  draft?: LocalWatchLog;
  history: LocalWatchLogHistory[];
};
export type LocalBookClassification = BookClassification & {
  source: "DATA4LIBRARY";
};

export type OutboxItem = { userId?: string; detachedFor?: string; ownershipUnverified?: boolean; phase?: "sending" | "followup" } & (
  | {
      id: string;
      type: "create_log";
      localLogId: string;
      payload: unknown;
      createdAt: string;
      attempts: number;
      lastError?: string | null;
    }
  | {
      id: string;
      type: "update_log";
      logId: string;
      payload: unknown;
      createdAt: string;
      attempts: number;
      lastError?: string | null;
    }
  | {
      id: string;
      type: "delete_log";
      logId: string;
      payload: unknown;
      createdAt: string;
      attempts: number;
      lastError?: string | null;
    }
);

class WatchLogDB extends Dexie {
  titles!: Table<LocalTitle, string>;
  logs!: Table<LocalWatchLog, string>;
  history!: Table<LocalWatchLogHistory, string>;
  outbox!: Table<OutboxItem, string>;
  detachedRecords!: Table<DetachedRecord, [string, string]>;
  bookClassifications!: Table<LocalBookClassification, string>;

  constructor() {
    super("watchlog");
    this.version(1).stores({
      titles: "id, provider, providerId, type, name, updatedAt",
      logs: "id, titleId, status, watchedAt, updatedAt",
      history: "id, logId, recordedAt",
    });
    this.version(2).stores({
      titles: "id, provider, providerId, type, name, updatedAt",
      logs: "id, titleId, status, watchedAt, updatedAt",
      history: "id, logId, recordedAt",
      outbox: "id, type, createdAt, attempts",
    });
    this.version(3).stores({
      titles: "id, provider, providerId, type, name, updatedAt",
      logs: "id, titleId, status, watchedAt, updatedAt",
      history: "id, logId, recordedAt",
      outbox: "id, type, createdAt, attempts",
      bookClassifications: "isbn13, status, kdcMajor, fetchedAt",
    });
    this.version(4).stores({ detachedRecords: "[userId+logId], userId" });
  }
}

export const db = new WatchLogDB();
