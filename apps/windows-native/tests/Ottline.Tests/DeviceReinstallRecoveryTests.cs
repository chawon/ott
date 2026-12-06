using System.Collections.Concurrent;
using System.Net;
using System.Text;
using System.Text.Json;
using Ottline.Core.Data;
using Ottline.Core.Domain;
using Ottline.Core.I18n;
using Ottline.Core.Local;
using Ottline.Core.Models;
using Ottline.Core.Remote;
using Xunit;

namespace Ottline.Tests;

public sealed class DeviceReinstallRecoveryTests
{
    private sealed record RecordedRequest(
        HttpMethod Method,
        string PathAndQuery,
        string? Body,
        string? UserIdHeader,
        string? DeviceIdHeader
    );

    private sealed class StubHttpHandler : HttpMessageHandler
    {
        private readonly Func<HttpRequestMessage, string?, CancellationToken, Task<HttpResponseMessage>> _responder;
        public ConcurrentQueue<RecordedRequest> Requests { get; } = new();

        public StubHttpHandler(Func<HttpRequestMessage, string?, CancellationToken, Task<HttpResponseMessage>> responder)
        {
            _responder = responder;
        }

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            string? body = null;
            if (request.Content != null)
            {
                body = await request.Content.ReadAsStringAsync(cancellationToken).ConfigureAwait(false);
            }

            request.Headers.TryGetValues("X-User-Id", out var uidVals);
            request.Headers.TryGetValues("X-Device-Id", out var didVals);

            Requests.Enqueue(new RecordedRequest(
                Method: request.Method,
                PathAndQuery: request.RequestUri?.PathAndQuery ?? string.Empty,
                Body: body,
                UserIdHeader: uidVals?.FirstOrDefault(),
                DeviceIdHeader: didVals?.FirstOrDefault()
            ));

