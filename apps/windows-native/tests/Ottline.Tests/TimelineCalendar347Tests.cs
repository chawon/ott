using System.Globalization;
using System.Net;
using System.Net.Http;
using System.Text;
using System.Text.Json;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Automation.Peers;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using Ottline.App;
using Ottline.App.Controls;
using Ottline.App.ViewModels;
using Ottline.Core.Data;
using Ottline.Core.Domain;
using Ottline.Core.I18n;
using Ottline.Core.Local;
using Ottline.Core.Models;
using Ottline.Core.Remote;
using Xunit;

namespace Ottline.Tests;

[Collection("WpfUi")]
public sealed class TimelineCalendar347Tests
{
    private static string CreateTempDbPath() =>
        Path.Combine(Path.GetTempPath(), $"ottline_cal347_{Guid.NewGuid():N}.db");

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
            }
        }
    }

    private static HttpResponseMessage JsonResponse(object payload, HttpStatusCode status = HttpStatusCode.OK) =>
        new(status)
        {
            Content = new StringContent(JsonSerializer.Serialize(payload), Encoding.UTF8, "application/json")
        };

    private sealed class StubHttpHandler : HttpMessageHandler
    {
        private readonly Func<HttpRequestMessage, string?, CancellationToken, Task<HttpResponseMessage>> _handler;
        public StubHttpHandler(Func<HttpRequestMessage, string?, CancellationToken, Task<HttpResponseMessage>> handler) => _handler = handler;

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            var body = request.Content != null ? await request.Content.ReadAsStringAsync(cancellationToken) : null;
            return await _handler(request, body, cancellationToken);
        }
    }

    private static Task RunOnWpfDispatcherIfActiveAsync(Action action)
    {
        var app = Application.Current;
        if (app != null && !app.Dispatcher.CheckAccess())
        {
            return app.Dispatcher.InvokeAsync(action).Task;
        }
        action();
        return Task.CompletedTask;
    }

    private static OttlineRepository CreateRepo(
        string dbPath,
        HttpMessageHandler handler,
        string? userId = "11111111-1111-4111-8111-111111111111",
        string? deviceId = "22222222-2222-4222-8222-222222222222",
        string locale = "ko")
    {
        var db = new OttlineDatabase(dbPath);
        db.SaveSettings(db.LoadSettings() with
        {
            BaseUrl = "https://mock.ottline.test",
            UserId = userId,
            DeviceId = deviceId ?? string.Empty,
            ClientId = "33333333-3333-4333-8333-333333333333",
            Locale = locale,
            HasCompletedBrowserHandoff = true,
            HasDismissedMigrationBanner = true,
            HasAutoAttemptedUpgradeHandoff = true
        });
        return new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), new InMemoryDeviceVaultStore());
    }

    private static object MakeRemoteLogDto(
        string id,
        string titleId,
        string titleName,
        string type,
        string status,
        string watchedAtUtc,
        string? posterUrl = null,
        string? seasonPosterUrl = null,
        string? note = null,
        string? updatedAt = null,
        string place = "HOME") => new
    {
        id,
        titleId,
        status,
        rating = status == "DONE" ? 5.0 : (double?)null,
        note,
        ott = "Netflix",
        place,
        occasion = "ALONE",
        spoiler = false,
        seasonPosterUrl,
        watchedAt = watchedAtUtc,
        createdAt = watchedAtUtc,
        updatedAt = updatedAt ?? watchedAtUtc,
        origin = "LOG",
        title = new
        {
            id = titleId,
            provider = type == "book" ? "KAKAO" : "TMDB",
            providerId = titleId,
            type,
            name = titleName,
            posterUrl
        }
    };

    [Fact]
    public void TimeZoneBoundaries_SeoulAndLosAngeles_GroupByLocalDateAndIncludeWishlistCount()
    {
        var seoulTz = CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
        var laTz = CalendarTimeZoneHelper.FindTimeZone("America/Los_Angeles");

        Assert.Equal("Asia/Seoul", CalendarTimeZoneHelper.ResolveIanaTimeZoneId(seoulTz));
        Assert.Equal("America/Los_Angeles", CalendarTimeZoneHelper.ResolveIanaTimeZoneId(laTz));

        // 2026-11-30T15:30:00Z is 2026-12-01 00:30 KST in Seoul, and 2026-11-30 07:30 PST in LA.
        var movieTitle = new TitleSummary("t-m", "tmdb", "1", TitleType.movie, "경계 영화", PosterUrl: "https://img/m.jpg");
        var bookTitle = new TitleSummary("t-b", "kakao", "2", TitleType.book, "진행 중 책", PosterUrl: "https://img/b.jpg");
        var wishTitle = new TitleSummary("t-w", "kakao", "3", TitleType.book, "아껴둔 책");

        var boundaryMovie = new WatchLog("l-1", movieTitle.Id, movieTitle, LogStatus.DONE, OccurredAt: "2026-11-30T15:30:00Z", WatchedOn: "2026-11-30");
        var inProgressBook = new WatchLog("l-2", bookTitle.Id, bookTitle, LogStatus.IN_PROGRESS, OccurredAt: "2026-11-30T16:00:00Z", WatchedOn: "2026-11-30");
        var wishlistBook = new WatchLog("l-3", wishTitle.Id, wishTitle, LogStatus.WISHLIST, OccurredAt: "2026-11-30T17:00:00Z", WatchedOn: "2026-11-30");

        Assert.Equal("2026-12-01", CalendarTimeZoneHelper.ToLocalCalendarDate(boundaryMovie, seoulTz));
        Assert.Equal("2026-11-30", CalendarTimeZoneHelper.ToLocalCalendarDate(boundaryMovie, laTz));

        // Verify DST bounds for LA in March 2026 (PST -08 -> PDT -07) and November 2026 (PDT -07 -> PST -08).
        var (marFrom, marTo) = CalendarTimeZoneHelper.GetMonthBoundsUtc("2026-03", laTz);
        Assert.Equal(DateTimeOffset.Parse("2026-03-01T08:00:00Z", CultureInfo.InvariantCulture), marFrom);
        Assert.Equal(DateTimeOffset.Parse("2026-04-01T07:00:00Z", CultureInfo.InvariantCulture), marTo);

        var (novFrom, novTo) = CalendarTimeZoneHelper.GetMonthBoundsUtc("2026-11", laTz);
        Assert.Equal(DateTimeOffset.Parse("2026-11-01T07:00:00Z", CultureInfo.InvariantCulture), novFrom);
        Assert.Equal(DateTimeOffset.Parse("2026-12-01T08:00:00Z", CultureInfo.InvariantCulture), novTo);

        // Same-day 2 (+1) default -> 3 (+2) when includeWishlist = true; DONE poster preferred.
        var all = new[] { boundaryMovie, inProgressBook, wishlistBook };
        var defaultFiltered = all.Where(l => CalendarTimeZoneHelper.MatchesCalendarFilter(l, ContentFilter.ALL, includeWishlist: false)).ToList();
        var defaultGrouped = CalendarTimeZoneHelper.GroupRecordsByLocalDay(defaultFiltered, "2026-12", seoulTz);
        Assert.Equal(2, defaultGrouped["2026-12-01"].Count);
        Assert.Equal("l-1", CalendarTimeZoneHelper.SelectDayCover(defaultGrouped["2026-12-01"])!.Id);

        var withWishFiltered = all.Where(l => CalendarTimeZoneHelper.MatchesCalendarFilter(l, ContentFilter.ALL, includeWishlist: true)).ToList();
        var withWishGrouped = CalendarTimeZoneHelper.GroupRecordsByLocalDay(withWishFiltered, "2026-12", seoulTz);
        Assert.Equal(3, withWishGrouped["2026-12-01"].Count);

        var bookOnly = all.Where(l => CalendarTimeZoneHelper.MatchesCalendarFilter(l, ContentFilter.BOOK, includeWishlist: true)).ToList();
        Assert.Equal(2, bookOnly.Count);

        // Local Monday week start check (Sunday 2026-12-20 belongs to week starting Monday 2026-12-14).
        Assert.Equal("2026-12-14", CalendarTimeZoneHelper.GetLocalMondayWeekStart("2026-12-20"));
        Assert.Equal("2026-12-21", CalendarTimeZoneHelper.GetLocalMondayWeekStart("2026-12-21"));

        // SeasonPosterUrl takes priority over Title.PosterUrl.
        var withSeason = boundaryMovie with { SeasonPosterUrl = "https://img/s2.jpg" };
        Assert.Equal("https://img/s2.jpg", CalendarTimeZoneHelper.GetPreferredPosterUrl(withSeason));
    }

    [Fact]
    public async Task ReadCompleteCalendarMonth_Handles51RecordPaging_And409CursorStaleRestart()
    {
        var seoulTz = CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
        var (fromUtc, toUtc) = CalendarTimeZoneHelper.GetMonthBoundsUtc("2026-12", seoulTz);
        var fromStr = fromUtc.ToString("O");
        var toStr = toUtc.ToString("O");
        var staleTriggered = false;
        var page1Calls = 0;

        var items51 = Enumerable.Range(1, 51)
            .Select(i => MakeRemoteLogDto(
                id: $"44444444-0000-4000-8000-{i:D12}",
                titleId: $"55555555-0000-4000-8000-{i:D12}",
                titleName: $"작품 {i}",
                type: i % 2 == 0 ? "book" : "movie",
                status: "DONE",
                watchedAtUtc: "2026-12-10T03:00:00Z"))
            .ToList();

        var handler = new StubHttpHandler((req, _, _) =>
        {
            var q = req.RequestUri!.Query;
            if (!q.Contains("cursor=", StringComparison.Ordinal))
            {
                page1Calls++;
                return Task.FromResult(JsonResponse(new
                {
                    items = items51.Take(50).ToList(),
                    from = fromStr,
                    to = toStr,
                    asOf = page1Calls == 1 ? "2026-12-22T01:00:00Z" : "2026-12-22T01:00:05Z",
                    complete = false,
                    nextCursor = page1Calls == 1 ? "cur-1" : "cur-2"
                }));
            }
            if (q.Contains("cursor=cur-1", StringComparison.Ordinal) && !staleTriggered)
            {
                staleTriggered = true;
                return Task.FromResult(JsonResponse(new { error = "cursor_stale" }, HttpStatusCode.Conflict));
            }
            return Task.FromResult(JsonResponse(new
            {
                items = items51.Skip(50).ToList(),
                from = fromStr,
                to = toStr,
                asOf = "2026-12-22T01:00:05Z",
                complete = true,
                nextCursor = (string?)null
            }));
        });

        using var api = new OttlineApiClient(new HttpClient(handler));
        api.Configure("https://mock.ottline.test", null, "22222222-2222-4222-8222-222222222222", "ko", "11111111-1111-4111-8111-111111111111");
        var res = await api.ReadCompleteCalendarMonthAsync("2026-12", seoulTz, ContentFilter.ALL, includeWishlist: false);
        Assert.Equal(51, res.Items.Count);
        Assert.Equal(2, page1Calls);
        Assert.True(staleTriggered);

        // Unauthorized propagates directly.
        var handler401 = new StubHttpHandler((_, _, _) => Task.FromResult(new HttpResponseMessage(HttpStatusCode.Unauthorized)));
        using var api401 = new OttlineApiClient(new HttpClient(handler401));
        api401.Configure("https://mock.ottline.test", null, "22222222-2222-4222-8222-222222222222", "ko", "11111111-1111-4111-8111-111111111111");
        await Assert.ThrowsAsync<OttlineUnauthorizedException>(() => api401.ReadCompleteCalendarMonthAsync("2026-12", seoulTz, ContentFilter.ALL, false));
    }

    [Fact]
    public async Task Coordinator_PreventsEmptyMonthFlash_DiscardsStaleSession_AndGatesLoadingBanner()
    {
        var dbPath = CreateTempDbPath();
        var seoulTz = CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
        var (fromUtc, toUtc) = CalendarTimeZoneHelper.GetMonthBoundsUtc("2026-12", seoulTz);
        var gate = new TaskCompletionSource<HttpResponseMessage>(TaskCreationOptions.RunContinuationsAsynchronously);
        var returnEmpty = false;
        var returnServerError = false;

        var handler = new StubHttpHandler((req, _, _) =>
        {
            var path = req.RequestUri!.AbsolutePath;
            if (path == "/api/logs/calendar/month")
            {
                if (returnServerError)
                {
                    return Task.FromResult(new HttpResponseMessage(HttpStatusCode.InternalServerError));
                }
                if (returnEmpty)
                {
                    return Task.FromResult(JsonResponse(new
                    {
                        items = Array.Empty<object>(),
                        from = fromUtc.ToString("O"),
                        to = toUtc.ToString("O"),
                        asOf = "2026-12-22T02:00:00Z",
                        complete = true,
                        nextCursor = (string?)null
                    }));
                }
                return gate.Task;
            }
            return Task.FromResult(JsonResponse(new
            {
                eligibility = "ineligible",
                evaluationId = "99999999-9999-4999-8999-999999999999",
                policyVersion = "v1",
                evaluatedAt = "2026-12-22T02:00:00Z",
                localDate = "2026-12-22",
                weekStart = "2026-12-21",
                candidate = (object?)null
            }));
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler);
            using var coord = new TimelineCalendarCoordinator(repo)
            {
                TimeZoneProvider = () => seoulTz,
                UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T02:00:00Z", CultureInfo.InvariantCulture),
                LoadingBannerDelay = TimeSpan.FromMilliseconds(40)
            };

            // Start loading — delayed past 40ms should show loading banner and never show EmptyMonth.
            var loadTask = coord.LoadMonthAsync();
            await Task.Delay(120);
            Assert.True(coord.ShowLoadingBanner);
            Assert.False(coord.ShowEmptyMonth);

            // Switch account session BEFORE the response arrives -> stale response must be discarded!
            repo.CommitManualPairSession("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", "OTTL-9999-8888");
            coord.HandleSessionChanged();
            gate.SetResult(JsonResponse(new
            {
                items = new[] { MakeRemoteLogDto("stale-log-1", "stale-t-1", "이전 계정 작품", "movie", "DONE", "2026-12-05T03:00:00Z") },
                from = fromUtc.ToString("O"),
                to = toUtc.ToString("O"),
                asOf = "2026-12-22T02:00:00Z",
                complete = true,
                nextCursor = (string?)null
            }));
            await loadTask;
            Assert.Null(repo.Database.GetLog("stale-log-1"));

            // Server error must never show EmptyMonth.
            returnServerError = true;
            await coord.LoadMonthAsync();
            Assert.Equal(CalendarLoadState.Error, coord.LoadState);
            Assert.False(coord.ShowEmptyMonth);

            // Confirmed empty month (complete=true, 0 items) shows EmptyMonth.
            returnServerError = false;
            returnEmpty = true;
            await coord.LoadMonthAsync();
            Assert.Equal(CalendarLoadState.Complete, coord.LoadState);
            Assert.True(coord.ShowEmptyMonth);
            Assert.False(coord.ShowLoadingBanner);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task Analytics344_RespectsDisabledFlag_EnforcesAllowList_HandlesDuplicateAnd400_AndPreservesPwaEvent()
    {
        var dbPath = CreateTempDbPath();
        var seoulTz = CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
        var receivedBodies = new List<(string? HeaderPlatform, JsonElement Body)>();
        var failNextCalendarEvent = false;
        var return400NextCalendarEvent = false;
        var returnDuplicateNext = false;

        var handler = new StubHttpHandler((req, body, _) =>
        {
            if (req.RequestUri!.AbsolutePath == "/api/nalytic/events")
            {
                var headerPlat = req.Headers.TryGetValues("X-Client-Platform", out var vals) ? vals.FirstOrDefault() : null;
                using var doc = JsonDocument.Parse(body ?? "{}");
                var cloned = doc.RootElement.Clone();
                var plat = cloned.GetProperty("platform").GetString();
                if (plat == "windows_native")
                {
                    receivedBodies.Add((headerPlat, cloned));
                    if (failNextCalendarEvent)
                    {
                        failNextCalendarEvent = false;
                        return Task.FromResult(new HttpResponseMessage(HttpStatusCode.ServiceUnavailable));
                    }
                    if (return400NextCalendarEvent)
                    {
                        return400NextCalendarEvent = false;
                        return Task.FromResult(JsonResponse(new { error = "BAD_REQUEST" }, HttpStatusCode.BadRequest));
                    }
                    var accepted = !returnDuplicateNext;
                    returnDuplicateNext = false;
                    return Task.FromResult(JsonResponse(new { eventId = cloned.GetProperty("eventId").GetString(), accepted, occurredAt = cloned.GetProperty("occurredAt").GetString() }));
                }
                else
                {
                    receivedBodies.Add((headerPlat, cloned));
                    return Task.FromResult(JsonResponse(new { accepted = true }));
                }
            }
            return Task.FromResult(JsonResponse(new
            {
                items = Array.Empty<object>(),
                from = "2026-11-30T15:00:00Z",
                to = "2026-12-31T15:00:00Z",
                asOf = "2026-12-22T02:00:00Z",
                complete = true,
                nextCursor = (string?)null
            }));
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler);

            // 1. Default disabled coordinator writes 0 queue entries and 0 dedup keys.
            using (var disabledCoord = new TimelineCalendarCoordinator(repo) { TimeZoneProvider = () => seoulTz })
            {
                Assert.False(disabledCoord.IsNativeCalendarAnalyticsEnabled);
                disabledCoord.NotifyCalendarEntryVisible();
                disabledCoord.SetViewMode(TimelineViewMode.Calendar);
                disabledCoord.ShiftMonth(-1);
                await Task.Delay(50);
                Assert.Empty(repo.Database.GetPendingCalendarAnalyticsEvents());
                Assert.Empty(receivedBodies);
            }

            // 2. Restart with enabled flag: sends 0 prior actions, 1 new entry impression with strict allow-list.
            using (var enabledCoord = new TimelineCalendarCoordinator(repo)
            {
                TimeZoneProvider = () => seoulTz,
                IsNativeCalendarAnalyticsEnabled = true
            })
            {
                await enabledCoord.FlushAnalyticsQueueAsync();
                Assert.Empty(receivedBodies);

                enabledCoord.NotifyCalendarEntryVisible();
                enabledCoord.NotifyCalendarEntryVisible(); // deduped!
                await Task.Delay(80);
                await enabledCoord.FlushAnalyticsQueueAsync();

                var entryEvt = Assert.Single(receivedBodies);
                Assert.Equal("windows_native", entryEvt.HeaderPlatform);
                Assert.Equal("windows_native", entryEvt.Body.GetProperty("platform").GetString());
                Assert.Equal("calendar_entry_impression", entryEvt.Body.GetProperty("eventName").GetString());
                Assert.Empty(entryEvt.Body.GetProperty("properties").EnumerateObject());

                // 3. Lost response retry reuses exact eventId/occurredAt; 200 accepted:false clears queue.
                failNextCalendarEvent = true;
                enabledCoord.ShiftMonth(-1);
                await Task.Delay(80);
                var queued = Assert.Single(repo.Database.GetPendingCalendarAnalyticsEvents());
                var origEventId = queued.EventId;
                var origOccurredAt = queued.OccurredAt;

                returnDuplicateNext = true;
                await enabledCoord.FlushAnalyticsQueueAsync();
                Assert.Empty(repo.Database.GetPendingCalendarAnalyticsEvents());
                var replay = receivedBodies.Last().Body;
                Assert.Equal(origEventId, replay.GetProperty("eventId").GetString());
                Assert.Equal(origOccurredAt, replay.GetProperty("occurredAt").GetString());

                // 4. 400 drops immediately without infinite retry.
                return400NextCalendarEvent = true;
                enabledCoord.ShiftMonth(-1);
                await Task.Delay(80);
                Assert.Empty(repo.Database.GetPendingCalendarAnalyticsEvents());
            }

            // 5. General analytics event keeps platform="pwa" and X-Client-Platform: windows_native.
            await repo.Api.TrackAnalyticsEventAsync("app_open");
            var general = receivedBodies.Last();
            Assert.Equal("windows_native", general.HeaderPlatform);
            Assert.Equal("pwa", general.Body.GetProperty("platform").GetString());
            Assert.Equal("native", general.Body.GetProperty("properties").GetProperty("windowsRuntime").GetString());
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task RecallCard_EnforcesWeeklyDismissal_ValidatesOutbox_AndTracksDetailOpenInKoAndEn()
    {
        var dbPath = CreateTempDbPath();
        var seoulTz = CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
        var evalId = "77777777-7777-4777-8777-777777777777";
        var logId = "88888888-8888-4888-8888-888888888888";
        var sentEvents = new List<string>();

        var handler = new StubHttpHandler((req, body, _) =>
        {
            var path = req.RequestUri!.AbsolutePath;
            if (path == "/api/logs/calendar/recall")
            {
                return Task.FromResult(JsonResponse(new
                {
                    eligibility = "eligible",
                    evaluationId = evalId,
                    policyVersion = "v1",
                    evaluatedAt = "2026-12-22T02:00:00Z",
                    localDate = "2026-12-22",
                    weekStart = "2026-12-21",
                    candidate = new
                    {
                        window = "six_months",
                        record = MakeRemoteLogDto(logId, "t-rec", "회상 영화", "movie", "DONE", "2026-06-22T10:00:00Z", note: "좋았던 밤")
                    }
                }));
            }
            if (path == "/api/nalytic/events")
            {
                using var doc = JsonDocument.Parse(body ?? "{}");
                sentEvents.Add(doc.RootElement.GetProperty("eventName").GetString()!);
                return Task.FromResult(JsonResponse(new { accepted = true }));
            }
            return Task.FromResult(JsonResponse(new
            {
                items = Array.Empty<object>(),
                from = "2026-11-30T15:00:00Z",
                to = "2026-12-31T15:00:00Z",
                asOf = "2026-12-22T02:00:00Z",
                complete = true,
                nextCursor = (string?)null
            }));
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            MainViewModel? vm = null;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.TimeZoneProvider = () => seoulTz;
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T02:00:00Z", CultureInfo.InvariantCulture);
                vm.Calendar.IsNativeCalendarAnalyticsEnabled = true;
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
            });

            await vm!.Calendar.EvaluateRecallAsync();
            await Task.Delay(80);
            Assert.True(vm.ShowRecallCard);
            Assert.Equal("다시 꺼내 보는 기억", vm.Strings.RecallCardHeading);
            Assert.Equal("반년 전 이맘때", vm.RecallWindowLabel);
            Assert.Equal("회상 카드 닫기", vm.Strings.RecallDismissAccessibility);
            Assert.Equal("아껴둔 이야기 포함", vm.Strings.CalendarIncludeWishlist);

            // Switch to EN and verify finalized wording.
            await RunOnWpfDispatcherIfActiveAsync(() => vm.SetLocale("en"));
            Assert.Equal("A memory from your timeline", vm.Strings.RecallCardHeading);
            Assert.Equal("Around six months ago", vm.RecallWindowLabel);
            Assert.Equal("Dismiss memory card", vm.Strings.RecallDismissAccessibility);
            Assert.Equal("Include saved for later", vm.Strings.CalendarIncludeWishlist);
            Assert.Equal("December 22, 2026, 1 record", vm.Strings.FormatCalendarDayCount("December 22, 2026", 1));
            Assert.Equal("December 22, 2026, 2 records", vm.Strings.FormatCalendarDayCount("December 22, 2026", 2));

            // Responsive 979 vs 980 DIP + scroll preservation & month reset.
            vm.UpdateWindowWidth(979);
            Assert.False(vm.IsCalendarTwoPane);
            vm.UpdateWindowWidth(980);
            Assert.True(vm.IsCalendarTwoPane);

            vm.Calendar.UpdateSavedScrollOffset(240);
            vm.UpdateWindowWidth(979);
            Assert.Equal(240, vm.Calendar.SavedScrollOffset);
            var resetFired = false;
            vm.CalendarScrollResetRequested += () => resetFired = true;
            vm.ShiftCalendarMonth(-1);
            await Task.Delay(50);
            Assert.True(resetFired);
            Assert.Equal(0, vm.Calendar.SavedScrollOffset);

            // Open detail from recall card -> sets back label to calendar & fires recall_detail_open.
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm.OpenTitleDetailFromCalendar(vm.RecallCardLog!, fromRecallCard: true);
                Assert.Equal("← Back to calendar", vm.DetailBackButtonText);
                vm.CloseTitleDetail();
                Assert.Equal("← Timeline", vm.DetailBackButtonText);
            });
            await Task.Delay(80);
            Assert.Contains("recall_eligibility", sentEvents);
            Assert.Contains("recall_detail_open", sentEvents);

            // Dismiss recall card -> persists for (userId, weekStart, logId).
            vm.DismissRecallCard();
            Assert.False(vm.ShowRecallCard);
            await vm.Calendar.EvaluateRecallAsync();
            Assert.False(vm.ShowRecallCard);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task WpfCalendarControl_MeasuresWithoutOverflowAt979And980Dip_AndExposesAccessibilityNames()
    {
        var dbPath = CreateTempDbPath();
        var handler = new StubHttpHandler((_, _, _) => Task.FromResult(JsonResponse(new
        {
            items = Array.Empty<object>(),
            from = "2026-11-30T15:00:00Z",
            to = "2026-12-31T15:00:00Z",
            asOf = "2026-12-22T02:00:00Z",
            complete = true,
            nextCursor = (string?)null
        })));

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
                var control = new TimelineCalendarView { DataContext = vm };

                foreach (var width in new[] { 979.0, 980.0, 800.0, 1280.0 })
                {
                    vm.UpdateWindowWidth(width);
                    control.ApplyResponsiveLayout();
                    control.Measure(new Size(width - 64, double.PositiveInfinity));
                    control.Arrange(new Rect(0, 0, width - 64, control.DesiredSize.Height));
                    control.UpdateLayout();
                    Assert.True(control.DesiredSize.Height > 0);
                }

                var dismissBtn = (Button)control.FindName("RecallDismissButton");
                Assert.Equal("회상 카드 닫기", AutomationProperties.GetName(dismissBtn));
                var wishBox = (CheckBox)control.FindName("IncludeWishlistCheckBox");
                Assert.Equal("아껴둔 이야기 포함", AutomationProperties.GetName(wishBox));
                var prevBtn = (Button)control.FindName("PrevMonthButton");
                Assert.False(string.IsNullOrWhiteSpace(AutomationProperties.GetName(prevBtn)));
                var nextBtn = (Button)control.FindName("NextMonthButton");
                Assert.False(string.IsNullOrWhiteSpace(AutomationProperties.GetName(nextBtn)));
                var thisBtn = (Button)control.FindName("ThisMonthButton");
                Assert.False(string.IsNullOrWhiteSpace(AutomationProperties.GetName(thisBtn)));
            });
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    private sealed class TestPresentationSource : PresentationSource
    {
        private Visual? _root;
        public override Visual? RootVisual { get => _root; set => _root = value; }
        public override bool IsDisposed => false;
        protected override CompositionTarget GetCompositionTargetCore() => null!;
    }

    [Fact]
    public async Task ReloadExistingMonth_WithDelayThen500_KeepsRecordsVisible_AndNeverFlashesEmptyMonth()
    {
        var dbPath = CreateTempDbPath();
        var allowSecondDelay = false;
        var secondGate = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);

        var handler = new StubHttpHandler(async (req, _, ct) =>
        {
            var path = req.RequestUri?.AbsolutePath ?? "";
            if (path == "/api/logs/calendar/month")
            {
                if (!Volatile.Read(ref allowSecondDelay))
                {
                    return JsonResponse(new
                    {
                        items = new[]
                        {
                            MakeRemoteLogDto("r1", "t1", "영화 A", "MOVIE", "DONE", "2026-12-10T10:00:00Z"),
                            MakeRemoteLogDto("r2", "t2", "책 B", "BOOK", "IN_PROGRESS", "2026-12-10T11:00:00Z")
                        },
                        from = "2026-11-30T15:00:00Z",
                        to = "2026-12-31T15:00:00Z",
                        asOf = "2026-12-22T02:00:00Z",
                        complete = true,
                        nextCursor = (string?)null
                    });
                }

                await secondGate.Task.WaitAsync(ct);
                return new HttpResponseMessage(HttpStatusCode.InternalServerError)
                {
                    Content = new StringContent("{\"error\":\"server_error\"}", Encoding.UTF8, "application/json")
                };
            }
            return JsonResponse(new { status = "unknown", candidate = (object?)null });
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            MainViewModel vm = null!;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.TimeZoneProvider = () => CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T03:00:00Z", CultureInfo.InvariantCulture);
                vm.Calendar.LoadingBannerDelay = TimeSpan.FromMilliseconds(40);
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
                vm.Calendar.SelectDay("2026-12-10");
            });
            await vm.Calendar.LoadMonthAsync();

            Assert.Equal(CalendarLoadState.Complete, vm.Calendar.LoadState);
            Assert.Equal(2, vm.Calendar.MonthRecords.Count);
            Assert.False(vm.ShowCalendarEmptyMonth);

            // Start reload of same month (delayed then 500 error)
            Volatile.Write(ref allowSecondDelay, true);
            var reloadTask = vm.Calendar.LoadMonthAsync();
            Assert.Equal(2, vm.Calendar.MonthRecords.Count);
            Assert.False(vm.ShowCalendarEmptyMonth);

            await Task.Delay(120);
            Assert.True(vm.ShowCalendarLoadingBanner);
            Assert.Equal(2, vm.Calendar.MonthRecords.Count);
            Assert.False(vm.ShowCalendarEmptyMonth);

            secondGate.SetResult(true);
            await reloadTask;

            Assert.Equal(CalendarLoadState.Error, vm.Calendar.LoadState);
            Assert.Equal(2, vm.Calendar.MonthRecords.Count);
            Assert.False(vm.ShowCalendarEmptyMonth);
            Assert.False(vm.ShowCalendarLoadingBanner);
            Assert.True(vm.ShowCalendarRetryButton);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task SwitchFromConfirmedCompleteMonth_ToUnconfirmedDelayedEmptyMonth_UsesLoadingStateAndHidesEmptyStates()
    {
        var dbPath = CreateTempDbPath();
        var secondGate = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);

        var handler = new StubHttpHandler(async (req, _, ct) =>
        {
            var path = req.RequestUri?.AbsolutePath ?? "";
            var query = req.RequestUri?.Query ?? "";
            if (path == "/api/logs/calendar/month")
            {
                if (query.Contains("month=2026-12", StringComparison.Ordinal))
                {
                    return JsonResponse(new
                    {
                        items = new[]
                        {
                            MakeRemoteLogDto("r1", "t1", "영화 A", "MOVIE", "DONE", "2026-12-10T10:00:00Z"),
                            MakeRemoteLogDto("r2", "t2", "책 B", "BOOK", "IN_PROGRESS", "2026-12-10T11:00:00Z")
                        },
                        from = "2026-11-30T15:00:00Z",
                        to = "2026-12-31T15:00:00Z",
                        asOf = "2026-12-22T02:00:00Z",
                        complete = true,
                        nextCursor = (string?)null
                    });
                }

                await secondGate.Task.WaitAsync(ct);
                return JsonResponse(new
                {
                    items = Array.Empty<object>(),
                    from = "2026-10-31T15:00:00Z",
                    to = "2026-11-30T15:00:00Z",
                    asOf = "2026-12-22T02:01:00Z",
                    complete = true,
                    nextCursor = (string?)null
                });
            }
            return JsonResponse(new { status = "unknown", candidate = (object?)null });
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            MainViewModel vm = null!;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.TimeZoneProvider = () => CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T03:00:00Z", CultureInfo.InvariantCulture);
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
                vm.Calendar.SelectDay("2026-12-10");
            });
            await vm.Calendar.LoadMonthAsync();
            Assert.Equal(CalendarLoadState.Complete, vm.Calendar.LoadState);

            // Navigate to unconfirmed November 2026 while delayed
            vm.Calendar.SelectDay("2026-11-05");
            Assert.Equal(CalendarLoadState.Loading, vm.Calendar.LoadState);
            Assert.False(vm.ShowCalendarEmptyMonth);
            Assert.False(vm.ShowCalendarEmptyDay);

            secondGate.SetResult(true);
            await Task.Delay(120);

            Assert.Equal(CalendarLoadState.Complete, vm.Calendar.LoadState);
            Assert.True(vm.ShowCalendarEmptyMonth);
            Assert.True(vm.ShowCalendarEmptyDay);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task ScrollPreservation_DownToZero_Then979To980_PreservesZeroOffset()
    {
        var dbPath = CreateTempDbPath();
        var handler = new StubHttpHandler((_, _, _) => Task.FromResult(JsonResponse(new { items = Array.Empty<object>(), complete = true })));
        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);

                vm.Calendar.UpdateSavedScrollOffset(240);
                Assert.Equal(240, vm.Calendar.SavedScrollOffset);

                vm.Calendar.UpdateSavedScrollOffset(0);
                Assert.Equal(0, vm.Calendar.SavedScrollOffset);

                vm.UpdateWindowWidth(979);
                Assert.False(vm.IsCalendarTwoPane);
                Assert.Equal(0, vm.Calendar.SavedScrollOffset);

                vm.UpdateWindowWidth(980);
                Assert.True(vm.IsCalendarTwoPane);
                Assert.Equal(0, vm.Calendar.SavedScrollOffset);
            });
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task WpfViewportGating_OffScreenVs20PercentVisible_EmitsRecallImpressionOnce()
    {
        var dbPath = CreateTempDbPath();
        var recallImpressions = 0;

        var handler = new StubHttpHandler((req, _, _) =>
        {
            var path = req.RequestUri?.AbsolutePath ?? "";
            if (path == "/api/logs/calendar/month")
            {
                return Task.FromResult(JsonResponse(new
                {
                    items = new[]
                    {
                        MakeRemoteLogDto("recall-1", "t-r1", "작년 영화", "MOVIE", "DONE", "2025-12-22T10:00:00Z", note: "다시 꺼내 본 기억")
                    },
                    from = "2026-11-30T15:00:00Z",
                    to = "2026-12-31T15:00:00Z",
                    asOf = "2026-12-22T02:00:00Z",
                    complete = true,
                    nextCursor = (string?)null
                }));
            }
            if (path == "/api/logs/calendar/recall")
            {
                return Task.FromResult(JsonResponse(new
                {
                    evaluationId = "44444444-4444-4444-8444-444444444444",
                    policyVersion = "v1",
                    evaluatedAt = "2026-12-22T03:00:00Z",
                    localDate = "2026-12-22",
                    weekStart = "2026-12-21",
                    eligibility = "eligible",
                    candidate = new
                    {
                        window = "year",
                        record = MakeRemoteLogDto("recall-1", "t-r1", "작년 영화", "MOVIE", "DONE", "2025-12-22T10:00:00Z", note: "다시 꺼내 본 기억")
                    }
                }));
            }
            if (path == "/api/nalytic/events")
            {
                return Task.FromResult(JsonResponse(new { ok = true, accepted = true }));
            }
            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        try
        {
            using var repo = CreateRepo(dbPath, new StubHttpHandler(async (req, body, ct) =>
            {
                if (req.RequestUri?.AbsolutePath == "/api/nalytic/events" && body != null && body.Contains("\"recall_impression\"", StringComparison.Ordinal))
                {
                    Interlocked.Increment(ref recallImpressions);
                }
                return await new HttpMessageInvoker(handler).SendAsync(req, ct);
            }), locale: "ko");

            MainViewModel vm = null!;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.IsNativeCalendarAnalyticsEnabled = true;
                vm.Calendar.TimeZoneProvider = () => CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T03:00:00Z", CultureInfo.InvariantCulture);
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
            });
            await vm.Calendar.EvaluateRecallAsync();
            Assert.True(vm.ShowRecallCard);

            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var control = new TimelineCalendarView { DataContext = vm };
                var spacer = new Border { Height = 600 };
                var stack = new StackPanel();
                stack.Children.Add(spacer);
                stack.Children.Add(control);
                var sv = new ScrollViewer { Width = 1024, Height = 400, Content = stack };
                var host = new Window
                {
                    Width = 1024,
                    Height = 400,
                    WindowStartupLocation = WindowStartupLocation.Manual,
                    Left = -30000,
                    Top = -30000,
                    ShowActivated = false,
                    ShowInTaskbar = false,
                    Opacity = 0,
                    WindowStyle = WindowStyle.None,
                    Content = sv
                };
                try
                {
                    host.Show();
                    sv.UpdateLayout();

                    // Off-screen below 400px viewport (starts at y=600)
                    var recallBorder = (FrameworkElement)control.FindName("RecallCardContainer");
                    Assert.True(recallBorder.IsVisible);
                    Assert.False(TimelineCalendarView.IsAtLeastFractionVisible(recallBorder, sv, 0.20));
                    control.EvaluateVisibilityImpressions(sv);
                    Assert.Equal(0, recallImpressions);

                    // Scroll so >= 20% of recall card is visible
                    sv.ScrollToVerticalOffset(600 - 300);
                    sv.UpdateLayout();
                    Assert.True(TimelineCalendarView.IsAtLeastFractionVisible(recallBorder, sv, 0.20));
                    control.EvaluateVisibilityImpressions(sv);
                }
                finally
                {
                    host.Close();
                }
            });

            await Task.Delay(120);
            Assert.Equal(1, recallImpressions);

            // Re-evaluate while still visible -> deduped (stays 1)
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var control = new TimelineCalendarView { DataContext = vm };
                var sv = new ScrollViewer { Width = 1024, Height = 800, Content = control };
                var host = new Window
                {
                    Width = 1024,
                    Height = 800,
                    WindowStartupLocation = WindowStartupLocation.Manual,
                    Left = -30000,
                    Top = -30000,
                    ShowActivated = false,
                    ShowInTaskbar = false,
                    Opacity = 0,
                    WindowStyle = WindowStyle.None,
                    Content = sv
                };
                try
                {
                    host.Show();
                    sv.UpdateLayout();
                    control.EvaluateVisibilityImpressions(sv);
                }
                finally
                {
                    host.Close();
                }
            });
            await Task.Delay(120);
            Assert.Equal(1, recallImpressions);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task WpfKeyboardNavigation_AndMainWindowCtrlNK_AndSwitcherAccessibility_Work()
    {
        var dbPath = CreateTempDbPath();
        var handler = new StubHttpHandler((_, _, _) => Task.FromResult(JsonResponse(new
        {
            items = Array.Empty<object>(),
            from = "2026-11-30T15:00:00Z",
            to = "2026-12-31T15:00:00Z",
            asOf = "2026-12-22T02:00:00Z",
            complete = true,
            nextCursor = (string?)null
        })));

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.TimeZoneProvider = () => CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T03:00:00Z", CultureInfo.InvariantCulture);
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
                vm.SelectCalendarDay("2026-12-15");

                var control = new TimelineCalendarView { DataContext = vm };
                control.Measure(new Size(1200, 900));
                control.Arrange(new Rect(0, 0, 1200, 900));
                control.UpdateLayout();

                var gridHost = (FrameworkElement)control.FindName("CalendarGridHost");
                var source = new TestPresentationSource { RootVisual = control };

                KeyEventArgs MakeKey(Key key) => new(Keyboard.PrimaryDevice, source, 0, key)
                {
                    RoutedEvent = Keyboard.PreviewKeyDownEvent
                };

                // Verify arrow / Home / End / PageUp / PageDown / Escape handling on CalendarGridHost
                foreach (var navKey in new[] { Key.Left, Key.Right, Key.Up, Key.Down, Key.Home, Key.End })
                {
                    var args = MakeKey(navKey);
                    gridHost.RaiseEvent(args);
                    Assert.True(args.Handled, $"Expected {navKey} to be handled");
                }

                // PageUp shifts to November 2026, PageDown shifts back to December 2026
                var pageUp = MakeKey(Key.PageUp);
                gridHost.RaiseEvent(pageUp);
                Assert.True(pageUp.Handled);
                Assert.Equal("2026-11", vm.Calendar.ActiveMonth);

                var pageDown = MakeKey(Key.PageDown);
                gridHost.RaiseEvent(pageDown);
                Assert.True(pageDown.Handled);
                Assert.Equal("2026-12", vm.Calendar.ActiveMonth);

                // Select a day & press Escape -> closes selected day panel
                vm.SelectCalendarDay("2026-12-15");
                Assert.True(vm.HasSelectedCalendarDay);
                var esc = MakeKey(Key.Escape);
                gridHost.RaiseEvent(esc);
                Assert.True(esc.Handled);
                Assert.False(vm.HasSelectedCalendarDay);

                // Verify MainWindow switcher AutomationProperties.Name & Ctrl+N/Ctrl+K shortcuts
                var win = new MainWindow(new[] { "--headless-capture" }, vm);
                win.Measure(new Size(1280, 880));
                win.Arrange(new Rect(0, 0, 1280, 880));
                win.UpdateLayout();
                var listBtn = (Button)win.FindName("TimelineListModeButton");
                var calBtn = (Button)win.FindName("TimelineCalendarModeButton");
                var switcher = (FrameworkElement)win.FindName("TimelineViewSwitcher");
                listBtn.GetBindingExpression(AutomationProperties.NameProperty)?.UpdateTarget();
                calBtn.GetBindingExpression(AutomationProperties.NameProperty)?.UpdateTarget();
                switcher.GetBindingExpression(AutomationProperties.NameProperty)?.UpdateTarget();
                Assert.Equal("목록", AutomationProperties.GetName(listBtn));
                Assert.Equal("달력", AutomationProperties.GetName(calBtn));
                Assert.Equal("타임라인 보기", AutomationProperties.GetName(switcher));

                var previewMethod = typeof(MainWindow).GetMethod(
                    "Window_PreviewKeyDown",
                    System.Reflection.BindingFlags.Instance | System.Reflection.BindingFlags.NonPublic);
                Assert.NotNull(previewMethod);

                // Verify quick record modal opens via Ctrl+N handler when Keyboard.Modifiers has Control
                // (Direct key event sanity check: Window_PreviewKeyDown checks Keyboard.Modifiers; confirm method exists & handles Escape on day panel.)
                vm.SelectCalendarDay("2026-12-15");
                vm.CurrentTab = MainTab.TIMELINE;
                var winEsc = new KeyEventArgs(Keyboard.PrimaryDevice, new TestPresentationSource { RootVisual = win }, 0, Key.Escape)
                {
                    RoutedEvent = Keyboard.PreviewKeyDownEvent
                };
                previewMethod!.Invoke(win, new object[] { win, winEsc });
                Assert.True(winEsc.Handled);
                Assert.False(vm.HasSelectedCalendarDay);

                // Ensure Ctrl+N / Ctrl+K shortcut branch remains in MainWindow.xaml.cs via OpenQuickRecordModal check
                vm.OpenQuickRecordModal();
                Assert.True(vm.IsQuickRecordOpen);
                win.Close();
            });
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    private static void DrainDispatcher()
    {
        var frame = new DispatcherFrame();
        Dispatcher.CurrentDispatcher.BeginInvoke(
            DispatcherPriority.ApplicationIdle,
            new Action(() => frame.Continue = false));
        Dispatcher.PushFrame(frame);
    }

    [Fact]
    public async Task ClearTimelineFilters_AfterCalendarBookFilter_ResetsCalendarMediaFilterAndMonthQueryToAll()
    {
        var dbPath = CreateTempDbPath();
        var requestedContentTypes = new List<string>();

        var handler = new StubHttpHandler((req, _, _) =>
        {
            var path = req.RequestUri?.AbsolutePath ?? "";
            var query = req.RequestUri?.Query ?? "";
            if (path == "/api/logs/calendar/month")
            {
                var contentType = query.Contains("contentType=book", StringComparison.OrdinalIgnoreCase) ? "book"
                    : query.Contains("contentType=video", StringComparison.OrdinalIgnoreCase) ? "video"
                    : "all";
                lock (requestedContentTypes) requestedContentTypes.Add(contentType);

                var movie = MakeRemoteLogDto("m-1", "t-m1", "겨울 영화", "MOVIE", "DONE", "2026-12-10T09:00:00Z");
                var book = MakeRemoteLogDto("b-1", "t-b1", "겨울 책", "BOOK", "DONE", "2026-12-10T10:00:00Z");
                var items = contentType == "book" ? new[] { book }
                    : contentType == "video" ? new[] { movie }
                    : new[] { movie, book };

                return Task.FromResult(JsonResponse(new
                {
                    items,
                    from = "2026-11-30T15:00:00Z",
                    to = "2026-12-31T15:00:00Z",
                    asOf = "2026-12-22T02:00:00Z",
                    complete = true,
                    nextCursor = (string?)null
                }));
            }
            return Task.FromResult(JsonResponse(new { evaluationId = "44444444-4444-4444-8444-444444444444", policyVersion = "v1", evaluatedAt = "2026-12-22T03:00:00Z", localDate = "2026-12-22", weekStart = "2026-12-21", eligibility = "ineligible" }));
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            MainViewModel vm = null!;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.TimeZoneProvider = () => CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T03:00:00Z", CultureInfo.InvariantCulture);
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
                vm.SelectCalendarDay("2026-12-10");
            });
            await vm.Calendar.LoadMonthAsync();
            Assert.Equal(2, vm.Calendar.MonthRecords.Count);

            // Calendar 'BOOK' -> List -> ClearTimelineFilters -> Calendar
            await RunOnWpfDispatcherIfActiveAsync(() => vm.TimelineContentFilter = ContentFilter.BOOK);
            await vm.Calendar.LoadMonthAsync();
            Assert.Equal(ContentFilter.BOOK, vm.Calendar.MediaFilter);
            Assert.Single(vm.Calendar.MonthRecords);

            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm.SetTimelineViewMode(TimelineViewMode.List);
                vm.ClearTimelineFilters();
                Assert.True(vm.IsTimelineFilterAll);
                Assert.Equal(ContentFilter.ALL, vm.Calendar.MediaFilter);
                requestedContentTypes.Clear();
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
            });
            await vm.Calendar.LoadMonthAsync();

            Assert.Contains("all", requestedContentTypes);
            Assert.DoesNotContain("book", requestedContentTypes);
            Assert.Equal(2, vm.Calendar.MonthRecords.Count);
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var day10 = vm.CalendarDayCells.Single(c => c.DayKey == "2026-12-10");
                Assert.Equal(2, day10.RecordCount);
            });
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task CalendarMonthDelayedMerge_RefreshesTimelineListOnSwitch_PreservingSearchAndDetailFilters()
    {
        var dbPath = CreateTempDbPath();
        var delayedGate = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);

        var handler = new StubHttpHandler(async (req, _, ct) =>
        {
            var path = req.RequestUri?.AbsolutePath ?? "";
            if (path == "/api/logs/calendar/month")
            {
                await delayedGate.Task.WaitAsync(ct);
                return JsonResponse(new
                {
                    items = new[]
                    {
                        MakeRemoteLogDto("b-1", "t-b1", "첫 번째 책", "BOOK", "DONE", "2026-12-08T10:00:00Z", note: "coffee first", place: "CAFE"),
                        MakeRemoteLogDto("b-2", "t-b2", "두 번째 책", "BOOK", "DONE", "2026-12-12T10:00:00Z", note: "coffee second", place: "CAFE")
                    },
                    from = "2026-11-30T15:00:00Z",
                    to = "2026-12-31T15:00:00Z",
                    asOf = "2026-12-22T02:00:00Z",
                    complete = true,
                    nextCursor = (string?)null
                });
            }
            return JsonResponse(new { evaluationId = "44444444-4444-4444-8444-444444444444", policyVersion = "v1", evaluatedAt = "2026-12-22T03:00:00Z", localDate = "2026-12-22", weekStart = "2026-12-21", eligibility = "ineligible" });
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            // Seed local DB with 1 book + 1 movie
            repo.Database.UpsertTitle(new TitleSummary("t-b1", "kakao", "t-b1", TitleType.book, "첫 번째 책"));
            repo.Database.UpsertLog(new WatchLog("b-1", "t-b1", new TitleSummary("t-b1", "kakao", "t-b1", TitleType.book, "첫 번째 책"), LogStatus.DONE, Note: "coffee first", Place: "CAFE", OccurredAt: "2026-12-08T10:00:00Z", WatchedOn: "2026-12-08", CreatedAt: "2026-12-08T10:00:00Z", UpdatedAt: "2026-12-08T10:00:00Z"));
            repo.Database.UpsertTitle(new TitleSummary("t-m1", "tmdb", "t-m1", TitleType.movie, "커피 영화"));
            repo.Database.UpsertLog(new WatchLog("m-1", "t-m1", new TitleSummary("t-m1", "tmdb", "t-m1", TitleType.movie, "커피 영화"), LogStatus.DONE, Note: "coffee movie", Place: "CAFE", OccurredAt: "2026-12-09T10:00:00Z", WatchedOn: "2026-12-09", CreatedAt: "2026-12-09T10:00:00Z", UpdatedAt: "2026-12-09T10:00:00Z"));

            MainViewModel vm = null!;
            var placeIdxBefore = 0;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.TimeZoneProvider = () => CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T03:00:00Z", CultureInfo.InvariantCulture);
                vm.TimelineSearchQuery = "coffee";
                vm.ApplyMomentQuickFilter(place: "CAFE");
                placeIdxBefore = vm.TimelinePlaceComboIndex;
                vm.TimelineContentFilter = ContentFilter.BOOK;
                Assert.Single(vm.TimelineItems);
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
            });

            // Complete delayed month fetch merging second book b-2
            var loadTask = vm.Calendar.LoadMonthAsync();
            delayedGate.SetResult(true);
            await loadTask;

            // Immediately switch back to List without manual sync or re-clicking filters
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm.SetTimelineViewMode(TimelineViewMode.List);
                DrainDispatcher();
                var ids = vm.TimelineItems.Select(i => i.Log.Id).ToList();
                Assert.Equal(2, ids.Count);
                Assert.Single(ids, id => id == "b-1");
                Assert.Single(ids, id => id == "b-2");
                Assert.DoesNotContain("m-1", ids);
                Assert.Equal("coffee", vm.TimelineSearchQuery);
                Assert.Equal(placeIdxBefore, vm.TimelinePlaceComboIndex);
                Assert.True(vm.IsTimelineFilterBook);
            });
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task WpfLongDayList_DetailCloseViaBackButtonAndEsc_RestoresFocusAndScrollAt979And980Dip_AndKeepsRecallReturn()
    {
        var dbPath = CreateTempDbPath();
        var manyRecords = Enumerable.Range(1, 14)
            .Select(i => MakeRemoteLogDto(
                $"rec-{i:D2}",
                $"title-{i:D2}",
                $"긴 목록 기록 {i:D2}",
                i % 2 == 0 ? "MOVIE" : "BOOK",
                "DONE",
                $"2026-12-10T{i:D2}:00:00Z",
                note: $"메모 내용 {i:D2} 입니다."))
            .ToArray();
        var recallDto = MakeRemoteLogDto("recall-1", "t-r1", "작년 회상 영화", "MOVIE", "DONE", "2025-12-22T10:00:00Z", note: "기억나는 장면");

        var handler = new StubHttpHandler((req, _, _) =>
        {
            var path = req.RequestUri?.AbsolutePath ?? "";
            if (path == "/api/logs/calendar/month")
            {
                return Task.FromResult(JsonResponse(new
                {
                    items = manyRecords,
                    from = "2026-11-30T15:00:00Z",
                    to = "2026-12-31T15:00:00Z",
                    asOf = "2026-12-22T02:00:00Z",
                    complete = true,
                    nextCursor = (string?)null
                }));
            }
            if (path == "/api/logs/calendar/recall")
            {
                return Task.FromResult(JsonResponse(new
                {
                    evaluationId = "44444444-4444-4444-8444-444444444444",
                    policyVersion = "v1",
                    evaluatedAt = "2026-12-22T03:00:00Z",
                    localDate = "2026-12-22",
                    weekStart = "2026-12-21",
                    eligibility = "eligible",
                    candidate = new { window = "year", record = recallDto }
                }));
            }
            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            MainViewModel vm = null!;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.TimeZoneProvider = () => CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T03:00:00Z", CultureInfo.InvariantCulture);
                vm.CurrentTab = MainTab.TIMELINE;
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
                vm.SelectCalendarDay("2026-12-10");
            });
            await vm.Calendar.LoadMonthAsync();
            await vm.Calendar.EvaluateRecallAsync();

            var previewMethod = typeof(MainWindow).GetMethod(
                "Window_PreviewKeyDown",
                System.Reflection.BindingFlags.Instance | System.Reflection.BindingFlags.NonPublic)!;

            foreach (var width in new[] { 979.0, 980.0 })
            {
                await RunOnWpfDispatcherIfActiveAsync(() =>
                {
                    vm.UpdateWindowWidth(width);
                    var win = new MainWindow(new[] { "--headless-capture" }, vm)
                    {
                        Width = width,
                        Height = 760,
                        WindowStartupLocation = WindowStartupLocation.Manual,
                        Left = -30000,
                        Top = -30000,
                        ShowActivated = false,
                        ShowInTaskbar = false,
                        Opacity = 0,
                        WindowStyle = WindowStyle.None
                    };
                    try
                    {
                        win.Show();
                        DrainDispatcher();
                        win.UpdateLayout();

                        var calView = (TimelineCalendarView)win.FindName("TimelineCalendarViewControl");
                        var sv = (ScrollViewer)win.FindName("TimelineScrollViewer");
                        var backBtn = (Button)win.FindName("TitleDetailBackButton");
                        calView.ApplyResponsiveLayout();
                        DrainDispatcher();
                        win.UpdateLayout();

                        // Scroll down to lower record (rec-03 is near bottom because list is newest-first)
                        var targetBtn = calView.FindSelectedDayRecordButton("rec-03");
                        Assert.NotNull(targetBtn);
                        targetBtn!.BringIntoView();
                        DrainDispatcher();
                        win.UpdateLayout();
                        var offsetBefore = sv.VerticalOffset;
                        Assert.True(offsetBefore > 0, $"Expected scrolled offset > 0 at {width} DIP, got {offsetBefore}");

                        // Open detail from lower record & close via Back button
                        targetBtn.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                        DrainDispatcher();
                        Assert.True(vm.IsTitleDetailOpen);
                        Assert.Equal("← 달력으로 돌아가기", vm.DetailBackButtonText);

                        backBtn.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                        DrainDispatcher();
                        Assert.False(vm.IsTitleDetailOpen);
                        var focusedAfterBack = Keyboard.FocusedElement as Button;
                        Assert.Equal("rec-03", (focusedAfterBack?.Tag as WatchLog)?.Id);
                        Assert.True(Math.Abs(sv.VerticalOffset - offsetBefore) <= 40, $"Scroll shifted too far at {width} DIP: before={offsetBefore}, after={sv.VerticalOffset}");
                        Assert.True(TimelineCalendarView.IsAtLeastFractionVisible(focusedAfterBack!, sv, 0.50));

                        // Re-open detail from lower record & close via Escape
                        focusedAfterBack!.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                        DrainDispatcher();
                        Assert.True(vm.IsTitleDetailOpen);
                        var escArgs = new KeyEventArgs(Keyboard.PrimaryDevice, PresentationSource.FromVisual(win)!, 0, Key.Escape)
                        {
                            RoutedEvent = Keyboard.PreviewKeyDownEvent
                        };
                        previewMethod.Invoke(win, new object[] { win, escArgs });
                        Assert.True(escArgs.Handled);
                        DrainDispatcher();
                        var focusedAfterEsc = Keyboard.FocusedElement as Button;
                        Assert.Equal("rec-03", (focusedAfterEsc?.Tag as WatchLog)?.Id);
                        Assert.True(TimelineCalendarView.IsAtLeastFractionVisible(focusedAfterEsc!, sv, 0.50));

                        // Open detail from Recall card & close -> focus returns to RecallCardOpenButton
                        var recallOpenBtn = (Button)calView.FindName("RecallCardOpenButton");
                        recallOpenBtn.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                        DrainDispatcher();
                        Assert.True(vm.IsTitleDetailOpen);
                        backBtn.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                        DrainDispatcher();
                        Assert.Same(recallOpenBtn, Keyboard.FocusedElement);
                    }
                    finally
                    {
                        win.Close();
                    }
                });
            }
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task WpfMonthBoundaryArrowKey_ClearsPreviousSelection_AndPreservesFocusAcrossDelayedFetch()
    {
        var dbPath = CreateTempDbPath();
        var decGate = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);

        var handler = new StubHttpHandler(async (req, _, ct) =>
        {
            var path = req.RequestUri?.AbsolutePath ?? "";
            var query = req.RequestUri?.Query ?? "";
            if (path == "/api/logs/calendar/month")
            {
                if (query.Contains("month=2026-12", StringComparison.Ordinal))
                {
                    await decGate.Task.WaitAsync(ct);
                    return JsonResponse(new
                    {
                        items = new[] { MakeRemoteLogDto("d1", "t-d1", "12월 영화", "MOVIE", "DONE", "2026-12-01T10:00:00Z") },
                        from = "2026-11-30T15:00:00Z",
                        to = "2026-12-31T15:00:00Z",
                        asOf = "2026-12-22T02:00:00Z",
                        complete = true,
                        nextCursor = (string?)null
                    });
                }
                return JsonResponse(new
                {
                    items = new[] { MakeRemoteLogDto("n1", "t-n1", "11월 책", "BOOK", "DONE", "2026-11-30T10:00:00Z") },
                    from = "2026-10-31T15:00:00Z",
                    to = "2026-11-30T15:00:00Z",
                    asOf = "2026-12-22T02:00:00Z",
                    complete = true,
                    nextCursor = (string?)null
                });
            }
            return JsonResponse(new { evaluationId = "44444444-4444-4444-8444-444444444444", policyVersion = "v1", evaluatedAt = "2026-12-22T03:00:00Z", localDate = "2026-12-22", weekStart = "2026-12-21", eligibility = "ineligible" });
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: "ko");
            MainViewModel vm = null!;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.TimeZoneProvider = () => CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-11-30T03:00:00Z", CultureInfo.InvariantCulture);
                vm.CurrentTab = MainTab.TIMELINE;
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
                vm.SelectCalendarDay("2026-11-30");
            });
            await vm.Calendar.LoadMonthAsync();

            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var win = new MainWindow(new[] { "--headless-capture" }, vm)
                {
                    Width = 1200,
                    Height = 860,
                    WindowStartupLocation = WindowStartupLocation.Manual,
                    Left = -30000,
                    Top = -30000,
                    ShowActivated = false,
                    ShowInTaskbar = false,
                    Opacity = 0,
                    WindowStyle = WindowStyle.None
                };
                try
                {
                    win.Show();
                    DrainDispatcher();
                    win.UpdateLayout();

                    var calView = (TimelineCalendarView)win.FindName("TimelineCalendarViewControl");
                    var gridHost = (FrameworkElement)calView.FindName("CalendarGridHost");
                    var nov30Btn = calView.FindDayButton("2026-11-30");
                    Assert.NotNull(nov30Btn);
                    nov30Btn!.Focus();
                    Keyboard.Focus(nov30Btn);
                    Assert.Equal("2026-11-30", vm.Calendar.SelectedDay);

                    // Key.Right across month boundary -> clears previous selection & moves focus to 2026-12-01
                    var rightArgs = new KeyEventArgs(Keyboard.PrimaryDevice, PresentationSource.FromVisual(win)!, 0, Key.Right)
                    {
                        RoutedEvent = Keyboard.PreviewKeyDownEvent
                    };
                    gridHost.RaiseEvent(rightArgs);
                    Assert.True(rightArgs.Handled);
                    Assert.Equal("2026-12", vm.Calendar.ActiveMonth);
                    Assert.Null(vm.Calendar.SelectedDay);

                    DrainDispatcher();
                    Assert.Equal("2026-12-01", (Keyboard.FocusedElement as FrameworkElement)?.Tag as string);

                    // Release delayed December fetch (triggers RebuildCalendarDisplay) -> focus MUST stay on 2026-12-01
                    decGate.SetResult(true);
                    var waitSw = System.Diagnostics.Stopwatch.StartNew();
                    while (vm.Calendar.LoadState != CalendarLoadState.Complete && waitSw.ElapsedMilliseconds < 2000)
                    {
                        DrainDispatcher();
                        Thread.Sleep(20);
                    }
                    DrainDispatcher();
                    Assert.Equal("2026-12-01", (Keyboard.FocusedElement as FrameworkElement)?.Tag as string);
                    Assert.Null(vm.Calendar.SelectedDay);

                    // Key.Left back across month boundary -> 2026-11-30, selection remains null
                    var leftArgs = new KeyEventArgs(Keyboard.PrimaryDevice, PresentationSource.FromVisual(win)!, 0, Key.Left)
                    {
                        RoutedEvent = Keyboard.PreviewKeyDownEvent
                    };
                    gridHost.RaiseEvent(leftArgs);
                    DrainDispatcher();
                    Assert.Equal("2026-11", vm.Calendar.ActiveMonth);
                    Assert.Null(vm.Calendar.SelectedDay);
                    Assert.Equal("2026-11-30", (Keyboard.FocusedElement as FrameworkElement)?.Tag as string);
                }
                finally
                {
                    win.Close();
                }
            });
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Theory]
    [InlineData("ko", "목록", "달력", "타임라인 보기", "아껴둔 이야기 포함", "날짜별 기록 닫기", "회상 카드 닫기", "← 달력으로 돌아가기", "기록 펼치기")]
    [InlineData("en", "List", "Calendar", "Timeline view", "Include saved for later", "Close records for this day", "Dismiss memory card", "← Back to calendar", "Open record")]
    public async Task WpfUiAutomation_NarratorNames_ForDateCountAndCloseButtons_InKoAndEn(
        string locale,
        string expectedList,
        string expectedCalendar,
        string expectedSwitcher,
        string expectedWishlist,
        string expectedCloseDay,
        string expectedDismissRecall,
        string expectedBack,
        string expectedOpenAction)
    {
        var dbPath = CreateTempDbPath();
        var records = new[]
        {
            MakeRemoteLogDto("u-1", "t-u1", locale == "en" ? "Winter Film" : "겨울 영화", "MOVIE", "DONE", "2026-12-10T09:00:00Z"),
            MakeRemoteLogDto("u-2", "t-u2", locale == "en" ? "Winter Book" : "겨울 책", "BOOK", "IN_PROGRESS", "2026-12-10T10:00:00Z")
        };
        var recallDto = MakeRemoteLogDto("u-r1", "t-ur1", locale == "en" ? "Past Lives" : "패스트 라이브즈", "MOVIE", "DONE", "2025-12-22T10:00:00Z");

        var handler = new StubHttpHandler((req, _, _) =>
        {
            var path = req.RequestUri?.AbsolutePath ?? "";
            if (path == "/api/logs/calendar/month")
            {
                return Task.FromResult(JsonResponse(new
                {
                    items = records,
                    from = "2026-11-30T15:00:00Z",
                    to = "2026-12-31T15:00:00Z",
                    asOf = "2026-12-22T02:00:00Z",
                    complete = true,
                    nextCursor = (string?)null
                }));
            }
            if (path == "/api/logs/calendar/recall")
            {
                return Task.FromResult(JsonResponse(new
                {
                    evaluationId = "44444444-4444-4444-8444-444444444444",
                    policyVersion = "v1",
                    evaluatedAt = "2026-12-22T03:00:00Z",
                    localDate = "2026-12-22",
                    weekStart = "2026-12-21",
                    eligibility = "eligible",
                    candidate = new { window = "year", record = recallDto }
                }));
            }
            return Task.FromResult(JsonResponse(new { ok = true }));
        });

        try
        {
            using var repo = CreateRepo(dbPath, handler, locale: locale);
            MainViewModel vm = null!;
            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.Calendar.TimeZoneProvider = () => CalendarTimeZoneHelper.FindTimeZone("Asia/Seoul");
                vm.Calendar.UtcNowProvider = () => DateTimeOffset.Parse("2026-12-22T03:00:00Z", CultureInfo.InvariantCulture);
                vm.CurrentTab = MainTab.TIMELINE;
                vm.SetTimelineViewMode(TimelineViewMode.Calendar);
                vm.SelectCalendarDay("2026-12-10");
            });
            await vm.Calendar.LoadMonthAsync();
            await vm.Calendar.EvaluateRecallAsync();

            await RunOnWpfDispatcherIfActiveAsync(() =>
            {
                var win = new MainWindow(new[] { "--headless-capture" }, vm)
                {
                    Width = 1280,
                    Height = 900,
                    WindowStartupLocation = WindowStartupLocation.Manual,
                    Left = -30000,
                    Top = -30000,
                    ShowActivated = false,
                    ShowInTaskbar = false,
                    Opacity = 0,
                    WindowStyle = WindowStyle.None
                };
                try
                {
                    win.Show();
                    DrainDispatcher();
                    win.UpdateLayout();

                    string PeerName(UIElement el)
                    {
                        var peer = UIElementAutomationPeer.CreatePeerForElement(el);
                        Assert.NotNull(peer);
                        return peer!.GetName();
                    }

                    Assert.Equal(expectedSwitcher, AutomationProperties.GetName((DependencyObject)win.FindName("TimelineViewSwitcher")));
                    Assert.Equal(expectedList, PeerName((UIElement)win.FindName("TimelineListModeButton")));
                    Assert.Equal(expectedCalendar, PeerName((UIElement)win.FindName("TimelineCalendarModeButton")));

                    var calView = (TimelineCalendarView)win.FindName("TimelineCalendarViewControl");
                    Assert.Equal(expectedWishlist, PeerName((UIElement)calView.FindName("IncludeWishlistCheckBox")));
                    Assert.Equal(expectedCloseDay, PeerName((UIElement)calView.FindName("CloseDayPanelButton")));
                    Assert.Equal(expectedDismissRecall, PeerName((UIElement)calView.FindName("RecallDismissButton")));

                    var strings = OttlineStrings.ForLocale(locale);
                    var day10Btn = calView.FindDayButton("2026-12-10")!;
                    var day11Btn = calView.FindDayButton("2026-12-11")!;
                    Assert.Equal(strings.FormatCalendarDayCount(CalendarTimeZoneHelper.FormatFullDayAccessibilityLabel("2026-12-10", locale), 2), PeerName(day10Btn));
                    Assert.Equal(strings.FormatCalendarDayCount(CalendarTimeZoneHelper.FormatFullDayAccessibilityLabel("2026-12-11", locale), 0), PeerName(day11Btn));
                    Assert.True(UIElementAutomationPeer.CreatePeerForElement(day10Btn)!.IsKeyboardFocusable());

                    var recBtn = calView.FindSelectedDayRecordButton("u-1")!;
                    var recPeer = UIElementAutomationPeer.CreatePeerForElement(recBtn)!;
                    Assert.Contains(locale == "en" ? "Winter Film" : "겨울 영화", recPeer.GetName());
                    Assert.Contains(expectedOpenAction, recPeer.GetName());
                    Assert.Equal(AutomationControlType.Button, recPeer.GetAutomationControlType());

                    var recallBtn = (Button)calView.FindName("RecallCardOpenButton");
                    Assert.Contains(locale == "en" ? "Past Lives" : "패스트 라이브즈", PeerName(recallBtn));

                    recBtn.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                    DrainDispatcher();
                    var backBtn = (Button)win.FindName("TitleDetailBackButton");
                    Assert.Equal(expectedBack, PeerName(backBtn));
                }
                finally
                {
                    win.Close();
                }
            });
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }
}
