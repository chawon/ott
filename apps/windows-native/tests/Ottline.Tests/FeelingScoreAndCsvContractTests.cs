using System.Net;
using System.Text;
using System.Text.Json;
using Ottline.App.ViewModels;
using Ottline.Core.Data;
using Ottline.Core.Domain;
using Ottline.Core.Local;
using Ottline.Core.Models;
using Ottline.Core.Remote;
using Xunit;

namespace Ottline.Tests;

[CollectionDefinition("WpfUi", DisableParallelization = true)]
public sealed class WpfUiCollectionDefinition
{
}

[Collection("WpfUi")]
public sealed class FeelingScoreAndCsvContractTests
{
    private static Task RunOnWpfDispatcherIfActiveAsync(Action action)
    {
        var dispatcher = System.Windows.Application.Current?.Dispatcher;
        if (dispatcher != null && !dispatcher.CheckAccess())
        {
            return dispatcher.InvokeAsync(action).Task;
        }
        action();
        return Task.CompletedTask;
    }
    private sealed class StubHttpHandler : HttpMessageHandler
    {
        private readonly Func<HttpRequestMessage, string?, CancellationToken, Task<HttpResponseMessage>> _responder;

        public StubHttpHandler(Func<HttpRequestMessage, string?, CancellationToken, Task<HttpResponseMessage>> responder)
        {
            _responder = responder;
        }

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            var body = request.Content != null
                ? await request.Content.ReadAsStringAsync(cancellationToken).ConfigureAwait(false)
                : null;
            return await _responder(request, body, cancellationToken).ConfigureAwait(false);
        }
    }

    private static HttpResponseMessage JsonResponse(object payload, HttpStatusCode status = HttpStatusCode.OK) =>
        new(status)
        {
            Content = new StringContent(JsonSerializer.Serialize(payload), Encoding.UTF8, "application/json")
        };

    private static string CreateTempDbPath() =>
        Path.Combine(Path.GetTempPath(), $"ottline_275_test_{Guid.NewGuid():N}.db");

    private static void CleanupDb(string dbPath)
    {
        foreach (var suffix in new[] { "", "-wal", "-shm" })
        {
            try
            {
                var p = dbPath + suffix;
                if (File.Exists(p)) File.Delete(p);
            }
            catch
            {
                // Ignore temp cleanup errors
            }
        }
    }

    [Theory]
    [InlineData(null, null, "", "")]
    [InlineData(double.NaN, null, "", "")]
    [InlineData(double.PositiveInfinity, null, "", "")]
    [InlineData(double.NegativeInfinity, null, "", "")]
    [InlineData(-1.0, null, "", "")]
    [InlineData(0.0, null, "", "")]
    [InlineData(0.1, RecordFeeling.DISAPPOINTED, "아쉬워요", "Disappointing")]
    [InlineData(0.5, RecordFeeling.DISAPPOINTED, "아쉬워요", "Disappointing")]
    [InlineData(1.0, RecordFeeling.DISAPPOINTED, "아쉬워요", "Disappointing")]
    [InlineData(1.5, RecordFeeling.DISAPPOINTED, "아쉬워요", "Disappointing")]
    [InlineData(2.0, RecordFeeling.DISAPPOINTED, "아쉬워요", "Disappointing")]
    [InlineData(2.5, RecordFeeling.DISAPPOINTED, "아쉬워요", "Disappointing")]
    [InlineData(2.9, RecordFeeling.DISAPPOINTED, "아쉬워요", "Disappointing")]
    [InlineData(2.99, RecordFeeling.DISAPPOINTED, "아쉬워요", "Disappointing")]
    [InlineData(3.0, RecordFeeling.NEUTRAL, "볼만해요", "Worth watching")]
    [InlineData(3.5, RecordFeeling.NEUTRAL, "볼만해요", "Worth watching")]
    [InlineData(4.0, RecordFeeling.NEUTRAL, "볼만해요", "Worth watching")]
    [InlineData(4.4, RecordFeeling.NEUTRAL, "볼만해요", "Worth watching")]
    [InlineData(4.49, RecordFeeling.NEUTRAL, "볼만해요", "Worth watching")]
    [InlineData(4.5, RecordFeeling.SATISFIED, "최고예요", "Excellent")]
    [InlineData(4.8, RecordFeeling.SATISFIED, "최고예요", "Excellent")]
    [InlineData(5.0, RecordFeeling.SATISFIED, "최고예요", "Excellent")]
    [InlineData(5.01, null, "", "")]
    [InlineData(6.0, null, "", "")]
    public void ReadBoundaryTable_UnifiesVideoAndBookFeelings(
        double? rating,
        RecordFeeling? expectedFeeling,
        string expectedVideoKo,
        string expectedVideoEn)
    {
        Assert.Equal(expectedFeeling, RecordFeelings.ResolveRecordFeeling(rating, null));

        // Numeric rating governs display even if stale local reaction wire differs.
        if (rating.HasValue)
        {
            Assert.Equal(expectedFeeling, RecordFeelings.ResolveRecordFeeling(rating, "SATISFIED"));
        }

        var videoTitle = new TitleSummary("t-vid", "tmdb", "10", TitleType.movie, "Dune");
        var bookTitle = new TitleSummary("t-book", "kakao", "20", TitleType.book, "소설");

        var videoLog = new WatchLog("l-vid", videoTitle.Id, videoTitle, LogStatus.DONE, rating, Reaction: null, WatchedOn: "2026-12-09");
        var bookLog = new WatchLog("l-book", bookTitle.Id, bookTitle, LogStatus.DONE, rating, Reaction: null, WatchedOn: "2026-12-09");

        Assert.Equal(expectedVideoKo, RecordFeelings.GetFeelingBadgeText(videoLog, "ko"));
        Assert.Equal(expectedVideoEn, RecordFeelings.GetFeelingBadgeText(videoLog, "en"));

        var expectedBookKo = expectedFeeling switch
        {
            RecordFeeling.SATISFIED => "인생책",
            RecordFeeling.NEUTRAL => "무난해요",
            RecordFeeling.DISAPPOINTED => "아쉬워요",
            _ => string.Empty
        };
        var expectedBookEn = expectedFeeling switch
        {
            RecordFeeling.SATISFIED => "Life-changing",
            RecordFeeling.NEUTRAL => "Not bad",
            RecordFeeling.DISAPPOINTED => "Disappointing",
            _ => string.Empty
        };

        Assert.Equal(expectedBookKo, RecordFeelings.GetFeelingBadgeText(bookLog, "ko"));
        Assert.Equal(expectedBookEn, RecordFeelings.GetFeelingBadgeText(bookLog, "en"));
    }

    [Fact]
    public void RecordFeelings_PayloadValuesAndNullFallback_MatchContract()
    {
        Assert.Equal((5.0, "SATISFIED"), RecordFeelings.ToPayloadValues(RecordFeeling.SATISFIED));
        Assert.Equal((3.0, "NEUTRAL"), RecordFeelings.ToPayloadValues(RecordFeeling.NEUTRAL));
        Assert.Equal((1.0, "DISAPPOINTED"), RecordFeelings.ToPayloadValues(RecordFeeling.DISAPPOINTED));
        Assert.Equal((null, null), RecordFeelings.ToPayloadValues(null));

        Assert.Equal(RecordFeeling.NEUTRAL, RecordFeelings.ResolveRecordFeeling(4.0, "SATISFIED"));
        Assert.Equal(RecordFeeling.SATISFIED, RecordFeelings.ResolveRecordFeeling(null, "SATISFIED"));
        Assert.Null(RecordFeelings.ResolveRecordFeeling(5.01, "SATISFIED"));
        Assert.Null(RecordFeelings.ResolveRecordFeeling(0.0, "SATISFIED"));
    }

    [Fact]
    public async Task PreservesRawRatingsAndHistoryAcrossMemoEditsAndTogetherReactions()
    {
        var dbPath = CreateTempDbPath();
        var userId = "11111111-2222-4333-8444-555555555555";
        var deviceId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee";
        var isOnline = false;
        var pushedPayloads = new List<JsonElement>();

        var handler = new StubHttpHandler((req, body, _) =>
        {
            if (!isOnline)
            {
                throw new HttpRequestException("Offline during local edits");
            }

            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                using var doc = JsonDocument.Parse(body ?? "{}");
                var logsEl = doc.RootElement.GetProperty("changes").GetProperty("logs");
                var accepted = new List<string>();
                foreach (var item in logsEl.EnumerateArray())
                {
                    pushedPayloads.Add(item.Clone());
                    accepted.Add(item.GetProperty("id").GetString()!);
                }
                return Task.FromResult(JsonResponse(new
                {
                    accepted,
                    rejected = Array.Empty<object>(),
                    serverTime = "2026-12-10T10:00:00.000Z"
                }));
            }
            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new
                {
                    serverTime = "2026-12-10T10:00:01.000Z",
                    changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() }
                }));
            }
            if (req.Method == HttpMethod.Put && path.Contains("/reactions", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new
                {
                    reactions = new { done = 1, curious = 0, save = 0 },
                    selectedTypes = new[] { "DONE" },
                    selected = true
                }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
            {
                return Task.FromResult(JsonResponse(new { devices = new[] { new { id = deviceId, os = "Windows", isCurrent = true } } }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
            {
                return Task.FromResult(JsonResponse(new { userId, pairingCode = "OTTL-8888-9999" }));
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound));
        });

        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userId,
                DeviceId = deviceId,
                Locale = "ko",
                LastSyncCursor = "2026-12-09T00:00:00.000Z"
            });
            db.SetAppSetting($"sync_push_v2_recovery_done:{userId}", "1");

            // Seed legacy Windows 4.5, legacy star 4.0, and legacy 1.5 records.
            var t45 = new TitleSummary("22222222-1111-4111-8111-111111111111", "tmdb", "101", TitleType.movie, "이전 상단 영화");
            var log45 = new WatchLog(
                Id: "33333333-1111-4111-8111-111111111111",
                TitleId: t45.Id,
                Title: t45,
                Status: LogStatus.DONE,
                Rating: 4.5,
                Reaction: "SATISFIED",
                Note: "초기 4.5 메모",
                OccurredAt: "2026-11-20T12:00:00.000Z",
                WatchedOn: "2026-11-20",
                CreatedAt: "2026-11-20T12:00:00.000Z",
                UpdatedAt: "2026-11-20T12:00:00.000Z",
                Revision: 1,
                SyncState: "synced"
            );
            db.UpsertLog(log45, recordHistory: true);

            var t40 = new TitleSummary("22222222-2222-4222-8222-222222222222", "tmdb", "202", TitleType.movie, "이전 별점 4.0 영화");
            var log40 = new WatchLog(
                Id: "33333333-2222-4222-8222-222222222222",
                TitleId: t40.Id,
                Title: t40,
                Status: LogStatus.DONE,
                Rating: 4.0,
                Reaction: "NEUTRAL",
                Note: "초기 4.0 메모",
                OccurredAt: "2026-11-21T12:00:00.000Z",
                WatchedOn: "2026-11-21",
                CreatedAt: "2026-11-21T12:00:00.000Z",
                UpdatedAt: "2026-11-21T12:00:00.000Z",
                Revision: 1,
                SyncState: "synced"
            );
            db.UpsertLog(log40, recordHistory: true);

            var t15 = new TitleSummary("22222222-3333-4333-8333-333333333333", "tmdb", "303", TitleType.book, "이전 책 1.5");
            var log15 = new WatchLog(
                Id: "33333333-3333-4333-8333-333333333333",
                TitleId: t15.Id,
                Title: t15,
                Status: LogStatus.DONE,
                Rating: 1.5,
                Reaction: "DISAPPOINTED",
                Note: "초기 1.5 메모",
                OccurredAt: "2026-11-22T12:00:00.000Z",
                WatchedOn: "2026-11-22",
                CreatedAt: "2026-11-22T12:00:00.000Z",
                UpdatedAt: "2026-11-22T12:00:00.000Z",
                Revision: 1,
                SyncState: "synced"
            );
            db.UpsertLog(log15, recordHistory: true);

            var t20 = new TitleSummary("22222222-3434-4343-8343-343434343434", "tmdb", "304", TitleType.movie, "이전 별점 2.0 영화");
            var log20 = new WatchLog(
                Id: "33333333-3434-4343-8343-343434343434",
                TitleId: t20.Id,
                Title: t20,
                Status: LogStatus.DONE,
                Rating: 2.0,
                Reaction: "DISAPPOINTED",
                Note: "초기 2.0 메모",
                OccurredAt: "2026-11-23T12:00:00.000Z",
                WatchedOn: "2026-11-23",
                CreatedAt: "2026-11-23T12:00:00.000Z",
                UpdatedAt: "2026-11-23T12:00:00.000Z",
                Revision: 1,
                SyncState: "synced"
            );
            db.UpsertLog(log20, recordHistory: true);

            var tExplicit = new TitleSummary("22222222-3535-4353-8353-353535353535", "tmdb", "305", TitleType.movie, "느낌 변경 후 재편집 영화");
            var logExplicit = new WatchLog(
                Id: "33333333-3535-4353-8353-353535353535",
                TitleId: tExplicit.Id,
                Title: tExplicit,
                Status: LogStatus.DONE,
                Rating: 3.0,
                Reaction: "NEUTRAL",
                Note: "초기 3.0",
                OccurredAt: "2026-11-24T12:00:00.000Z",
                WatchedOn: "2026-11-24",
                CreatedAt: "2026-11-24T12:00:00.000Z",
                UpdatedAt: "2026-11-24T12:00:00.000Z",
                Revision: 1,
                SyncState: "synced"
            );
            db.UpsertLog(logExplicit, recordHistory: true);

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), new InMemoryDeviceVaultStore());
            MainViewModel? vm = null;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);

                // 1) Open edit modal for 4.5 record, change note only without touching feeling -> preserves Id, 4.5 rating, history, and emits unchanged push.
                vm.OpenQuickRecordModal(existingLogToEdit: log45);
                Assert.Equal(RecordFeeling.SATISFIED, vm.QuickFeeling);
                vm.QuickNote = "메모만 수정 (4.5 유지)";
                var edited45 = vm.CommitQuickRecord();
                Assert.NotNull(edited45);
                Assert.Equal(log45.Id, edited45!.Id);
                Assert.Equal(4.5, edited45.Rating);
                Assert.Equal("SATISFIED", edited45.Reaction);
                Assert.Equal(2, edited45.Revision);
                Assert.Equal(2, repo.GetHistoryForTitle(t45.Id).Count);

                // 1b) Follow-up edit via "Add to this moment" (QuickStage = FORM without changing feeling) -> preserves 4.5 and stays Unchanged.
                vm.QuickStage = QuickRecordStage.FORM;
                vm.QuickNote = "그날의 순간·메모 더하기";
                var followup45 = vm.CommitQuickRecord();
                Assert.NotNull(followup45);
                Assert.Equal(4.5, followup45!.Rating);

                // 2) Select 4.0 and 2.0 records via search results (external provider ID mismatch) and edit memo -> preserves 4.0 and 2.0.
                var searchMatch40 = new TitleSummary("tmdb:movie:202", "tmdb", "202", TitleType.movie, "이전 별점 4.0 영화");
                vm.OpenQuickRecordModal();
                vm.SelectTitleForQuickRecord(searchMatch40);
                Assert.Equal(RecordFeeling.NEUTRAL, vm.QuickFeeling);
                vm.QuickNote = "검색에서 열어 메모 수정 (4.0 유지)";
                var edited40 = vm.CommitQuickRecord();
                Assert.NotNull(edited40);
                Assert.Equal(log40.Id, edited40!.Id);
                Assert.Equal(4.0, edited40.Rating);
                Assert.Equal("NEUTRAL", edited40.Reaction);
                Assert.Equal(2, repo.GetHistoryForTitle(t40.Id).Count);

                var searchMatch20 = new TitleSummary("tmdb:movie:304", "tmdb", "304", TitleType.movie, "이전 별점 2.0 영화");
                vm.OpenQuickRecordModal();
                vm.SelectTitleForQuickRecord(searchMatch20);
                Assert.Equal(RecordFeeling.DISAPPOINTED, vm.QuickFeeling);
                vm.QuickNote = "검색에서 열어 메모 수정 (2.0 유지)";
                var edited20 = vm.CommitQuickRecord();
                Assert.NotNull(edited20);
                Assert.Equal(log20.Id, edited20!.Id);
                Assert.Equal(2.0, edited20.Rating);
                Assert.Equal("DISAPPOINTED", edited20.Reaction);
                Assert.Equal(2, repo.GetHistoryForTitle(t20.Id).Count);
            });

            // 3) Toggle Together reaction on 1.5 and 2.0 records -> preserves 1.5 / 2.0 rating, Id, LOG origin, and history.
            var post15 = new DiscussionPost("disc-15", t15.Id, t15, "이야기", false, "2026-12-01", "2026-12-01", new PublicAuthorProfile(), new DiscussionReactionSummary());
            var reacted15 = repo.ApplyDiscussionReactionLocalFirst(post15, DiscussionReactionType.DONE, enqueueRemoteReaction: true);
            Assert.Equal(log15.Id, reacted15.Id);
            Assert.Equal(1.5, reacted15.Rating);
            Assert.Equal("DISAPPOINTED", reacted15.Reaction);
            Assert.Equal(LogOrigin.LOG, reacted15.Origin);
            Assert.Equal(2, repo.GetHistoryForTitle(t15.Id).Count);

            var post20 = new DiscussionPost("disc-20", t20.Id, t20, "이야기20", false, "2026-12-01", "2026-12-01", new PublicAuthorProfile(), new DiscussionReactionSummary());
            var reacted20 = repo.ApplyDiscussionReactionLocalFirst(post20, DiscussionReactionType.CURIOUS, enqueueRemoteReaction: false);
            Assert.Equal(log20.Id, reacted20.Id);
            Assert.Equal(2.0, reacted20.Rating);
            Assert.Equal("DISAPPOINTED", reacted20.Reaction);
            Assert.Equal(LogOrigin.LOG, reacted20.Origin);
            Assert.Equal(3, repo.GetHistoryForTitle(t20.Id).Count);

            // Brand-new reaction log keeps local LogOrigin.REACTION while serializing server wire origin as "LOG".
            var tNewReaction = new TitleSummary("22222222-3636-4363-8363-363636363636", "tmdb", "306", TitleType.movie, "신규 반응 작품");
            var postNew = new DiscussionPost("disc-new", tNewReaction.Id, tNewReaction, "이야기신규", false, "2026-12-01", "2026-12-01", new PublicAuthorProfile(), new DiscussionReactionSummary());
            var reactedNew = repo.ApplyDiscussionReactionLocalFirst(postNew, DiscussionReactionType.SAVE, enqueueRemoteReaction: false);
            Assert.Equal(LogOrigin.REACTION, reactedNew.Origin);

            // Push all unchanged-feeling edits and confirm wire payloads use rating=null, clearRating=false, and server-valid origin="LOG".
            isOnline = true;
            var (ok, _) = await repo.SyncAllAsync();
            Assert.True(ok);
            Assert.True(pushedPayloads.Count >= 5);
            foreach (var targetId in new[] { log45.Id, log40.Id, log20.Id, log15.Id, reactedNew.Id })
            {
                var lastForId = pushedPayloads.Last(p => string.Equals(p.GetProperty("id").GetString(), targetId, StringComparison.OrdinalIgnoreCase));
                var payload = lastForId.GetProperty("payload");
                Assert.Equal(JsonValueKind.Null, payload.GetProperty("rating").ValueKind);
                Assert.False(payload.GetProperty("clearRating").GetBoolean());
                Assert.Equal("LOG", payload.GetProperty("origin").GetString());
            }

            // 4) Explicit feeling edit -> online sync -> "Add to this moment" follow-up note edit resets _isQuickFeelingEdited and pushes rating=null, clearRating=false.
            isOnline = false;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm!.OpenQuickRecordModal(existingLogToEdit: logExplicit);
                vm.ToggleQuickFeeling(RecordFeeling.SATISFIED);
                var explicitSaved = vm.CommitQuickRecord();
                Assert.NotNull(explicitSaved);
                Assert.Equal(5.0, explicitSaved!.Rating);
            });

            isOnline = true;
            var (okExp1, _) = await repo.SyncAllAsync();
            Assert.True(okExp1);
            var firstExplicitPush = pushedPayloads.Last(p => string.Equals(p.GetProperty("id").GetString(), logExplicit.Id, StringComparison.OrdinalIgnoreCase));
            Assert.Equal(5.0, firstExplicitPush.GetProperty("payload").GetProperty("rating").GetDouble());
            Assert.False(firstExplicitPush.GetProperty("payload").GetProperty("clearRating").GetBoolean());

            isOnline = false;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm!.QuickStage = QuickRecordStage.FORM;
                vm.QuickNote = "동기화 후 추가 메모";
                var followupAfterSync = vm.CommitQuickRecord();
                Assert.NotNull(followupAfterSync);
                Assert.Equal(5.0, followupAfterSync!.Rating);
            });

            isOnline = true;
            var (okExp2, _) = await repo.SyncAllAsync();
            Assert.True(okExp2);
            var secondFollowupPush = pushedPayloads.Last(p => string.Equals(p.GetProperty("id").GetString(), logExplicit.Id, StringComparison.OrdinalIgnoreCase));
            Assert.Equal(JsonValueKind.Null, secondFollowupPush.GetProperty("payload").GetProperty("rating").ValueKind);
            Assert.False(secondFollowupPush.GetProperty("payload").GetProperty("clearRating").GetBoolean());
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task OfflineClearAndFollowUpEdit_PreservesClearRatingAcrossPushRetryAndPull()
    {
        var dbPath = CreateTempDbPath();
        var userId = "11111111-2222-4333-8444-555555555555";
        var deviceId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee";
        var titleId = "22222222-4444-4444-8444-444444444444";
        var logId = "33333333-4444-4444-8444-444444444444";
        var isOnline = false;
        var dropFirstPushResponse = true;
        var serverRating = (double?)4.5;
        var serverNote = "초기 4.5";
        var serverUpdatedAt = "2026-12-09T00:00:00.000Z";
        var pushAttempts = 0;
        var pushSnapshots = new List<(string UpdatedAt, double? Rating, bool ClearRating, string? Note)>();

        var handler = new StubHttpHandler((req, body, _) =>
        {
            if (!isOnline)
            {
                throw new HttpRequestException("Simulated offline");
            }

            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                pushAttempts++;
                using var doc = JsonDocument.Parse(body ?? "{}");
                var logChange = doc.RootElement.GetProperty("changes").GetProperty("logs").EnumerateArray().Single();
                var payload = logChange.GetProperty("payload");
                var incomingUpdatedAt = logChange.GetProperty("updatedAt").GetString()!;
                var hasRating = payload.TryGetProperty("rating", out var rEl) && rEl.ValueKind == JsonValueKind.Number;
                var ratingVal = hasRating ? rEl.GetDouble() : (double?)null;
                var clearRating = payload.TryGetProperty("clearRating", out var cEl) && cEl.ValueKind == JsonValueKind.True;
                var noteVal = payload.TryGetProperty("note", out var nEl) && nEl.ValueKind == JsonValueKind.String ? nEl.GetString() : null;
                pushSnapshots.Add((incomingUpdatedAt, ratingVal, clearRating, noteVal));

                if (clearRating)
                {
                    serverRating = null;
                }
                else if (ratingVal.HasValue)
                {
                    serverRating = ratingVal.Value;
                }
                if (noteVal != null)
                {
                    serverNote = noteVal;
                }
                serverUpdatedAt = incomingUpdatedAt;

                if (dropFirstPushResponse)
                {
                    dropFirstPushResponse = false;
                    throw new HttpRequestException("Simulated dropped response after server commit");
                }

                return Task.FromResult(JsonResponse(new
                {
                    accepted = new[] { logChange.GetProperty("id").GetString()! },
                    rejected = Array.Empty<object>(),
                    serverTime = "2026-12-10T11:00:00.000Z"
                }));
            }
            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new
                {
                    serverTime = "2026-12-10T11:00:01.000Z",
                    changes = new
                    {
                        titles = new[]
                        {
                            new { id = titleId, type = "movie", name = "지우기 테스트 영화", provider = "TMDB", providerId = "555" }
                        },
                        logs = new[]
                        {
                            new
                            {
                                id = logId,
                                titleId,
                                status = "DONE",
                                rating = serverRating,
                                note = serverNote,
                                spoiler = false,
                                origin = "LOG",
                                watchedAt = "2026-12-09T12:00:00.000Z",
                                createdAt = "2026-12-09T12:00:00.000Z",
                                updatedAt = serverUpdatedAt
                            }
                        }
                    }
                }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
            {
                return Task.FromResult(JsonResponse(new { devices = new[] { new { id = deviceId, os = "Windows", isCurrent = true } } }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
            {
                return Task.FromResult(JsonResponse(new { userId, pairingCode = "OTTL-1234-5678" }));
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound));
        });

        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userId,
                DeviceId = deviceId,
                Locale = "ko",
                LastSyncCursor = "2026-12-09T01:00:00.000Z"
            });
            db.SetAppSetting($"sync_push_v2_recovery_done:{userId}", "1");

            var title = new TitleSummary(titleId, "tmdb", "555", TitleType.movie, "지우기 테스트 영화");
            var seeded = new WatchLog(
                Id: logId,
                TitleId: titleId,
                Title: title,
                Status: LogStatus.DONE,
                Rating: 4.5,
                Reaction: "SATISFIED",
                Note: "초기 4.5",
                OccurredAt: "2026-12-09T12:00:00.000Z",
                WatchedOn: "2026-12-09",
                CreatedAt: "2026-12-09T12:00:00.000Z",
                UpdatedAt: serverUpdatedAt,
                Revision: 1,
                SyncState: "synced"
            );
            db.UpsertLog(seeded, recordHistory: true);

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), new InMemoryDeviceVaultStore());
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var vm = new MainViewModel(repo, skipStartupNetwork: true);

                // 1) Offline: clear feeling -> Rating & Reaction null, history entry null, outbox clearRating=true.
                vm.OpenQuickRecordModal(existingLogToEdit: seeded);
                vm.ToggleQuickFeeling(RecordFeeling.SATISFIED); // toggles to null
                Assert.Null(vm.QuickFeeling);
                var cleared = vm.CommitQuickRecord();
                Assert.NotNull(cleared);
                Assert.Null(cleared!.Rating);
                Assert.Null(cleared.Reaction);
                Assert.Equal("clear", OttlineDatabase.ParseOutboxFeelingIntent(db.GetPendingOutbox().Single().PayloadJson, cleared).Kind switch
                {
                    SyncFeelingIntentKind.Clear => "clear",
                    _ => "other"
                });
                var latestHistory = repo.GetHistoryForTitle(titleId).First();
                Assert.Null(latestHistory.Rating);
                Assert.Null(latestHistory.Reaction);

                // 2) Offline follow-up memo edit via "Add to this moment" (EditSavedQuickRecord equivalent) + Together reaction -> preserves clearRating=true & monotonic UpdatedAt.
                vm.QuickStage = QuickRecordStage.FORM;
                vm.QuickNote = "오프라인 지우기 후 메모 수정";
                var followup = vm.CommitQuickRecord();
                Assert.NotNull(followup);
                Assert.Null(followup!.Rating);
                Assert.Null(followup.Reaction);
                Assert.True(string.CompareOrdinal(followup.UpdatedAt, cleared.UpdatedAt) > 0);
            });

            var post = new DiscussionPost("disc-555", titleId, title, "공유 글", false, "2026-12-09", "2026-12-09", new PublicAuthorProfile(), new DiscussionReactionSummary());
            var afterReaction = repo.ApplyDiscussionReactionLocalFirst(post, DiscussionReactionType.DONE, enqueueRemoteReaction: false);
            Assert.Null(afterReaction.Rating);
            Assert.Null(afterReaction.Reaction);
            var outboxBeforeSync = db.GetPendingOutbox().Single(e => e.EntityId == logId);
            Assert.Equal(SyncFeelingIntentKind.Clear, OttlineDatabase.ParseOutboxFeelingIntent(outboxBeforeSync.PayloadJson, afterReaction).Kind);

            // 3) Online first push throws simulated lost response -> outbox stays intact, second retry sends exact same updatedAt & clearRating=true.
            isOnline = true;
            var (ok1, _) = await repo.SyncAllAsync();
            Assert.False(ok1);
            Assert.Single(db.GetPendingOutbox());

            var (ok2, _) = await repo.SyncAllAsync();
            Assert.True(ok2);
            Assert.Empty(db.GetPendingOutbox());
            Assert.Equal(2, pushAttempts);
            Assert.Equal(pushSnapshots[0], pushSnapshots[1]);
            Assert.Null(pushSnapshots[1].Rating);
            Assert.True(pushSnapshots[1].ClearRating);
            Assert.Equal("오프라인 지우기 후 메모 수정", pushSnapshots[1].Note);
            Assert.Null(serverRating);

            // 4) Device B pulls with rating: null -> clears pre-existing local Rating AND Reaction.
            var deviceBDbPath = CreateTempDbPath();
            try
            {
                var dbB = new OttlineDatabase(deviceBDbPath);
                dbB.SaveSettings(dbB.LoadSettings() with
                {
                    BaseUrl = "https://mock.ottline.test",
                    UserId = userId,
                    DeviceId = "bbbbbbbb-bbbb-4ccc-8ddd-eeeeeeeeeeee",
                    LastSyncCursor = "2026-12-08T00:00:00.000Z"
                });
                dbB.SetAppSetting($"sync_push_v2_recovery_done:{userId}", "1");
                dbB.UpsertLog(seeded with { Rating = null, Reaction = "SATISFIED" }, recordHistory: true);

                using var repoB = new OttlineRepository(dbB, new OttlineApiClient(new HttpClient(handler)), new InMemoryDeviceVaultStore());
                var (okB, _) = await repoB.SyncAllAsync();
                Assert.True(okB);
                var syncedOnB = dbB.GetLog(logId);
                Assert.NotNull(syncedOnB);
                Assert.Null(syncedOnB!.Rating);
                Assert.Null(syncedOnB.Reaction);
                Assert.Equal(string.Empty, RecordFeelings.GetFeelingBadgeText(syncedOnB, "ko"));
            }
            finally
            {
                CleanupDb(deviceBDbPath);
            }
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task OfflineClearThenReselectAndBrandNewNullFeeling_EmitValidNonContradictoryPayloads()
    {
        var dbPath = CreateTempDbPath();
        var userId = "11111111-2222-4333-8444-555555555555";
        var deviceId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee";
        var pushedPayloads = new Dictionary<string, (double? Rating, bool ClearRating)>();

        var handler = new StubHttpHandler((req, body, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                using var doc = JsonDocument.Parse(body ?? "{}");
                var accepted = new List<string>();
                foreach (var change in doc.RootElement.GetProperty("changes").GetProperty("logs").EnumerateArray())
                {
                    var id = change.GetProperty("id").GetString()!;
                    var payload = change.GetProperty("payload");
                    var hasRating = payload.TryGetProperty("rating", out var rEl) && rEl.ValueKind == JsonValueKind.Number;
                    var clearRating = payload.TryGetProperty("clearRating", out var cEl) && cEl.ValueKind == JsonValueKind.True;
                    Assert.False(clearRating && hasRating);
                    pushedPayloads[id] = (hasRating ? rEl.GetDouble() : null, clearRating);
                    accepted.Add(id);
                }
                return Task.FromResult(JsonResponse(new
                {
                    accepted,
                    rejected = Array.Empty<object>(),
                    serverTime = "2026-12-10T12:00:00.000Z"
                }));
            }
            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new
                {
                    serverTime = "2026-12-10T12:00:01.000Z",
                    changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() }
                }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
            {
                return Task.FromResult(JsonResponse(new { devices = new[] { new { id = deviceId, os = "Windows", isCurrent = true } } }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
            {
                return Task.FromResult(JsonResponse(new { userId, pairingCode = "OTTL-4444-5555" }));
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound));
        });

        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userId,
                DeviceId = deviceId,
                LastSyncCursor = "2026-12-09T00:00:00.000Z"
            });
            db.SetAppSetting($"sync_push_v2_recovery_done:{userId}", "1");

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), new InMemoryDeviceVaultStore());

            // Case 1: Offline clear followed by offline re-select NEUTRAL (3.0) + follow-up memo edit.
            var existingTitle = new TitleSummary("22222222-5555-4555-8555-555555555555", "tmdb", "777", TitleType.movie, "재선택 영화");
            var existingLog = new WatchLog(
                Id: "33333333-5555-4555-8555-555555555555",
                TitleId: existingTitle.Id,
                Title: existingTitle,
                Status: LogStatus.DONE,
                Rating: 5.0,
                Reaction: "SATISFIED",
                OccurredAt: "2026-12-09T12:00:00.000Z",
                WatchedOn: "2026-12-09",
                CreatedAt: "2026-12-09T12:00:00.000Z",
                UpdatedAt: "2026-12-09T12:00:00.000Z",
                SyncState: "synced"
            );
            db.UpsertLog(existingLog, recordHistory: true);

            repo.SaveLogLocalFirst(existingTitle, LogStatus.DONE, null, "2026-12-09", feelingUpdateMode: FeelingUpdateMode.Explicit);
            repo.SaveLogLocalFirst(existingTitle, LogStatus.DONE, RecordFeeling.NEUTRAL, "2026-12-09", note: "다시 3.0", feelingUpdateMode: FeelingUpdateMode.Explicit);
            repo.SaveLogLocalFirst(existingTitle, LogStatus.DONE, RecordFeeling.NEUTRAL, "2026-12-09", note: "후속 메모", feelingUpdateMode: FeelingUpdateMode.PreserveExisting);

            // Case 2: Brand-new record saved with null feeling (unselected).
            var brandNewTitle = TitleFallback.BuildManualBookMetadata("느낌 없는 새 책");
            var brandNewLog = repo.SaveLogLocalFirst(brandNewTitle, LogStatus.WISHLIST, null, "2026-12-09", feelingUpdateMode: FeelingUpdateMode.Explicit);

            var (ok, _) = await repo.SyncAllAsync();
            Assert.True(ok);

            Assert.Equal((3.0, false), pushedPayloads[existingLog.Id]);
            Assert.Equal((null, false), pushedPayloads[brandNewLog.Id]);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task Legacy2050OutboxWithoutFeelingIntent_UpgradesCleanlyWithoutLoss()
    {
        var dbPath = CreateTempDbPath();
        var userId = "11111111-2222-4333-8444-555555555555";
        var deviceId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee";
        var pushed = new Dictionary<string, (double? Rating, bool ClearRating)>();

        var handler = new StubHttpHandler((req, body, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                using var doc = JsonDocument.Parse(body ?? "{}");
                var accepted = new List<string>();
                foreach (var change in doc.RootElement.GetProperty("changes").GetProperty("logs").EnumerateArray())
                {
                    var id = change.GetProperty("id").GetString()!;
                    var payload = change.GetProperty("payload");
                    var hasRating = payload.TryGetProperty("rating", out var rEl) && rEl.ValueKind == JsonValueKind.Number;
                    var clearRating = payload.TryGetProperty("clearRating", out var cEl) && cEl.ValueKind == JsonValueKind.True;
                    pushed[id] = (hasRating ? rEl.GetDouble() : null, clearRating);
                    accepted.Add(id);
                }
                return Task.FromResult(JsonResponse(new { accepted, rejected = Array.Empty<object>(), serverTime = "2026-12-10T13:00:00.000Z" }));
            }
            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new { serverTime = "2026-12-10T13:00:01.000Z", changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() } }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
            {
                return Task.FromResult(JsonResponse(new { devices = new[] { new { id = deviceId, os = "Windows", isCurrent = true } } }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
            {
                return Task.FromResult(JsonResponse(new { userId, pairingCode = "OTTL-2050-0001" }));
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound));
        });

        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with { BaseUrl = "https://mock.ottline.test", UserId = userId, DeviceId = deviceId, LastSyncCursor = "2026-12-09T00:00:00.000Z" });
            db.SetAppSetting($"sync_push_v2_recovery_done:{userId}", "1");

            var ratedTitle = new TitleSummary("22222222-6666-4666-8666-666666666666", "tmdb", "901", TitleType.movie, "2050 미전송 4.5");
            var ratedId = "33333333-6666-4666-8666-666666666666";
            db.UpsertLog(new WatchLog(ratedId, ratedTitle.Id, ratedTitle, LogStatus.DONE, 4.5, "SATISFIED", OccurredAt: "2026-12-09T12:00:00.000Z", WatchedOn: "2026-12-09", CreatedAt: "2026-12-09T12:00:00.000Z", UpdatedAt: "2026-12-09T12:00:00.000Z", SyncState: "pending"), true);
            db.UpsertLogOutbox("UPSERT_LOG", ratedId, JsonSerializer.Serialize(new { logId = ratedId, titleId = ratedTitle.Id, status = "DONE", rating = 4.5, reaction = "SATISFIED" }));

            var nullTitle = new TitleSummary("22222222-7777-4777-8777-777777777777", "tmdb", "902", TitleType.movie, "2050 미전송 메모");
            var nullId = "33333333-7777-4777-8777-777777777777";
            db.UpsertLog(new WatchLog(nullId, nullTitle.Id, nullTitle, LogStatus.DONE, null, null, Note: "메모", OccurredAt: "2026-12-09T12:00:00.000Z", WatchedOn: "2026-12-09", CreatedAt: "2026-12-09T12:00:00.000Z", UpdatedAt: "2026-12-09T12:00:00.000Z", SyncState: "pending"), true);
            db.UpsertLogOutbox("UPDATE_LOG", nullId, JsonSerializer.Serialize(new { logId = nullId, titleId = nullTitle.Id, status = "DONE", rating = (double?)null, note = "메모" }));

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), new InMemoryDeviceVaultStore());
            var (ok, _) = await repo.SyncAllAsync();
            Assert.True(ok);

            Assert.Equal((4.5, false), pushed[ratedId]);
            Assert.Equal((null, false), pushed[nullId]);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public void CsvExport_LocalizesKoAndEn_PreservesColumnsAToM_AppendsNumericRatingN_AndDefendsFormulas()
    {
        var movieTitle = new TitleSummary("t1", "tmdb", "1", TitleType.movie, "=Hyperlink(\"https://evil\",\"Dune\")");
        var seriesTitle = new TitleSummary("t2", "tmdb", "2", TitleType.series, "더 베어");
        var bookTitle = new TitleSummary("t3", "kakao", "3", TitleType.book, "소년이 온다");

        var logs = new[]
        {
            new WatchLog("l1", movieTitle.Id, movieTitle, LogStatus.DONE, 4.5, "SATISFIED", "+Netflix", "HOME", "ALONE", null, null, "@SUM(1,1)", Spoiler: false, WatchedOn: "2026-12-01", Revision: 2),
            new WatchLog("l2", seriesTitle.Id, seriesTitle, LogStatus.IN_PROGRESS, 4.0, null, "Disney+", "카페", "FAMILY", 2, 7, "-dash note", Spoiler: true, WatchedOn: "2026-12-02", Revision: 1),
            new WatchLog("l3", bookTitle.Id, bookTitle, LogStatus.WISHLIST, 5.0, "SATISFIED", "종이책", "LIBRARY", "BREAK", null, null, "여운이 깊다, \"추천\"", Spoiler: false, WatchedOn: "2026-12-03", Revision: 3),
            new WatchLog("l4", bookTitle.Id, bookTitle, LogStatus.DONE, 5.01, "SATISFIED", null, null, null, null, null, null, Spoiler: false, WatchedOn: "2026-12-04", Revision: 1),
            new WatchLog("l5", movieTitle.Id, movieTitle, LogStatus.DONE, null, null, null, null, null, null, null, null, Spoiler: false, WatchedOn: "2026-12-05", Revision: 1)
        };

        // Korean export
        var koCsv = CsvExporter.ExportLogsToCsv(logs, "ko");
        Assert.StartsWith("\uFEFF", koCsv);
        Assert.Contains("\r\n", koCsv);
        Assert.DoesNotContain("\r\r\n", koCsv);

        var koLines = koCsv.TrimStart('\uFEFF').Split("\r\n", StringSplitOptions.RemoveEmptyEntries);
        Assert.Equal(6, koLines.Length);
        Assert.Equal("기록일,제목,유형,상태,느낌,플랫폼,장소,상황,시즌,회차,메모,스포일러,수정본,평점", koLines[0]);

        var koRow1 = ParseCsvLine(koLines[1]);
        Assert.Equal(new[] { "2026-12-01", "'=Hyperlink(\"https://evil\",\"Dune\")", "영화", "봤어요", "최고예요", "'+Netflix", "집", "혼자", "", "", "'@SUM(1,1)", "아니오", "2", "4.5" }, koRow1);
        Assert.EndsWith(",4.5", koLines[1]); // unquoted numeric N column

        var koRow2 = ParseCsvLine(koLines[2]);
        Assert.Equal(new[] { "2026-12-02", "더 베어", "시리즈", "보는 중", "볼만해요", "Disney+", "카페", "가족", "2", "7", "'-dash note", "예", "1", "4" }, koRow2);

        var koRow3 = ParseCsvLine(koLines[3]);
        Assert.Equal(new[] { "2026-12-03", "소년이 온다", "책", "읽고 싶어요", "인생책", "종이책", "도서관", "휴식", "", "", "여운이 깊다, \"추천\"", "아니오", "3", "5" }, koRow3);

        var koRow4 = ParseCsvLine(koLines[4]); // out of range 5.01 -> empty feeling & empty numeric N
        Assert.Equal(string.Empty, koRow4[4]);
        Assert.Equal(string.Empty, koRow4[13]);
        Assert.EndsWith(",", koLines[4]);

        var koRow5 = ParseCsvLine(koLines[5]); // null rating -> empty feeling & empty numeric N
        Assert.Equal(string.Empty, koRow5[4]);
        Assert.Equal(string.Empty, koRow5[13]);
        Assert.EndsWith(",", koLines[5]);

        // No raw wire codes leak into KO export
        foreach (var wireCode in new[] { "SATISFIED", "DISAPPOINTED", "IN_PROGRESS", "WISHLIST", "HOME", "ALONE", "true", "false" })
        {
            Assert.DoesNotContain(wireCode, koCsv);
        }

        // English export
        var enCsv = CsvExporter.ExportLogsToCsv(logs, "en");
        Assert.StartsWith("\uFEFF", enCsv);
        var enLines = enCsv.TrimStart('\uFEFF').Split("\r\n", StringSplitOptions.RemoveEmptyEntries);
        Assert.Equal("Date,Title,Type,Status,Feeling,Platform,Place,Occasion,Season,Episode,Note,Spoiler,Revision,Rating", enLines[0]);

        var enRow1 = ParseCsvLine(enLines[1]);
        Assert.Equal(new[] { "2026-12-01", "'=Hyperlink(\"https://evil\",\"Dune\")", "Movie", "Watched", "Excellent", "'+Netflix", "Home", "Alone", "", "", "'@SUM(1,1)", "No", "2", "4.5" }, enRow1);

        var enRow2 = ParseCsvLine(enLines[2]);
        Assert.Equal(new[] { "2026-12-02", "더 베어", "Series", "Watching", "Worth watching", "Disney+", "Cafe", "Family", "2", "7", "'-dash note", "Yes", "1", "4" }, enRow2);

        var enRow3 = ParseCsvLine(enLines[3]);
        Assert.Equal(new[] { "2026-12-03", "소년이 온다", "Book", "Want to read", "Life-changing", "종이책", "Library", "Break", "", "", "여운이 깊다, \"추천\"", "No", "3", "5" }, enRow3);

        // Formula injection protection for all 6 prefixes (=, +, -, @, \t, \r) across Title, Platform, Place, Occasion, Note while column N remains unquoted.
        var formulaTitle = new TitleSummary("t-inj", "tmdb", "9", TitleType.movie, "\t=evilTitle");
        var formulaLogs = new[]
        {
            new WatchLog("l-inj-1", formulaTitle.Id, formulaTitle, LogStatus.DONE, 4.5, "SATISFIED", "+Ott", "-CustomPlace", "@CustomOccasion", null, null, "\r=1+1", WatchedOn: "2026-12-06", Revision: 1),
            new WatchLog("l-inj-2", formulaTitle.Id, new TitleSummary("t-inj-2", "tmdb", "10", TitleType.movie, "=CMD"), LogStatus.DONE, 3.0, "NEUTRAL", "\tNetflix", "HOME", "ALONE", null, null, "\t=HYPERLINK()", WatchedOn: "2026-12-07", Revision: 1)
        };
        var formulaCsv = CsvExporter.ExportLogsToCsv(formulaLogs, "ko");
        var formulaLines = formulaCsv.TrimStart('\uFEFF').Split("\r\n", StringSplitOptions.RemoveEmptyEntries);
        var injRow1 = ParseCsvLine(formulaLines[1]);
        Assert.Equal("'\t=evilTitle", injRow1[1]);
        Assert.Equal("'+Ott", injRow1[5]);
        Assert.Equal("'-CustomPlace", injRow1[6]);
        Assert.Equal("'@CustomOccasion", injRow1[7]);
        Assert.Equal("'\r=1+1", injRow1[10]);
        Assert.Equal("4.5", injRow1[13]);
        Assert.DoesNotContain("'", formulaLines[1].Split(',').Last());

        var injRow2 = ParseCsvLine(formulaLines[2]);
        Assert.Equal("'=CMD", injRow2[1]);
        Assert.Equal("'\tNetflix", injRow2[5]);
        Assert.Equal("'\t=HYPERLINK()", injRow2[10]);
        Assert.Equal("3", injRow2[13]);
    }

    [Theory]
    [InlineData("ko", 4.5, "봤어요 · 최고예요", "최고예요")]
    [InlineData("en", 4.5, "Watched · Excellent", "Excellent")]
    [InlineData("ko", 4.49, "봤어요 · 볼만해요", "볼만해요")]
    [InlineData("en", 4.49, "Watched · Worth watching", "Worth watching")]
    [InlineData("ko", 2.99, "봤어요 · 아쉬워요", "아쉬워요")]
    [InlineData("en", 2.99, "Watched · Disappointing", "Disappointing")]
    [InlineData("ko", null, "봤어요", "")]
    [InlineData("en", null, "Watched", "")]
    public async Task MainViewModel_DisplaysUnifiedBoundaryFeelingsInKoAndEn(
        string locale,
        double? rating,
        string expectedTimelineLine,
        string expectedDetailBadge)
    {
        var dbPath = CreateTempDbPath();
        var handler = new StubHttpHandler((_, _, _) => Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound)));
        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with { Locale = locale });
            var title = new TitleSummary("22222222-8888-4888-8888-888888888888", "tmdb", "888", TitleType.movie, "Boundary Film");
            var book = new TitleSummary("22222222-9999-4999-8999-999999999999", "kakao", "999", TitleType.book, "Boundary Book");
            var log = new WatchLog(
                Id: "33333333-8888-4888-8888-888888888888",
                TitleId: title.Id,
                Title: title,
                Status: LogStatus.DONE,
                Rating: rating,
                Reaction: null,
                WatchedOn: "2026-12-09",
                SyncState: "synced"
            );
            db.UpsertLog(log, recordHistory: true);

            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), new InMemoryDeviceVaultStore());
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var vm = new MainViewModel(repo, skipStartupNetwork: true);

                Assert.NotNull(vm.FeaturedWarmthItem);
                Assert.Equal(expectedTimelineLine, vm.FeaturedWarmthItem!.StatusAndFeelingLine);

                vm.CurrentTab = MainTab.TIMELINE;
                Assert.Single(vm.TimelineItems);
                Assert.Equal(expectedTimelineLine, vm.TimelineItems[0].StatusAndFeelingLine);

                vm.OpenTitleDetail(log);
                Assert.Equal(expectedDetailBadge, vm.SelectedDetailFeelingBadge);

                var isEn = locale == "en";
                vm.OpenQuickRecordModal(preselectedTitle: title);
                Assert.Equal(isEn ? "Excellent" : "최고예요", vm.QuickFeelingSatisfiedDisplay);
                Assert.Equal(isEn ? "Worth watching" : "볼만해요", vm.QuickFeelingNeutralDisplay);
                Assert.Equal(isEn ? "Disappointing" : "아쉬워요", vm.QuickFeelingDisappointedDisplay);

                vm.SelectTitleForQuickRecord(book);
                Assert.Equal(isEn ? "Life-changing" : "인생책", vm.QuickFeelingSatisfiedDisplay);
                Assert.Equal(isEn ? "Not bad" : "무난해요", vm.QuickFeelingNeutralDisplay);
                Assert.Equal(isEn ? "Disappointing" : "아쉬워요", vm.QuickFeelingDisappointedDisplay);
            });
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    private static List<string> ParseCsvLine(string line)
    {
        var cells = new List<string>();
        var current = new StringBuilder();
        var inQuotes = false;
        for (var i = 0; i < line.Length; i++)
        {
            var c = line[i];
            if (inQuotes)
            {
                if (c == '"' && i + 1 < line.Length && line[i + 1] == '"')
                {
                    current.Append('"');
                    i++;
                }
                else if (c == '"')
                {
                    inQuotes = false;
                }
                else
                {
                    current.Append(c);
                }
            }
            else if (c == '"')
            {
                inQuotes = true;
            }
            else if (c == ',')
            {
                cells.Add(current.ToString());
                current.Clear();
            }
            else
            {
                current.Append(c);
            }
        }
        cells.Add(current.ToString());
        return cells;
    }
}