            return await _responder(request, body, cancellationToken).ConfigureAwait(false);
        }
    }

    private static HttpResponseMessage JsonResponse(object payload, HttpStatusCode status = HttpStatusCode.OK) =>
        new(status)
        {
            Content = new StringContent(JsonSerializer.Serialize(payload), Encoding.UTF8, "application/json")
        };

    private static string NewTempDbPath(string prefix) =>
        Path.Combine(Path.GetTempPath(), $"ottline_{prefix}_{Guid.NewGuid():N}.db");

    private static void CleanupDb(string dbPath)
    {
        try { if (File.Exists(dbPath)) File.Delete(dbPath); } catch { }
        try { if (File.Exists(dbPath + "-wal")) File.Delete(dbPath + "-wal"); } catch { }
        try { if (File.Exists(dbPath + "-shm")) File.Delete(dbPath + "-shm"); } catch { }
    }

    [Fact]
    public void WindowsCredentialVaultStore_RealWin32RoundTrip_IsolatesUserScopeAndHandlesDeleteIdempotently()
    {
        var testTarget = $"ottline:test.vault.{Guid.NewGuid():N}";
        var userId = "11111111-2222-4333-8444-555555555555";
        var deviceId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee";
        var pairingCode = "ABCD1234";

        var store = new WindowsCredentialVaultStore(targetName: testTarget);
        try
        {
            // Initially empty
            Assert.Null(store.ReadLocalDeviceCredential());

            // Write and read round-trip via real Windows Credential Manager (Advapi32 CredWriteW/CredReadW)
            Assert.True(store.WriteLocalDeviceCredential(userId, deviceId, pairingCode));
            var read = store.ReadLocalDeviceCredential();
            Assert.NotNull(read);
            Assert.Equal(1, read!.SchemaVersion);
            Assert.Equal(userId, read.UserId);
            Assert.Equal(deviceId, read.DeviceId);
            Assert.Equal(pairingCode, read.PairingCode);
            Assert.False(string.IsNullOrWhiteSpace(read.WindowsUserScope));

            // Defense-in-depth: a different Windows user SID must never read another user's credential
            var otherUserStore = new WindowsCredentialVaultStore(
                targetName: testTarget,
                userScopeProvider: () => "S-1-5-21-OTHER-WINDOWS-USER"
            );
            Assert.Null(otherUserStore.ReadLocalDeviceCredential());

            // Delete & idempotent second delete
            Assert.True(store.DeleteLocalDeviceCredential());
            Assert.Null(store.ReadLocalDeviceCredential());
            Assert.True(store.DeleteLocalDeviceCredential());
        }
        finally
        {
            store.DeleteLocalDeviceCredential();
        }

        // Faulty vault never crashes OttlineRepository startup or logging
        var dbPath = NewTempDbPath("faulty_vault");
        try
        {
            var faultyVault = new InMemoryDeviceVaultStore
            {
                ThrowOnRead = true,
                ThrowOnWrite = true,
                ThrowOnDelete = true
            };
            using var repo = new OttlineRepository(
                new OttlineDatabase(dbPath),
                new OttlineApiClient(new HttpClient(new StubHttpHandler((_, _, _) => Task.FromResult(JsonResponse(new { }))))),
                faultyVault
            );
            var saved = repo.SaveLogLocalFirst(
                TitleFallback.BuildManualVideoMetadata("Past Lives", TitleType.movie, 2023),
                LogStatus.DONE,
                RecordFeeling.SATISFIED,
                "2026-12-06"
            );
            Assert.NotNull(saved);
            Assert.Single(repo.GetAllLogs());
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task UpgradeExistingInstall_PreservesLogsHistoryOutboxAndBackfillsMissingPairingCodeFromProfile()
    {
        var userId = "10101010-2020-4030-8040-505050505050";
        var deviceId = "a0a0a0a0-b0b0-4c0c-8d0d-e0e0e0e0e0e0";
        var syncedTitleId = "22222222-1111-4111-8111-111111111111";
        var syncedLogId = "33333333-1111-4111-8111-111111111111";
        var pendingTitleId = "44444444-1111-4111-8111-111111111111";
        var backfilledCode = "PAIR8899";

        var dbPath = NewTempDbPath("upgrade_backfill");
        var vault = new InMemoryDeviceVaultStore();
        try
        {
            // Seed pre-2.0.5.0 existing install: valid userId + deviceId, missing RecoveryCode (e.g. handoff),
            // existing synced log with history, plus 1 pending outbox log.
            var seedDb = new OttlineDatabase(dbPath);
            seedDb.SaveSettings(seedDb.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userId,
                DeviceId = deviceId,
                RecoveryCode = null,
                Locale = "ko"
            });
            var existingTitle = new TitleSummary(syncedTitleId, "tmdb", "101", TitleType.movie, "Dune", Year: 2021);
            seedDb.UpsertLog(new WatchLog(
                Id: syncedLogId,
                TitleId: syncedTitleId,
                Title: existingTitle,
                Status: LogStatus.DONE,
                Rating: 4.5,
                Reaction: "SATISFIED",
                Note: "기존 동기화 기록",
                OccurredAt: "2026-11-20T12:00:00.000Z",
                WatchedOn: "2026-11-20",
                CreatedAt: "2026-11-20T12:00:00.000Z",
                UpdatedAt: "2026-11-20T12:00:00.000Z",
                SyncState: "synced"
            ), recordHistory: true);
            seedDb.SetAppSetting($"sync_push_v2_recovery_done:{userId}", "1");

            var handler = new StubHttpHandler((req, body, _) =>
            {
                var path = req.RequestUri?.PathAndQuery ?? string.Empty;
                if (req.Method == HttpMethod.Post && path == "/api/sync/push")
                {
                    using var doc = JsonDocument.Parse(body ?? "{}");
                    var accepted = new List<string>();
                    foreach (var logEl in doc.RootElement.GetProperty("changes").GetProperty("logs").EnumerateArray())
                    {
                        accepted.Add(logEl.GetProperty("id").GetString()!);
                    }
                    return Task.FromResult(JsonResponse(new
                    {
                        accepted,
                        rejected = Array.Empty<object>(),
                        serverTime = "2026-12-06T08:00:00.000Z"
                    }));
                }

                if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
                {
                    return Task.FromResult(JsonResponse(new
                    {
                        serverTime = "2026-12-06T08:00:01.000Z",
                        changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() }
                    }));
                }

                if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
                {
                    return Task.FromResult(JsonResponse(new
                    {
                        userId,
                        nickname = "기록장",
                        personaKey = "cinema_keeper",
                        pairingCode = backfilledCode
                    }));
                }

                if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
                {
                    return Task.FromResult(JsonResponse(new
                    {
                        devices = new[]
                        {
                            new { id = deviceId, os = "Windows", browser = "App", isCurrent = true }
                        }
                    }));
                }

                return Task.FromResult(JsonResponse(new { ok = true }));
            });

            // Simulate upgrade startup
            using var repo = new OttlineRepository(seedDb, new OttlineApiClient(new HttpClient(handler)), vault);

            // Immediately backfilled (userId, deviceId) on startup without touching logs/history/deviceId
            Assert.Equal(deviceId, repo.GetSettings().DeviceId);
            Assert.Single(repo.GetAllLogs());
            Assert.NotEmpty(repo.GetHistoryForTitle(syncedTitleId));
            Assert.NotNull(vault.RawRecord);
            Assert.Equal(userId, vault.RawRecord!.UserId);
            Assert.Equal(deviceId, vault.RawRecord.DeviceId);
            Assert.Null(vault.RawRecord.PairingCode);

            // Queue a local edit in outbox and sync online
            var pendingTitle = new TitleSummary(pendingTitleId, "tmdb", "202", TitleType.book, "소년이 온다", Year: 2014);
            repo.SaveLogLocalFirst(pendingTitle, LogStatus.DONE, RecordFeeling.SATISFIED, "2026-12-05", note: "오프라인 메모");
            Assert.Equal(1, repo.GetPendingOutboxCount());

            var (ok, _) = await repo.SyncAllAsync();
            Assert.True(ok);
            Assert.Equal(0, repo.GetPendingOutboxCount());
            Assert.Equal(2, repo.GetAllLogs().Count);
            Assert.Equal(deviceId, repo.GetSettings().DeviceId);

            // Missing pairingCode was backfilled from /api/auth/profile into BOTH LocalSettings and device_local vault
            Assert.Equal(backfilledCode, repo.GetSettings().RecoveryCode);
            Assert.Equal(backfilledCode, vault.RawRecord!.PairingCode);
            Assert.DoesNotContain(handler.Requests, r => r.PathAndQuery == "/api/auth/register");
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task SamePcReinstall_EmptyDbRestoresSilentlyAndRunsFullPullWithServerTimeGuard()
    {
        var userId = "12121212-3434-4567-89ab-cdef01234567";
        var deviceId = "fedcba98-7654-4321-89ab-cdef01234567";
        var pairingCode = "REIN2026";
        var serverTitleId = "77777777-1111-4111-8111-111111111111";
        var serverLogId = "88888888-1111-4111-8111-111111111111";

        var vault = new InMemoryDeviceVaultStore();
        Assert.True(vault.WriteLocalDeviceCredential(userId, deviceId, pairingCode));

        var pullAttempt = 0;
        var handler = new StubHttpHandler((req, _, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                pullAttempt++;
                // First pull omits serverTime to verify pendingFullPull is NOT cleared prematurely
                if (pullAttempt == 1)
                {
                    return Task.FromResult(JsonResponse(new
                    {
                        changes = new
                        {
                            titles = new[]
                            {
                                new { id = serverTitleId, type = "movie", name = "Past Lives", year = 2023, provider = "tmdb", providerId = "666277" }
                            },
                            logs = new[]
                            {
                                new
                                {
                                    id = serverLogId,
                                    titleId = serverTitleId,
                                    status = "DONE",
                                    rating = 4.5,
                                    reaction = "SATISFIED",
                                    note = "재설치 복원 테스트",
                                    spoiler = false,
                                    watchedAt = "2026-12-01T12:00:00.000Z",
                                    createdAt = "2026-12-01T12:00:00.000Z",
                                    updatedAt = "2026-12-01T12:00:00.000Z",
                                    revision = 2,
                                    origin = "LOG"
                                }
                            }
                        }
                    }));
                }

                // Second pull returns an invalid non-date serverTime string -> MUST NOT save as cursor or clear pendingFullPull
                if (pullAttempt == 2)
                {
                    return Task.FromResult(JsonResponse(new
                    {
                        serverTime = "not-a-timestamp",
                        changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() }
                    }));
                }

                // Third pull returns valid ISO-8601 serverTime -> clears pendingFullPull & advances cursor
                return Task.FromResult(JsonResponse(new
                {
                    serverTime = "2026-12-06T09:00:00.000Z",
                    changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() }
                }));
            }

            if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
            {
                return Task.FromResult(JsonResponse(new { userId, nickname = "복원된 기록실", pairingCode }));
            }

            if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
            {
                return Task.FromResult(JsonResponse(new
                {
                    devices = new[] { new { id = deviceId, os = "Windows", browser = "App", isCurrent = true } }
                }));
            }

            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        var freshDbPath = NewTempDbPath("reinstall_empty");
        try
        {
            var db = new OttlineDatabase(freshDbPath);
            db.SaveSettings(db.LoadSettings() with { BaseUrl = "https://mock.ottline.test" });

            // Fresh reinstall: empty DB + populated Windows Credential Manager vault -> silent restore
            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);

            var restored = repo.GetSettings();
            Assert.Equal(userId, restored.UserId);
            Assert.Equal(deviceId, restored.DeviceId);
            Assert.Equal(pairingCode, restored.RecoveryCode);
            Assert.Null(restored.LastSyncCursor);
            Assert.True(restored.HasCompletedBrowserHandoff);
            Assert.Equal("1", db.GetAppSetting($"sync_force_full_pull:{userId}"));

            // Sync #1: since=null full pull restores log + history, but missing serverTime keeps pendingFullPull="1" and returns false
            var (ok1, _) = await repo.SyncAllAsync();
            Assert.False(ok1);
            Assert.Single(repo.GetAllLogs());
            Assert.Equal("재설치 복원 테스트", repo.GetAllLogs()[0].Note);
            Assert.NotEmpty(repo.GetHistoryForTitle(serverTitleId));
            Assert.Null(repo.GetSettings().LastSyncCursor);
            Assert.Equal("1", db.GetAppSetting($"sync_force_full_pull:{userId}"));

            // Sync #2: invalid non-date serverTime ("not-a-timestamp") MUST NOT be saved to LastSyncCursor or clear pendingFullPull
            var (ok2, _) = await repo.SyncAllAsync();
            Assert.False(ok2);
            Assert.Null(repo.GetSettings().LastSyncCursor);
            Assert.Equal("1", db.GetAppSetting($"sync_force_full_pull:{userId}"));

            // Sync #3: still uses since=null full pull because pendingFullPull remained set, then commits valid ISO-8601 serverTime
            var (ok3, _) = await repo.SyncAllAsync();
            Assert.True(ok3);
            Assert.Equal("2026-12-06T09:00:00.000Z", repo.GetSettings().LastSyncCursor);
            Assert.Null(db.GetAppSetting($"sync_force_full_pull:{userId}"));

            var pullPaths = handler.Requests
                .Where(r => r.Method == HttpMethod.Get && r.PathAndQuery.StartsWith("/api/sync/pull", StringComparison.Ordinal))
                .Select(r => r.PathAndQuery)
                .ToList();
            Assert.Equal(3, pullPaths.Count);
            Assert.All(pullPaths, p => Assert.Equal("/api/sync/pull", p));
            Assert.DoesNotContain(handler.Requests, r => r.PathAndQuery == "/api/auth/register");

            // Unit check on strict ISO-8601 server timestamp validation (including Java 9-digit nanoseconds)
            Assert.True(SyncIdNormalizer.IsValidServerTimestamp("2026-12-06T09:00:00Z"));
            Assert.True(SyncIdNormalizer.IsValidServerTimestamp("2026-12-06T09:00:00.123456789Z"));
            Assert.True(SyncIdNormalizer.IsValidServerTimestamp("2026-12-06T18:00:00+09:00"));
            Assert.False(SyncIdNormalizer.IsValidServerTimestamp("2026-12-06T09:00:00.1234567890Z"));
            Assert.False(SyncIdNormalizer.IsValidServerTimestamp("2026-12-06T09:00:00.Z"));
            Assert.False(SyncIdNormalizer.IsValidServerTimestamp("not-a-timestamp"));
            Assert.False(SyncIdNormalizer.IsValidServerTimestamp("2026-12-06"));
            Assert.False(SyncIdNormalizer.IsValidServerTimestamp("2026-13-45T00:00:00Z"));
            Assert.False(SyncIdNormalizer.IsValidServerTimestamp(""));
        }
        finally
        {
            CleanupDb(freshDbPath);
        }
    }

    [Fact]
    public async Task SamePcReinstall_OfflineEditsDoNotCreateAnonymousAccountAndSyncCleanlyWhenOnline()
    {
        var userId = "22222222-3333-4444-8555-666666666666";
        var deviceId = "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff";
        var pairingCode = "OFFL1234";
        var serverTitleId = "99999999-1111-4111-8111-111111111111";
        var serverLogId = "99999999-2222-4222-8222-222222222222";

        var vault = new InMemoryDeviceVaultStore();
        Assert.True(vault.WriteLocalDeviceCredential(userId, deviceId, pairingCode));

        var isOnline = false;
        var handler = new StubHttpHandler((req, body, _) =>
        {
            if (!isOnline)
            {
                throw new HttpRequestException("Simulated offline");
            }

            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                Assert.Equal(userId, req.Headers.GetValues("X-User-Id").Single());
                Assert.Equal(deviceId, req.Headers.GetValues("X-Device-Id").Single());

                using var doc = JsonDocument.Parse(body ?? "{}");
                var accepted = doc.RootElement.GetProperty("changes").GetProperty("logs")
                    .EnumerateArray()
                    .Select(e => e.GetProperty("id").GetString()!)
                    .ToList();
                return Task.FromResult(JsonResponse(new
                {
                    accepted,
                    rejected = Array.Empty<object>(),
                    serverTime = "2026-12-06T10:00:00.000Z"
                }));
            }

            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new
                {
                    serverTime = "2026-12-06T10:00:01.000Z",
                    changes = new
                    {
                        titles = new[]
                        {
                            new { id = serverTitleId, type = "movie", name = "Old Server Movie", year = 2020, provider = "tmdb", providerId = "500" }
                        },
                        logs = new[]
                        {
                            new
                            {
                                id = serverLogId,
                                titleId = serverTitleId,
                                status = "DONE",
                                note = "기존 서버 기록",
                                watchedAt = "2026-11-01T12:00:00.000Z",
                                createdAt = "2026-11-01T12:00:00.000Z",
                                updatedAt = "2026-11-01T12:00:00.000Z",
                                revision = 1,
                                origin = "LOG"
                            }
                        }
                    }
                }));
            }

            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        var dbPath = NewTempDbPath("offline_reinstall");
        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with { BaseUrl = "https://mock.ottline.test" });

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);

            // Offline startup sync fails without registering a new anonymous account
            var (offlineSync1, _) = await repo.SyncAllAsync();
            Assert.False(offlineSync1);
            Assert.Equal(userId, repo.GetSettings().UserId);
            Assert.Equal(deviceId, repo.GetSettings().DeviceId);

            // User creates & edits a log while offline
            var offlineTitle = TitleFallback.BuildManualVideoMetadata("Offline Reinstall Film", TitleType.movie, 2025);
            var created = repo.SaveLogLocalFirst(offlineTitle, LogStatus.IN_PROGRESS, null, "2026-12-06", note: "1차 메모");
            var edited = repo.SaveLogLocalFirst(offlineTitle, LogStatus.DONE, RecordFeeling.SATISFIED, "2026-12-06", note: "2차 수정 메모");
            Assert.Equal(created.Id, edited.Id);
            Assert.Equal(2, repo.GetHistoryForTitle(edited.TitleId).Count);
            Assert.True(repo.GetPendingOutboxCount() > 0);

            var (offlineSync2, _) = await repo.SyncAllAsync();
            Assert.False(offlineSync2);
            Assert.DoesNotContain(handler.Requests, r => r.PathAndQuery == "/api/auth/register");

            // Network comes back online -> pushes offline outbox under restored userId, then runs since=null full pull
            isOnline = true;
            var (onlineSync, _) = await repo.SyncAllAsync();
            Assert.True(onlineSync);
            Assert.Equal(0, repo.GetPendingOutboxCount());
            Assert.Equal("2026-12-06T10:00:01.000Z", repo.GetSettings().LastSyncCursor);
            Assert.Null(db.GetAppSetting($"sync_force_full_pull:{userId}"));

            // Both server record and offline-edited record exist together cleanly
            var logs = repo.GetAllLogs();
            Assert.Equal(2, logs.Count);
            Assert.Contains(logs, l => l.Id == serverLogId && l.Note == "기존 서버 기록");
            Assert.Contains(logs, l => l.Note == "2차 수정 메모");
            Assert.DoesNotContain(handler.Requests, r => r.PathAndQuery == "/api/auth/register");

            // Full pull ran without ?since= even though local DB already had the offline log
            var onlinePull = handler.Requests.Last(r => r.Method == HttpMethod.Get && r.PathAndQuery.StartsWith("/api/sync/pull", StringComparison.Ordinal));
            Assert.Equal("/api/sync/pull", onlinePull.PathAndQuery);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task RevokedDevice401_StopsAutoSync_PreservesOutboxAndVault_AndReconnectsOnlyOnUserConfirmWithoutOldUserId()
    {
        var userId = "33333333-4444-4555-8666-777777777777";
        var revokedDeviceId = "cccccccc-dddd-4eee-8fff-000000000001";
        var newDeviceId = "dddddddd-eeee-4fff-8000-111111111112";
        var savedCode = "OLDCD123";
        var manualCode = "NEWCD789";

        var vault = new InMemoryDeviceVaultStore();
        Assert.True(vault.WriteLocalDeviceCredential(userId, revokedDeviceId, savedCode));

        var pairMode = "404"; // "404" -> "network" -> "ok"
        var handler = new StubHttpHandler((req, body, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;

            if (req.Method == HttpMethod.Post && path == "/api/auth/pair")
            {
                // Verify reconnect pair NEVER sends oldUserId or revoked X-Device-Id / X-User-Id headers
                Assert.False(req.Headers.Contains("X-Device-Id"));
                Assert.False(req.Headers.Contains("X-User-Id"));
                using var doc = JsonDocument.Parse(body ?? "{}");
                Assert.False(doc.RootElement.TryGetProperty("oldUserId", out var _ignoredOldUserId));
                var sentCode = doc.RootElement.GetProperty("code").GetString();

                if (pairMode == "404")
                {
                    return Task.FromResult(JsonResponse(new { error = "not_found" }, HttpStatusCode.NotFound));
                }
                if (pairMode == "network")
                {
                    throw new HttpRequestException("Temporary network drop");
                }
                Assert.Equal(manualCode, sentCode);
                return Task.FromResult(JsonResponse(new
                {
                    userId,
                    deviceId = newDeviceId,
                    pairingCode = manualCode
                }));
            }

            // Revoked device gets 401 on push/pull; newly issued device succeeds
            var reqDevice = req.Headers.TryGetValues("X-Device-Id", out var vals) ? vals.FirstOrDefault() : null;
            if (string.Equals(reqDevice, revokedDeviceId, StringComparison.OrdinalIgnoreCase))
            {
                return Task.FromResult(new HttpResponseMessage(HttpStatusCode.Unauthorized));
            }

            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                using var doc = JsonDocument.Parse(body ?? "{}");
                var accepted = doc.RootElement.GetProperty("changes").GetProperty("logs")
                    .EnumerateArray()
                    .Select(e => e.GetProperty("id").GetString()!)
                    .ToList();
                return Task.FromResult(JsonResponse(new
                {
                    accepted,
                    rejected = Array.Empty<object>(),
                    serverTime = "2026-12-06T11:00:00.000Z"
                }));
            }

            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new
                {
                    serverTime = "2026-12-06T11:00:01.000Z",
                    changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() }
                }));
            }

            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        var dbPath = NewTempDbPath("revoked_401");
        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with { BaseUrl = "https://mock.ottline.test" });

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);

            // Queue an unsynced local edit before 401 hits
            var localTitle = TitleFallback.BuildManualVideoMetadata("Unsynced Before Revoke", TitleType.movie, 2026);
            repo.SaveLogLocalFirst(localTitle, LogStatus.DONE, RecordFeeling.SATISFIED, "2026-12-06", note: "보존되어야 할 메모");
            Assert.Equal(1, repo.GetPendingOutboxCount());

            // First sync receives 401 -> enters revoked reconnect state, preserves outbox & vault
            var (sync1Ok, _) = await repo.SyncAllAsync();
            Assert.False(sync1Ok);
            Assert.True(repo.IsRevokedReconnectPending);
            Assert.Equal(1, repo.GetPendingOutboxCount());
            Assert.NotNull(vault.RawRecord);
            Assert.Equal(revokedDeviceId, vault.RawRecord!.DeviceId);

            // Subsequent automatic SyncAllAsync and EnsureRegisteredAsync MUST make 0 network requests
            var countAfter401 = handler.Requests.Count;
            var (sync2Ok, _) = await repo.SyncAllAsync();
            await repo.EnsureRegisteredAsync();
            Assert.False(sync2Ok);
            Assert.Equal(countAfter401, handler.Requests.Count);
            Assert.DoesNotContain(handler.Requests, r => r.PathAndQuery == "/api/auth/register");

            // User confirms reconnect but saved code returns 404 -> NOT treated as deletion; preserves vault & outbox
            var res404 = await repo.ConfirmRevokedDeviceReconnectAsync();
            Assert.Equal(PairReconnectOutcome.InvalidOrExpiredCode, res404.Outcome);
            Assert.True(repo.IsRevokedReconnectPending);
            Assert.True(repo.GetRevokedReconnectState()!.CodeRejected);
            Assert.Equal(1, repo.GetPendingOutboxCount());
            Assert.NotNull(vault.RawRecord);

            // Network failure during manual code reconnect also preserves everything
            pairMode = "network";
            var resNet = await repo.ConfirmRevokedDeviceReconnectAsync(manualCode);
            Assert.Equal(PairReconnectOutcome.NetworkError, resNet.Outcome);
            Assert.True(repo.IsRevokedReconnectPending);
            Assert.Equal(1, repo.GetPendingOutboxCount());
            Assert.NotNull(vault.RawRecord);

            // Valid manual code reconnects -> issues new deviceId, updates vault, pushes outbox & runs full pull
            pairMode = "ok";
            var resOk = await repo.ConfirmRevokedDeviceReconnectAsync(manualCode);
            Assert.True(resOk.IsSuccess);
            Assert.False(repo.IsRevokedReconnectPending);
            Assert.Equal(newDeviceId, repo.GetSettings().DeviceId);
            Assert.Equal(manualCode, repo.GetSettings().RecoveryCode);
            Assert.Equal(newDeviceId, vault.RawRecord!.DeviceId);
            Assert.Equal(manualCode, vault.RawRecord.PairingCode);
            Assert.Equal(0, repo.GetPendingOutboxCount());
            Assert.Equal("2026-12-06T11:00:01.000Z", repo.GetSettings().LastSyncCursor);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public void LocalReset_DeletesVaultAndSuppressesAutoRestoreOnRestart_WithoutDeletingServerAccount()
    {
        var userId = "44444444-5555-4666-8777-888888888888";
        var deviceId = "eeeeeeee-ffff-4000-8111-222222222222";
        var dbPath = NewTempDbPath("local_reset");
        var vault = new InMemoryDeviceVaultStore();
        var handler = new StubHttpHandler((_, _, _) => Task.FromResult(JsonResponse(new { ok = true })));

        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userId,
                DeviceId = deviceId,
                RecoveryCode = "KEEP1234",
                Locale = "ko"
            });

            using (var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault))
            {
                repo.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("Local Only Test", TitleType.movie, 2024), LogStatus.DONE, null, "2026-12-06");
                Assert.Single(repo.GetAllLogs());
                Assert.NotNull(vault.RawRecord);

                // Reset local device only
                repo.ResetLocalDeviceSession();

                Assert.Empty(repo.GetAllLogs());
                Assert.Null(repo.GetSettings().UserId);
                Assert.Null(repo.GetSettings().RecoveryCode);
                Assert.Null(vault.RawRecord);
                Assert.Equal("1", db.GetAppSetting(OttlineRepository.LocalResetSuppressedKey));
                Assert.DoesNotContain(handler.Requests, r => r.PathAndQuery == "/api/auth/account");
            }

            // Even if vault somehow had a stale entry, local_reset_suppressed prevents auto-restore on restart
            vault.WriteLocalDeviceCredential(userId, deviceId, "KEEP1234");
            using (var restarted = new OttlineRepository(new OttlineDatabase(dbPath), new OttlineApiClient(new HttpClient(handler)), vault))
            {
                Assert.Null(restarted.GetSettings().UserId);
                Assert.Empty(restarted.GetAllLogs());
            }
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task ServerAccountDelete_PreservesVaultAndSqliteOnFailure_DeletesBothOnlyOn2xx()
    {
        var userId = "55555555-6666-4777-8888-999999999999";
        var deviceId = "ffffffff-0000-4111-8222-333333333333";
        var dbPath = NewTempDbPath("server_delete");
        var vault = new InMemoryDeviceVaultStore();
        var deleteMode = "500"; // "500" -> "network" -> "200"

        var handler = new StubHttpHandler((req, _, _) =>
        {
            if (req.Method == HttpMethod.Delete && req.RequestUri?.PathAndQuery == "/api/auth/account")
            {
                return deleteMode switch
                {
                    "500" => Task.FromResult(new HttpResponseMessage(HttpStatusCode.InternalServerError)),
                    "network" => throw new HttpRequestException("Offline during delete"),
                    _ => Task.FromResult(JsonResponse(new { deleted = true }, HttpStatusCode.OK))
                };
            }
            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userId,
                DeviceId = deviceId,
                RecoveryCode = "DEL12345"
            });

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);
            repo.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("Keep Until 2xx", TitleType.movie, 2025), LogStatus.DONE, null, "2026-12-06");
            Assert.NotNull(vault.RawRecord);

            // Revoked 401 pending state -> DeleteServerAccountAsync refuses without touching SQLite or vault
            db.SetAppSetting(
                OttlineRepository.AuthRevokedReconnectPendingKey,
                JsonSerializer.Serialize(new RevokedReconnectState(userId, deviceId, "2026-12-06T00:00:00Z"))
            );
            var resRevoked = await repo.DeleteServerAccountAsync();
            Assert.Equal(ServerAccountDeleteOutcome.HttpError, resRevoked.Outcome);
            Assert.Equal(401, resRevoked.StatusCode);
            Assert.Single(repo.GetAllLogs());
            Assert.Equal(userId, repo.GetSettings().UserId);
            Assert.NotNull(vault.RawRecord);
            db.SetAppSetting(OttlineRepository.AuthRevokedReconnectPendingKey, null);

            // 500 server error -> BOTH SQLite and vault stay 100% intact
            var res500 = await repo.DeleteServerAccountAsync();
            Assert.Equal(ServerAccountDeleteOutcome.HttpError, res500.Outcome);
            Assert.Single(repo.GetAllLogs());
            Assert.Equal(userId, repo.GetSettings().UserId);
            Assert.NotNull(vault.RawRecord);

            // Network error -> BOTH SQLite and vault stay 100% intact
            deleteMode = "network";
            var resNet = await repo.DeleteServerAccountAsync();
            Assert.Equal(ServerAccountDeleteOutcome.NetworkError, resNet.Outcome);
            Assert.Single(repo.GetAllLogs());
            Assert.Equal(userId, repo.GetSettings().UserId);
            Assert.NotNull(vault.RawRecord);

            // 200 OK -> BOTH SQLite and vault are wiped
            deleteMode = "200";
            var resOk = await repo.DeleteServerAccountAsync();
            Assert.True(resOk.IsSuccess);
            Assert.Empty(repo.GetAllLogs());
            Assert.Null(repo.GetSettings().UserId);
            Assert.Null(vault.RawRecord);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task SingleDeviceRecoveryHint_ShowsOnceForSingleDeviceAndHidesWhenMultiDeviceOrDismissed()
    {
        var userId = "66666666-7777-4888-8999-aaaaaaaaaaaa";
        var deviceId = "11111111-0000-4111-8222-333333333333";
        var dbPath1 = NewTempDbPath("hint_single");
        var dbPath2 = NewTempDbPath("hint_multi");

        try
        {
            // Scenario A: 1 connected device -> shows once, then never again after dismissal
            var singleHandler = new StubHttpHandler((req, body, _) =>
            {
                var path = req.RequestUri?.PathAndQuery ?? string.Empty;
                if (req.Method == HttpMethod.Post && path == "/api/sync/push")
                {
                    using var doc = JsonDocument.Parse(body ?? "{}");
                    var accepted = doc.RootElement.GetProperty("changes").GetProperty("logs")
                        .EnumerateArray().Select(e => e.GetProperty("id").GetString()!).ToList();
                    return Task.FromResult(JsonResponse(new { accepted, rejected = Array.Empty<object>(), serverTime = "2026-12-06T12:00:00.000Z" }));
                }
                if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
                {
                    return Task.FromResult(JsonResponse(new { serverTime = "2026-12-06T12:00:01.000Z", changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() } }));
                }
                if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
                {
                    return Task.FromResult(JsonResponse(new { devices = new[] { new { id = deviceId, os = "Windows", browser = "App", isCurrent = true } } }));
                }
                return Task.FromResult(JsonResponse(new { userId, pairingCode = "SOLO1234" }));
            });

            var db1 = new OttlineDatabase(dbPath1);
            db1.SaveSettings(db1.LoadSettings() with { BaseUrl = "https://mock.ottline.test", UserId = userId, DeviceId = deviceId, RecoveryCode = "SOLO1234" });
            using var repo1 = new OttlineRepository(db1, new OttlineApiClient(new HttpClient(singleHandler)), new InMemoryDeviceVaultStore());

            Assert.False(repo1.ShouldShowSingleDeviceRecoveryHint());
            repo1.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("Solo Movie", TitleType.movie, 2025), LogStatus.DONE, null, "2026-12-06");
            var (ok1, _) = await repo1.SyncAllAsync();
            Assert.True(ok1);
            Assert.True(repo1.ShouldShowSingleDeviceRecoveryHint());

            // Once dismissed/saved, subsequent log saves and syncs must NEVER re-show the hint
            repo1.MarkSingleDeviceRecoveryHintHandled();
            Assert.False(repo1.ShouldShowSingleDeviceRecoveryHint());
            repo1.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("Second Movie", TitleType.movie, 2026), LogStatus.DONE, null, "2026-12-06");
            await repo1.SyncAllAsync();
            Assert.False(repo1.ShouldShowSingleDeviceRecoveryHint());

            // Scenario B: 2 connected devices -> never shows single-device recovery hint
            var multiHandler = new StubHttpHandler((req, body, _) =>
            {
                var path = req.RequestUri?.PathAndQuery ?? string.Empty;
                if (req.Method == HttpMethod.Post && path == "/api/sync/push")
                {
                    using var doc = JsonDocument.Parse(body ?? "{}");
                    var accepted = doc.RootElement.GetProperty("changes").GetProperty("logs")
                        .EnumerateArray().Select(e => e.GetProperty("id").GetString()!).ToList();
                    return Task.FromResult(JsonResponse(new { accepted, rejected = Array.Empty<object>(), serverTime = "2026-12-06T12:00:00.000Z" }));
                }
                if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
                {
                    return Task.FromResult(JsonResponse(new { serverTime = "2026-12-06T12:00:01.000Z", changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() } }));
                }
                if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
                {
                    return Task.FromResult(JsonResponse(new
                    {
                        devices = new[]
                        {
                            new { id = deviceId, os = "Windows", browser = "App", isCurrent = true },
                            new { id = "22222222-0000-4111-8222-333333333333", os = "Android", browser = "App", isCurrent = false }
                        }
                    }));
                }
                return Task.FromResult(JsonResponse(new { userId, pairingCode = "MULT1234" }));
            });

            var db2 = new OttlineDatabase(dbPath2);
            db2.SaveSettings(db2.LoadSettings() with { BaseUrl = "https://mock.ottline.test", UserId = userId, DeviceId = deviceId, RecoveryCode = "MULT1234" });
            using var repo2 = new OttlineRepository(db2, new OttlineApiClient(new HttpClient(multiHandler)), new InMemoryDeviceVaultStore());
            repo2.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("Multi Movie", TitleType.movie, 2025), LogStatus.DONE, null, "2026-12-06");
            var (ok2, _) = await repo2.SyncAllAsync();
            Assert.True(ok2);
            Assert.False(repo2.ShouldShowSingleDeviceRecoveryHint());
        }
        finally
        {
            CleanupDb(dbPath1);
            CleanupDb(dbPath2);
        }
    }

    [Fact]
    public void OttlineStrings_ProvidesKoAndEnParityForReconnectAndBackupHintCopy()
    {
        var ko = OttlineStrings.ForLocale("ko");
        var en = OttlineStrings.ForLocale("en");

        Assert.Equal("이전에 남긴 타임라인을 찾았어요", ko.ReconnectModalTitle);
        Assert.Equal("이전 기록 이어보기", ko.ReconnectContinueButton);
        Assert.Equal("새로 시작하기", ko.ReconnectStartFreshButton);
        Assert.Equal("네트워크가 연결되면 이전 기록을 불러올 수 있어요.", ko.ReconnectOfflineNotice);

        Assert.Equal("Found your previous timeline", en.ReconnectModalTitle);
        Assert.Equal("Continue my timeline", en.ReconnectContinueButton);
        Assert.Equal("Start fresh on this device", en.ReconnectStartFreshButton);
        Assert.Equal("Your previous records can load once you’re back online.", en.ReconnectOfflineNotice);

        Assert.False(string.IsNullOrWhiteSpace(ko.SingleDeviceHintTitle));
        Assert.False(string.IsNullOrWhiteSpace(en.SingleDeviceHintTitle));
    }

    [Fact]
    public async Task RevokedDeviceReconnect_KeepsSyncPendingWhenPushOrPullFailsAndRetriesWithSameNewDeviceId()
    {
        var userId = "77777777-8888-4999-8aaa-bbbbbbbbbbbb";
        var revokedDeviceId = "10000000-0000-4000-8000-000000000001";
        var newDeviceId = "20000000-0000-4000-8000-000000000002";
        var pairingCode = "SYNC2026";
        var serverTitleId = "30000000-0000-4000-8000-000000000003";
        var serverLogId = "40000000-0000-4000-8000-000000000004";

        var vault = new InMemoryDeviceVaultStore();
        Assert.True(vault.WriteLocalDeviceCredential(userId, revokedDeviceId, pairingCode));

        var pairCalls = 0;
        var pushShouldFail = true;
        var pullShouldFail = true;
        var pullIncludeServerTime = false;

        var handler = new StubHttpHandler((req, body, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;

            if (req.Method == HttpMethod.Post && path == "/api/auth/pair")
            {
                pairCalls++;
                return Task.FromResult(JsonResponse(new
                {
                    userId,
                    deviceId = newDeviceId,
                    pairingCode
                }));
            }

            var reqDevice = req.Headers.TryGetValues("X-Device-Id", out var vals) ? vals.FirstOrDefault() : null;
            if (string.Equals(reqDevice, revokedDeviceId, StringComparison.OrdinalIgnoreCase))
            {
                return Task.FromResult(new HttpResponseMessage(HttpStatusCode.Unauthorized));
            }

            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                Assert.Equal(newDeviceId, reqDevice);
                if (pushShouldFail)
                {
                    throw new HttpRequestException("Push failed right after pair");
                }
                using var doc = JsonDocument.Parse(body ?? "{}");
                var accepted = doc.RootElement.GetProperty("changes").GetProperty("logs")
                    .EnumerateArray().Select(e => e.GetProperty("id").GetString()!).ToList();
                return Task.FromResult(JsonResponse(new
                {
                    accepted,
                    rejected = Array.Empty<object>(),
                    serverTime = "2026-12-06T13:00:00.000Z"
                }));
            }

            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                Assert.Equal(newDeviceId, reqDevice);
                if (pullShouldFail)
                {
                    throw new HttpRequestException("Full pull failed after push");
                }
                if (!pullIncludeServerTime)
                {
                    return Task.FromResult(JsonResponse(new
                    {
                        changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() }
                    }));
                }
                return Task.FromResult(JsonResponse(new
                {
                    serverTime = "2026-12-06T13:00:05.000Z",
                    changes = new
                    {
                        titles = new[] { new { id = serverTitleId, type = "movie", name = "Recovered Film", year = 2024, provider = "tmdb", providerId = "909" } },
                        logs = new[]
                        {
                            new
                            {
                                id = serverLogId,
                                titleId = serverTitleId,
                                status = "DONE",
                                note = "재연결 풀풀 복원",
                                watchedAt = "2026-12-01T12:00:00.000Z",
                                createdAt = "2026-12-01T12:00:00.000Z",
                                updatedAt = "2026-12-01T12:00:00.000Z",
                                revision = 1,
                                origin = "LOG"
                            }
                        }
                    }
                }));
            }

            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        var dbPath = NewTempDbPath("reconnect_retry");
        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with { BaseUrl = "https://mock.ottline.test" });

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);
            repo.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("Local Edit Pending", TitleType.movie, 2026), LogStatus.DONE, null, "2026-12-06");
            Assert.Equal(1, repo.GetPendingOutboxCount());

            // Step 1: 401 marks revoked
            var (sync0, _) = await repo.SyncAllAsync();
            Assert.False(sync0);
            Assert.True(repo.IsRevokedReconnectPending);

            // Step 2: User confirms -> pair succeeds (newDeviceId), but push fails -> PairedSyncPending (NOT Paired!)
            var attempt1 = await repo.ConfirmRevokedDeviceReconnectAsync();
            Assert.Equal(PairReconnectOutcome.PairedSyncPending, attempt1.Outcome);
            Assert.False(attempt1.IsSuccess);
            Assert.Equal(1, pairCalls);
            Assert.False(repo.IsRevokedReconnectPending);
            Assert.True(repo.IsReconnectSyncPending);
            Assert.True(repo.HasPendingDeviceRecovery);
            Assert.Equal(newDeviceId, repo.GetSettings().DeviceId);
            Assert.Equal(1, repo.GetPendingOutboxCount());

            // Step 3: Push succeeds, pull fails -> MUST NOT call /api/auth/pair again, stays PairedSyncPending
            pushShouldFail = false;
            var attempt2 = await repo.ConfirmRevokedDeviceReconnectAsync();
            Assert.Equal(PairReconnectOutcome.PairedSyncPending, attempt2.Outcome);
            Assert.Equal(1, pairCalls);
            Assert.Equal(0, repo.GetPendingOutboxCount());
            Assert.True(repo.IsReconnectSyncPending);
            Assert.Equal("1", db.GetAppSetting($"sync_force_full_pull:{userId}"));

            // Step 4: Pull succeeds without serverTime -> stays PairedSyncPending until valid serverTime commits
            pullShouldFail = false;
            var attempt3 = await repo.ConfirmRevokedDeviceReconnectAsync();
            Assert.Equal(PairReconnectOutcome.PairedSyncPending, attempt3.Outcome);
            Assert.Equal(1, pairCalls);
            Assert.True(repo.IsReconnectSyncPending);
            Assert.Null(repo.GetSettings().LastSyncCursor);

            // Step 5: Pull succeeds with valid serverTime -> completes recovery using the SAME newDeviceId!
            pullIncludeServerTime = true;
            var attempt4 = await repo.ConfirmRevokedDeviceReconnectAsync();
            Assert.Equal(PairReconnectOutcome.Paired, attempt4.Outcome);
            Assert.True(attempt4.IsSuccess);
            Assert.Equal(1, pairCalls);
            Assert.False(repo.IsReconnectSyncPending);
            Assert.False(repo.HasPendingDeviceRecovery);
            Assert.Equal("2026-12-06T13:00:05.000Z", repo.GetSettings().LastSyncCursor);
            Assert.Equal(2, repo.GetAllLogs().Count);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task TransientVaultReadFailure_PreservesOriginalVault_BuffersLocalEdits_AndSyncsToOriginalAccountOnceReadable()
    {
        var origUserId = "88888888-1111-4222-8333-444444444444";
        var origDeviceId = "aaaaaaaa-1111-4222-8333-555555555555";
        var origCode = "ORIG9999";
        var serverTitleId = "99999999-aaaa-4bbb-8ccc-dddddddddddd";
        var serverLogId = "99999999-bbbb-4ccc-8ddd-eeeeeeeeeeee";

        // Variant A: Transient read failure at startup + first sync, recovers within same session
        var vaultA = new InMemoryDeviceVaultStore();
        Assert.True(vaultA.WriteLocalDeviceCredential(origUserId, origDeviceId, origCode));
        vaultA.FailNextReadsCount = 2; // Fails startup read AND first SyncAllAsync probe

        var pushedUserIdsA = new List<string>();
        var handlerA = new StubHttpHandler((req, body, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/auth/register")
            {
                return Task.FromResult(JsonResponse(new
                {
                    userId = "ffffffff-ffff-4fff-8fff-ffffffffffff",
                    deviceId = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee",
                    pairingCode = "ORPHAN00"
                }));
            }
            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                if (req.Headers.TryGetValues("X-User-Id", out var uVals))
                {
                    pushedUserIdsA.Add(uVals.First());
                }
                using var doc = JsonDocument.Parse(body ?? "{}");
                var accepted = doc.RootElement.GetProperty("changes").GetProperty("logs")
                    .EnumerateArray().Select(e => e.GetProperty("id").GetString()!).ToList();
                return Task.FromResult(JsonResponse(new
                {
                    accepted,
                    rejected = Array.Empty<object>(),
                    serverTime = "2026-12-06T14:00:00.000Z"
                }));
            }
            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new
                {
                    serverTime = "2026-12-06T14:00:01.000Z",
                    changes = new
                    {
                        titles = new[] { new { id = serverTitleId, type = "movie", name = "Existing Server Movie", year = 2023, provider = "tmdb", providerId = "777" } },
                        logs = new[]
                        {
                            new
                            {
                                id = serverLogId,
                                titleId = serverTitleId,
                                status = "DONE",
                                note = "원래 계정 서버 기록",
                                watchedAt = "2026-12-01T12:00:00.000Z",
                                createdAt = "2026-12-01T12:00:00.000Z",
                                updatedAt = "2026-12-01T12:00:00.000Z",
                                revision = 1,
                                origin = "LOG"
                            }
                        }
                    }
                }));
            }
            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        var dbPathA = NewTempDbPath("vault_read_fail_a");
        var dbPathB = NewTempDbPath("vault_read_fail_b");
        try
        {
            var dbA = new OttlineDatabase(dbPathA);
            dbA.SaveSettings(dbA.LoadSettings() with { BaseUrl = "https://mock.ottline.test" });

            using (var repoA = new OttlineRepository(dbA, new OttlineApiClient(new HttpClient(handlerA)), vaultA))
            {
                Assert.True(repoA.IsVaultReadDeferred);
                Assert.Null(repoA.GetSettings().UserId);

                // User saves a local record while vault read failed
                var draftTitle = TitleFallback.BuildManualVideoMetadata("Buffered During Vault Fail", TitleType.movie, 2026);
                repoA.SaveLogLocalFirst(draftTitle, LogStatus.DONE, RecordFeeling.SATISFIED, "2026-12-06", note: "금고 실패 중 작성");
                Assert.Equal(1, repoA.GetPendingOutboxCount());

                // First sync while vault STILL fails -> MUST NOT call /register, MUST NOT overwrite vault!
                var (syncFailOk, _) = await repoA.SyncAllAsync();
                Assert.False(syncFailOk);
                await repoA.EnsureRegisteredAsync();
                Assert.DoesNotContain(handlerA.Requests, r => r.PathAndQuery == "/api/auth/register");
                Assert.Equal(origUserId, vaultA.RawRecord!.UserId);
                Assert.Equal(origDeviceId, vaultA.RawRecord.DeviceId);
                Assert.Equal(1, repoA.GetPendingOutboxCount());

                // Vault becomes readable again -> restores original account, pushes buffered edit to origUserId, runs since=null full pull
                var (syncRecoveredOk, _) = await repoA.SyncAllAsync();
                Assert.True(syncRecoveredOk);
                Assert.False(repoA.IsVaultReadDeferred);
                Assert.DoesNotContain(handlerA.Requests, r => r.PathAndQuery == "/api/auth/register");
                Assert.Equal(origUserId, repoA.GetSettings().UserId);
                Assert.Equal(origDeviceId, repoA.GetSettings().DeviceId);
                Assert.Equal(origUserId, vaultA.RawRecord!.UserId);
                Assert.Single(pushedUserIdsA);
                Assert.Equal(origUserId, pushedUserIdsA[0]);
                Assert.Equal(0, repoA.GetPendingOutboxCount());
                Assert.Equal(2, repoA.GetAllLogs().Count);
                Assert.Equal("2026-12-06T14:00:01.000Z", repoA.GetSettings().LastSyncCursor);
            }

            // Variant B: First startup read fails -> local edit saved -> app restarts when vault is readable -> restores & syncs to origUserId
            var vaultB = new InMemoryDeviceVaultStore();
            Assert.True(vaultB.WriteLocalDeviceCredential(origUserId, origDeviceId, origCode));
            vaultB.FailNextReadsCount = 1; // Fails only startup #1 read

            var dbB1 = new OttlineDatabase(dbPathB);
            dbB1.SaveSettings(dbB1.LoadSettings() with { BaseUrl = "https://mock.ottline.test" });
            using (var repoB1 = new OttlineRepository(dbB1, new OttlineApiClient(new HttpClient(handlerA)), vaultB))
            {
                Assert.True(repoB1.IsVaultReadDeferred);
                repoB1.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("Restart Buffered Movie", TitleType.movie, 2026), LogStatus.DONE, null, "2026-12-06", note: "재시작 후 전송될 기록");
            }

            // App restart: vault is now readable -> binds buffered edit to original account without registering a new account
            using (var repoB2 = new OttlineRepository(new OttlineDatabase(dbPathB), new OttlineApiClient(new HttpClient(handlerA)), vaultB))
            {
                Assert.False(repoB2.IsVaultReadDeferred);
                Assert.Equal(origUserId, repoB2.GetSettings().UserId);
                Assert.Equal(origDeviceId, repoB2.GetSettings().DeviceId);
                Assert.Equal(1, repoB2.GetPendingOutboxCount());

                var (restartSyncOk, _) = await repoB2.SyncAllAsync();
                Assert.True(restartSyncOk);
                Assert.DoesNotContain(handlerA.Requests, r => r.PathAndQuery == "/api/auth/register");
                Assert.Equal(0, repoB2.GetPendingOutboxCount());
                Assert.Equal(2, repoB2.GetAllLogs().Count);
            }
        }
        finally
        {
            CleanupDb(dbPathA);
            CleanupDb(dbPathB);
        }
    }

    [Fact]
    public async Task ReconnectOrRecovery_RejectedEditWithTitleMissing_RequiresPostPushFullPullWithValidServerTimeAcrossRetryAndRestart()
    {
        var userId = "aaaaaaaa-2222-4333-8444-555555555555";
        var revokedDeviceId = "11111111-2222-4333-8444-000000000001";
        var newDeviceId = "22222222-3333-4444-8555-000000000002";
        var pairingCode = "RTRY2026";
        var serverTitleId = "33333333-4444-4555-8666-000000000003";
        var serverLogId = "44444444-5555-4666-8777-000000000004";

        var vault = new InMemoryDeviceVaultStore();
        Assert.True(vault.WriteLocalDeviceCredential(userId, revokedDeviceId, pairingCode));

        var pairCalls = 0;
        var rejectWithTitleMissing = true;
        var pullServerTime = "2026-12-06T14:00:00.000Z";
        var pullPaths = new List<string>();
        var pushDevices = new List<string>();

        var handler = new StubHttpHandler((req, body, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/auth/pair")
            {
                pairCalls++;
                return Task.FromResult(JsonResponse(new { userId, deviceId = newDeviceId, pairingCode }));
            }

            var reqDevice = req.Headers.TryGetValues("X-Device-Id", out var vals) ? vals.FirstOrDefault() : null;
            if (string.Equals(reqDevice, revokedDeviceId, StringComparison.OrdinalIgnoreCase))
            {
                return Task.FromResult(new HttpResponseMessage(HttpStatusCode.Unauthorized));
            }

            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                if (!string.IsNullOrWhiteSpace(reqDevice)) pushDevices.Add(reqDevice);
                using var doc = JsonDocument.Parse(body ?? "{}");
                var ids = doc.RootElement.GetProperty("changes").GetProperty("logs")
                    .EnumerateArray().Select(e => e.GetProperty("id").GetString()!).ToList();

                if (rejectWithTitleMissing)
                {
                    return Task.FromResult(JsonResponse(new
                    {
                        accepted = Array.Empty<string>(),
                        rejected = ids.Select(id => new { id, reason = "title_missing" }).ToArray(),
                        serverTime = "2026-12-06T14:00:00.000Z"
                    }));
                }

                return Task.FromResult(JsonResponse(new
                {
                    accepted = ids,
                    rejected = Array.Empty<object>(),
                    serverTime = "2026-12-06T14:05:00.000Z"
                }));
            }

            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                pullPaths.Add(path);
                return Task.FromResult(JsonResponse(new
                {
                    serverTime = pullServerTime,
                    changes = new
                    {
                        titles = new[] { new { id = serverTitleId, type = "movie", name = "Server Record", year = 2024, provider = "tmdb", providerId = "404" } },
                        logs = new[]
                        {
                            new
                            {
                                id = serverLogId,
                                titleId = serverTitleId,
                                status = "DONE",
                                note = "서버 기존 기록",
                                watchedAt = "2026-12-01T12:00:00.000Z",
                                createdAt = "2026-12-01T12:00:00.000Z",
                                updatedAt = "2026-12-01T12:00:00.000Z",
                                revision = 1,
                                origin = "LOG"
                            }
                        }
                    }
                }));
            }

            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        var dbPath = NewTempDbPath("title_missing_full_pull");
        try
        {
            var db1 = new OttlineDatabase(dbPath);
            db1.SaveSettings(db1.LoadSettings() with { BaseUrl = "https://mock.ottline.test" });

            using (var repo1 = new OttlineRepository(db1, new OttlineApiClient(new HttpClient(handler)), vault))
            {
                repo1.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("Rejected First Push", TitleType.movie, 2026), LogStatus.DONE, null, "2026-12-06", note: "재전송 후 풀풀 필요");

                // 401 marks revoked
                var (sync401, _) = await repo1.SyncAllAsync();
                Assert.False(sync401);
                Assert.True(repo1.IsRevokedReconnectPending);

                // Attempt 1: pair succeeds (newDeviceId), push rejects with "title_missing", pull #1 succeeds with valid serverTime
                // MUST NOT clear sync_force_full_pull or commit LastSyncCursor while rejected edit remains!
                var attempt1 = await repo1.ConfirmRevokedDeviceReconnectAsync();
                Assert.Equal(PairReconnectOutcome.PairedSyncPending, attempt1.Outcome);
                Assert.False(attempt1.IsSuccess);
                Assert.Equal(1, pairCalls);
                Assert.Equal(newDeviceId, repo1.GetSettings().DeviceId);
                Assert.Equal(1, repo1.GetPendingOutboxCount());
                Assert.Null(repo1.GetSettings().LastSyncCursor);
                Assert.Equal("1", db1.GetAppSetting($"sync_force_full_pull:{userId}"));
                Assert.True(repo1.IsReconnectSyncPending);
            }

            // Simulate app restart before retrying: MUST keep newDeviceId and pending reconnect state
            using (var repo2 = new OttlineRepository(new OttlineDatabase(dbPath), new OttlineApiClient(new HttpClient(handler)), vault))
            {
                Assert.Equal(newDeviceId, repo2.GetSettings().DeviceId);
                Assert.False(repo2.IsRevokedReconnectPending);
                Assert.True(repo2.IsReconnectSyncPending);
                Assert.True(repo2.HasPendingDeviceRecovery);

                // Attempt 2: Push now succeeds, pull #2 runs WITHOUT ?since=, but server returns invalid serverTime ("bad-clock")
                rejectWithTitleMissing = false;
                pullServerTime = "bad-clock";
                var attempt2 = await repo2.ConfirmRevokedDeviceReconnectAsync();
                Assert.Equal(PairReconnectOutcome.PairedSyncPending, attempt2.Outcome);
                Assert.False(attempt2.IsSuccess);
                Assert.Equal(1, pairCalls); // Never re-paired across retry or app restart
                Assert.Equal(0, repo2.GetPendingOutboxCount());
                Assert.Null(repo2.GetSettings().LastSyncCursor);
                Assert.True(repo2.IsReconnectSyncPending);
                Assert.Equal("/api/sync/pull", pullPaths[^1]); // Full pull without ?since=

                // Attempt 3: Final post-push full pull returns valid ISO-8601 serverTime -> completes recovery!
                pullServerTime = "2026-12-06T14:05:01.000Z";
                var attempt3 = await repo2.ConfirmRevokedDeviceReconnectAsync();
                Assert.Equal(PairReconnectOutcome.Paired, attempt3.Outcome);
                Assert.True(attempt3.IsSuccess);
                Assert.Equal(1, pairCalls);
                Assert.False(repo2.IsReconnectSyncPending);
                Assert.False(repo2.HasPendingDeviceRecovery);
                Assert.Equal("2026-12-06T14:05:01.000Z", repo2.GetSettings().LastSyncCursor);
                Assert.Equal(2, repo2.GetAllLogs().Count);
                Assert.All(pullPaths, p => Assert.Equal("/api/sync/pull", p));
                Assert.All(pushDevices, d => Assert.Equal(newDeviceId, d));
            }
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task ServerTimeWith10FractionalDigits_PreservesPendingFullPullAndExistingCursorUntilValidTimestamp()
    {
        var userId = "bbbbbbbb-3333-4444-8555-666666666666";
        var deviceId = "33333333-4444-4555-8666-000000000003";
        var pairingCode = "NANO2026";
        var serverTitleId = "55555555-6666-4777-8888-000000000005";
        var serverLogId = "66666666-7777-4888-8999-000000000006";

        var vault = new InMemoryDeviceVaultStore();
        Assert.True(vault.WriteLocalDeviceCredential(userId, deviceId, pairingCode));

        var pullAttempt = 0;
        var pullPaths = new List<string>();
        var handler = new StubHttpHandler((req, _, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                pullAttempt++;
                pullPaths.Add(path);

                var serverTime = pullAttempt switch
                {
                    1 => "2026-12-06T09:00:00.1234567890Z", // 10 fractional digits -> invalid for Java OffsetDateTime
                    2 => "2026-12-06T09:00:00.123456789Z",  // 9 fractional digits -> valid
                    _ => "2026-12-06T09:05:00.1234567890Z"  // 10 fractional digits on incremental sync -> must preserve existing cursor
                };

                return Task.FromResult(JsonResponse(new
                {
                    serverTime,
                    changes = new
                    {
                        titles = new[] { new { id = serverTitleId, type = "movie", name = "Nano Precision Film", year = 2025, provider = "tmdb", providerId = "888" } },
                        logs = new[]
                        {
                            new
                            {
                                id = serverLogId,
                                titleId = serverTitleId,
                                status = "DONE",
                                note = "10자리 소수초 회귀 테스트",
                                watchedAt = "2026-12-06T12:00:00.000Z",
                                createdAt = "2026-12-06T12:00:00.000Z",
                                updatedAt = "2026-12-06T12:00:00.000Z",
                                revision = 1,
                                origin = "LOG"
                            }
                        }
                    }
                }));
            }

            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        var dbPath = NewTempDbPath("nano_10_digits");
        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with { BaseUrl = "https://mock.ottline.test" });

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);

            // Attempt 1 (empty-DB reinstall restore): 10-digit fractional serverTime MUST keep pendingFullPull="1" and null cursor
            var (ok1, _) = await repo.SyncAllAsync();
            Assert.False(ok1);
            Assert.Null(repo.GetSettings().LastSyncCursor);
            Assert.Equal("1", db.GetAppSetting($"sync_force_full_pull:{userId}"));

            // Attempt 2: next request is still full pull (no ?since=), valid 9-digit nanosecond serverTime commits cleanly
            var (ok2, _) = await repo.SyncAllAsync();
            Assert.True(ok2);
            Assert.Equal("2026-12-06T09:00:00.123456789Z", repo.GetSettings().LastSyncCursor);
            Assert.Null(db.GetAppSetting($"sync_force_full_pull:{userId}"));
            Assert.Equal("/api/sync/pull", pullPaths[0]);
            Assert.Equal("/api/sync/pull", pullPaths[1]);

            // Attempt 3 (incremental sync): 10-digit fractional serverTime MUST preserve the existing valid cursor
            var (ok3, _) = await repo.SyncAllAsync();
            Assert.False(ok3);
            Assert.StartsWith("/api/sync/pull?since=", pullPaths[2], StringComparison.Ordinal);
            Assert.Equal("2026-12-06T09:00:00.123456789Z", repo.GetSettings().LastSyncCursor);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }
}
