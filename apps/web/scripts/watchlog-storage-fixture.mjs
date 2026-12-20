export const watchlogV30Stores = [
  ["titles", "id", ["provider", "providerId", "type", "name", "updatedAt"]],
  ["logs", "id", ["titleId", "status", "watchedAt", "updatedAt"]],
  ["history", "id", ["logId", "recordedAt"]],
  ["outbox", "id", ["type", "createdAt", "attempts"]],
  ["bookClassifications", "isbn13", ["status", "kdcMajor", "fetchedAt"]],
];
