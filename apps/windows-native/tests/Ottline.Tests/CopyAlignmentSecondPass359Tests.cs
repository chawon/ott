using System.IO;
using System.Net;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Media;
using Ottline.App;
using Ottline.App.Services;
using Ottline.App.ViewModels;
using Ottline.Core.Data;
using Ottline.Core.Domain;
using Ottline.Core.I18n;
using Ottline.Core.Local;
using Ottline.Core.Models;
using Ottline.Core.Remote;
using Ottline.Core.WatchDetection;
using Xunit;

namespace Ottline.Tests;

[Collection("WpfUi")]
public sealed class CopyAlignmentSecondPass359Tests
{
    private static readonly Regex HangulRegex = new(@"[가-힣]", RegexOptions.Compiled);

    private sealed class RecordingHandler : HttpMessageHandler
    {
        private readonly Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> _responder;
        public List<(HttpMethod Method, string Path, string? Body)> Requests { get; } = new();

        public RecordingHandler(Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> responder) =>
            _responder = responder;

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            var body = request.Content != null
                ? await request.Content.ReadAsStringAsync(cancellationToken).ConfigureAwait(false)
                : null;
            Requests.Add((request.Method, request.RequestUri?.AbsolutePath ?? string.Empty, body));
            return await _responder(request, cancellationToken).ConfigureAwait(false);
        }
    }

    private static string FindWindowsNativeRoot()
    {
        var dir = new DirectoryInfo(AppContext.BaseDirectory);
        while (dir != null)
        {
            if (File.Exists(Path.Combine(dir.FullName, "OttlineWindows.sln")))
            {
                return dir.FullName;
            }
            dir = dir.Parent;
        }
        throw new DirectoryNotFoundException("Could not locate OttlineWindows.sln from test output directory.");
    }

    private static string CreateTempDbPath(string prefix) =>
        Path.Combine(Path.GetTempPath(), $"{prefix}_{Guid.NewGuid():N}.db");

    private static void CleanupDb(string path)
    {
        foreach (var suffix in new[] { "", "-wal", "-shm" })
        {
            try { if (File.Exists(path + suffix)) File.Delete(path + suffix); } catch { }
        }
    }

    private static void PumpDispatcher()
    {
        var frame = new System.Windows.Threading.DispatcherFrame();
        System.Windows.Threading.Dispatcher.CurrentDispatcher.BeginInvoke(
            System.Windows.Threading.DispatcherPriority.ContextIdle,
            new System.Windows.Threading.DispatcherOperationCallback(_ =>
            {
                frame.Continue = false;
                return null;
            }),
            null);
        System.Windows.Threading.Dispatcher.PushFrame(frame);
    }

    private static IEnumerable<DependencyObject> EnumerateVisualTree(DependencyObject root)
    {
        yield return root;
        var count = VisualTreeHelper.GetChildrenCount(root);
        for (var i = 0; i < count; i++)
        {
            foreach (var child in EnumerateVisualTree(VisualTreeHelper.GetChild(root, i)))
            {
                yield return child;
            }
        }
    }

    [Theory]
    [InlineData("ko")]
    [InlineData("en")]
    public void AboutFaqAndGuides_AlignWithWebPublicCopyAndChatGptCard(string locale)
    {
        var isEn = locale == "en";
        var about = InfoPagesContent.GetAbout(locale);

        Assert.DoesNotContain("토스", about.Description, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("Toss", about.Description, StringComparison.OrdinalIgnoreCase);
        Assert.Contains("ChatGPT", about.Description, StringComparison.OrdinalIgnoreCase);
        Assert.Contains("Windows", about.PairingDescription, StringComparison.OrdinalIgnoreCase);

        var webCard = Assert.Single(about.Platforms, p => p.Number == "01");
        Assert.Equal(isEn ? "https://ottline.app/en" : "https://ottline.app/", webCard.Url);

        var winCard = Assert.Single(about.Platforms, p => p.IsCurrentPlatform);
        Assert.Equal("05", winCard.Number);
        Assert.Contains(isEn ? "video and book" : "영상·책", winCard.Description, StringComparison.Ordinal);

        var chatGptCard = Assert.Single(about.Platforms, p => p.Number == "06");
        Assert.Equal(isEn ? "ottline for ChatGPT" : "ChatGPT용 ottline", chatGptCard.Title);
        Assert.Equal("https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec", chatGptCard.Url);
        Assert.True(chatGptCard.HasSecondaryLink);
        Assert.Equal(isEn ? "https://ottline.app/en/ai/connect" : "https://ottline.app/ai/connect", chatGptCard.SecondaryUrl);
        Assert.Contains(isEn ? "record connection code" : "기록 연결 코드", chatGptCard.Description, StringComparison.Ordinal);
        Assert.Contains(isEn ? "read-only" : "읽기 전용", chatGptCard.Description, StringComparison.OrdinalIgnoreCase);
        Assert.Contains(isEn ? "opt in" : "직접 동의", chatGptCard.Description, StringComparison.OrdinalIgnoreCase);

        Assert.DoesNotContain(about.Platforms, p =>
            p.Title.Contains("토스", StringComparison.OrdinalIgnoreCase)
            || p.Title.Contains("Toss", StringComparison.OrdinalIgnoreCase)
            || p.Description.Contains("토스", StringComparison.OrdinalIgnoreCase)
            || p.Description.Contains("Toss", StringComparison.OrdinalIgnoreCase)
            || p.Url.Contains("toss.im", StringComparison.OrdinalIgnoreCase));

        Assert.Contains(about.ExtensionLinks, l => l.Target.Contains("achangjgnpbideilpolbohbkmmkmojpo", StringComparison.Ordinal));
        Assert.Contains(about.ExtensionLinks, l => l.Target.Contains("egghbkekjopgknhggoeiekgdooofihbo", StringComparison.Ordinal));
        Assert.Contains(about.ExtensionLinks, l => l.Target.Contains("fdifiinpckjcafdndikchfhmkejhdfhc", StringComparison.Ordinal));

        if (isEn)
        {
            Assert.DoesNotMatch(HangulRegex, about.Title);
            Assert.DoesNotMatch(HangulRegex, about.Description);
            Assert.DoesNotMatch(HangulRegex, chatGptCard.Title);
            Assert.DoesNotMatch(HangulRegex, chatGptCard.Description);
            Assert.DoesNotMatch(HangulRegex, chatGptCard.LinkLabel);
            Assert.DoesNotMatch(HangulRegex, chatGptCard.SecondaryLinkLabel!);
        }

        var faq = InfoPagesContent.GetFaq(locale);
        Assert.Equal(8, faq.Items.Count);
        var faqAll = string.Join("\n", faq.Items.Select(i => $"{i.Question}\n{i.Answer}"));
        Assert.Contains(isEn ? "recovery card" : "복구 카드", faqAll, StringComparison.OrdinalIgnoreCase);
        Assert.Contains(isEn ? "reinstall" : "다시 설치", faqAll, StringComparison.OrdinalIgnoreCase);
        Assert.Contains(isEn ? "Rating" : "평점", faqAll, StringComparison.Ordinal);
        Assert.Contains(isEn ? "Feeling" : "느낌", faqAll, StringComparison.Ordinal);
        Assert.Contains("https://ottline.app/mcp", faqAll, StringComparison.Ordinal);
        Assert.Contains(isEn ? "opt in" : "직접 선택", faqAll, StringComparison.OrdinalIgnoreCase);
        if (isEn)
        {
            Assert.DoesNotMatch(HangulRegex, faqAll);
        }

        var hub = InfoPagesContent.GetGuideHub(locale);
        var guideAll = string.Join("\n", hub.Guides.SelectMany(g => g.Sections.SelectMany(s => s.Paragraphs)));
        Assert.DoesNotContain("히스토리", guideAll, StringComparison.Ordinal);
        if (!isEn)
        {
            Assert.Contains("지난 기록", guideAll, StringComparison.Ordinal);
        }
    }

    [Fact]
    public void MainWindowXamlAndInfoView_RemoveTwoHardcodedStrings_AndPreserveBrandLockup()
    {
        var root = FindWindowsNativeRoot();
        var mainXaml = File.ReadAllText(Path.Combine(root, "src", "Ottline.App", "MainWindow.xaml"));
        var infoXaml = File.ReadAllText(Path.Combine(root, "src", "Ottline.App", "Controls", "OttlineInfoPagesView.xaml"));

        Assert.DoesNotContain("WINDOWS DESKTOP OTT WATCH DETECTED", mainXaml, StringComparison.Ordinal);
        Assert.DoesNotContain("WHAT'S NEXT ON YOUR TIMELINE", mainXaml, StringComparison.Ordinal);
        Assert.Contains("Strings.WatchBannerEyebrow", mainXaml, StringComparison.Ordinal);
        Assert.Contains("Strings.TimelineRecsEyebrow", mainXaml, StringComparison.Ordinal);
        Assert.Contains("ProfileDisplayNameText", mainXaml, StringComparison.Ordinal);
        Assert.Contains("Strings.HeaderSwitchToKoLabel", mainXaml, StringComparison.Ordinal);
        Assert.Contains("Strings.HeaderSwitchToEnLabel", mainXaml, StringComparison.Ordinal);
        Assert.Contains("Strings.MySpaceProfileNicknameLabel", mainXaml, StringComparison.Ordinal);
        Assert.Contains("Strings.MySpaceProfileBioLabel", mainXaml, StringComparison.Ordinal);
        Assert.Contains("HasSecondaryLink", infoXaml, StringComparison.Ordinal);

        // Approved brand lockup per DESIGN.md L16 must remain intact
        Assert.Contains("Text=\"ON THE TIMELINE\"", mainXaml, StringComparison.Ordinal);
    }

    [Fact]
    public async Task WatchBannerSplashTimelineAndNetflixImport_SupportKoEnCleanly()
    {
        var dbPath = CreateTempDbPath("ottline_359_copy");
        MainViewModel? vm = null;
        try
        {
            await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
            {
                var db = new OttlineDatabase(dbPath);
                var http = new HttpClient(new RecordingHandler((_, _) => Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound))));
                var api = new OttlineApiClient(http);
                var repo = new OttlineRepository(db, api);
                vm = new MainViewModel(repo, skipStartupNetwork: true);

                vm.ActiveWatchBanner = new WatchReminderCandidate("Netflix", 25, DateTimeOffset.Now);

                vm.SetLocale("ko");
                Assert.Equal("시청 기록 알림", vm.Strings.WatchBannerEyebrow);
                Assert.Contains("넷플릭스", vm.ActiveWatchBannerText, StringComparison.Ordinal);
                Assert.Contains("25분 이상", vm.ActiveWatchBannerText, StringComparison.Ordinal);
                Assert.Equal("내 타임라인", vm.TimelineHeadingTitle);
                Assert.Equal("✨ 내 미래는?", vm.FutureButtonLabel);
                Assert.Equal("지나간 장면과 문장,\n그날의 온기를 다시 꺼내 봐요.", MainViewModel.FormatSplashMessage(0, isEnglish: false));
                for (var i = 0; i < 3; i++)
                {
                    Assert.DoesNotContain("꺼내봅니다", MainViewModel.FormatSplashMessage(i, isEnglish: false), StringComparison.Ordinal);
                    Assert.DoesNotMatch(HangulRegex, MainViewModel.FormatSplashMessage(i, isEnglish: true));
                }
                Assert.DoesNotContain("꺼내봅니다", vm.SplashMessageText, StringComparison.Ordinal);
                Assert.DoesNotContain("아카이브", StorybookAvatarPreset.ARCHIVE_COLLECTOR.SubtitleKo(), StringComparison.Ordinal);
                Assert.DoesNotContain("아카이비스트", StorybookAvatarPreset.ARCHIVE_COLLECTOR.SubtitleKo(), StringComparison.Ordinal);
                Assert.Equal("한국어로 전환", vm.Strings.HeaderSwitchToKoLabel);
                Assert.Equal("영어로 전환", vm.Strings.HeaderSwitchToEnLabel);

                var koImported = repo.ImportNetflixCsv("Title,Date\n\"Stranger Things: Season 2: Chapter One\",12/20/26");
                Assert.Equal(1, koImported);
                var koLog = Assert.Single(repo.GetAllLogs());
                Assert.Equal("HOME", koLog.Place);
                Assert.Contains("넷플릭스 시청 기록:", koLog.Note, StringComparison.Ordinal);

                vm.SetLocale("en");
                Assert.Equal("WATCH REMINDER", vm.Strings.WatchBannerEyebrow);
                Assert.DoesNotMatch(HangulRegex, vm.ActiveWatchBannerText);
                Assert.Contains("Netflix", vm.ActiveWatchBannerText, StringComparison.Ordinal);
                Assert.Contains("25+ min", vm.ActiveWatchBannerText, StringComparison.Ordinal);
                Assert.Equal("My timeline", vm.TimelineHeadingTitle);
                Assert.DoesNotContain("My Timeline", vm.TimelineHeadingTitle, StringComparison.Ordinal);
                Assert.Equal("✨ My future?", vm.FutureButtonLabel);
                Assert.DoesNotMatch(HangulRegex, vm.SplashMessageText);
                Assert.DoesNotMatch(HangulRegex, vm.SplashEyebrowText);
                Assert.Equal("Switch to Korean", vm.Strings.HeaderSwitchToKoLabel);
                Assert.Equal("Switch to English", vm.Strings.HeaderSwitchToEnLabel);

                var (_, enNotifBody) = WatchReminderEngine.FormatNotificationText("Netflix", "en");
                Assert.DoesNotMatch(HangulRegex, enNotifBody);
                Assert.Contains("your ottline timeline", enNotifBody, StringComparison.Ordinal);

                var enImported = repo.ImportNetflixCsv("Title,Date\n\"Dark: Season 1: Secrets\",12/21/26");
                Assert.Equal(1, enImported);
                var darkLog = Assert.Single(repo.GetAllLogs(), l => l.Title.Title.Contains("Dark", StringComparison.Ordinal));
                Assert.Equal("HOME", darkLog.Place);
                Assert.Contains("Netflix viewing history:", darkLog.Note, StringComparison.Ordinal);
                Assert.DoesNotMatch(HangulRegex, darkLog.Note ?? string.Empty);
                Assert.True(repo.GetPendingOutboxCount() >= 2);
                vm.CurrentTab = MainTab.TIMELINE;
                vm.RefreshLocalState();
                Assert.Contains(vm.TimelineMonthGroups.SelectMany(g => g.Items), item => item.RevisionBadge.StartsWith("Edited ", StringComparison.Ordinal));
                Assert.DoesNotContain(vm.TimelineMonthGroups.SelectMany(g => g.Items), item => item.RevisionBadge.Contains("Polished", StringComparison.Ordinal));
            });
        }
        finally
        {
            if (vm != null)
            {
                await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
                {
                    try { vm.Dispose(); } catch { }
                });
            }
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public void WidgetSnapshotAndViewModel_DistinguishBookAndVideoCleanly()
    {
        var refNow = new DateTimeOffset(2026, 12, 27, 20, 0, 0, TimeSpan.FromHours(9));
        var bookTitle = new TitleSummary("kakao:1", "kakao_books", "1", TitleType.book, "작별하지 않는다", Authors: new[] { "한강" });
        var videoTitle = new TitleSummary("tmdb:1", "tmdb", "1", TitleType.series, "세브란스", Year: 2022);
        var bookLog = new WatchLog("lb", bookTitle.Id, bookTitle, LogStatus.IN_PROGRESS, null, null, "밀리의서재", WatchedOn: "2026-12-20");
        var videoLog = new WatchLog("lv", videoTitle.Id, videoTitle, LogStatus.IN_PROGRESS, null, null, "Apple TV+", SeasonNumber: 2, WatchedOn: "2026-12-21");

        var bookKo = OttlineWidgetSnapshotBuilder.BuildSnapshot(new[] { bookLog }, "ko", refNow);
        Assert.Equal("12월 · 1건", bookKo.MonthBadge);
        Assert.Equal("이어 읽는 책 · 읽는 중", OttlineWidgetSnapshotBuilder.FormatHeroEyebrow(bookKo.ContinueItem, isEn: false));
        Assert.Contains("읽기 상태", bookKo.ContinueItem!.NoteSnippet, StringComparison.Ordinal);
        Assert.DoesNotContain("이어보는 작품", OttlineWidgetSnapshotBuilder.BuildAdaptiveCardJson(bookKo, "medium"), StringComparison.Ordinal);

        var bookEn = OttlineWidgetSnapshotBuilder.BuildSnapshot(new[] { bookLog }, "en", refNow);
        Assert.Equal("Continue reading · Reading", OttlineWidgetSnapshotBuilder.FormatHeroEyebrow(bookEn.ContinueItem, isEn: true));
        Assert.Contains("reading status", bookEn.ContinueItem!.NoteSnippet, StringComparison.Ordinal);
        Assert.DoesNotMatch(HangulRegex, OttlineWidgetSnapshotBuilder.BuildAdaptiveCardJson(bookEn, "large"));

        var videoKo = OttlineWidgetSnapshotBuilder.BuildSnapshot(new[] { videoLog }, "ko", refNow);
        Assert.Equal("이어보는 작품 · 보는 중", OttlineWidgetSnapshotBuilder.FormatHeroEyebrow(videoKo.ContinueItem, isEn: false));
        Assert.Contains("시청 상태", videoKo.ContinueItem!.NoteSnippet, StringComparison.Ordinal);

        var videoEn = OttlineWidgetSnapshotBuilder.BuildSnapshot(new[] { videoLog }, "en", refNow);
        Assert.Equal("Continue watching · Watching", OttlineWidgetSnapshotBuilder.FormatHeroEyebrow(videoEn.ContinueItem, isEn: true));
        Assert.Contains("watching status", videoEn.ContinueItem!.NoteSnippet, StringComparison.Ordinal);

        var emptyEn = OttlineWidgetSnapshotBuilder.BuildSnapshot(Array.Empty<WatchLog>(), "en", refNow);
        Assert.Equal("ottline widget", OttlineWidgetSnapshotBuilder.FormatHeroEyebrow(emptyEn.ContinueItem, isEn: true));
        Assert.DoesNotContain("Ottline Widget", OttlineWidgetSnapshotBuilder.BuildAdaptiveCardJson(emptyEn, "medium"), StringComparison.Ordinal);
    }

    [Fact]
    public async Task DefaultProfileDisplayName_SeparatesLegacyDefaultFromCustomNameAndPreservesPairing()
    {
        var dbPath = CreateTempDbPath("ottline_359_profile");
        var handler = new RecordingHandler((req, _) =>
        {
            if (req.Method == HttpMethod.Patch && req.RequestUri!.AbsolutePath == "/api/auth/profile")
            {
                return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK)
                {
                    Content = new StringContent("""{"userId":"11111111-1111-1111-1111-111111111111","nickname":"","personaKey":"book_drifter","pairingCode":"KEEP9988"}""", Encoding.UTF8, "application/json")
                });
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK)
            {
                Content = new StringContent("{}", Encoding.UTF8, "application/json")
            });
        });

        MainViewModel? vm = null;
        try
        {
            const string userId = "11111111-1111-1111-1111-111111111111";
            const string deviceId = "22222222-2222-2222-2222-222222222222";
            const string pairingCode = "KEEP9988";

            var db = new OttlineDatabase(dbPath);
            // Simulate an existing installed database containing legacy default "나의 기록실" + active pairing
            db.SaveSettings(new LocalSettings(
                UserId: userId,
                DeviceId: deviceId,
                RecoveryCode: pairingCode,
                LastSyncCursor: "2026-12-20T00:00:00Z",
                DisplayName: "나의 기록실",
                AvatarPreset: "cinema_keeper",
                Locale: "ko"
            ));
            var movie = TitleFallback.BuildManualVideoMetadata("헤어질 결심", TitleType.movie, 2022);
            db.UpsertTitle(movie);
            var existingLog = db.UpsertLog(new WatchLog("log-legacy-1", movie.Id, movie, LogStatus.DONE, 4.5, "SATISFIED", WatchedOn: "2026-12-10"));

            var http = new HttpClient(handler);
            var api = new OttlineApiClient(http);
            var repo = new OttlineRepository(db, api);
            vm = await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(
                () => new MainViewModel(repo, skipStartupNetwork: true));

            var activeVm = vm;
            // Legacy default resolves cleanly in KO/EN without exposing "나의 기록실"
            await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
            {
                Assert.Equal("내 기록실", activeVm.ProfileDisplayNameText);
                Assert.Equal(string.Empty, activeVm.EditDisplayName);

                activeVm.SetLocale("en");
                Assert.Equal("My timeline", activeVm.ProfileDisplayNameText);
                Assert.DoesNotMatch(HangulRegex, activeVm.ProfileDisplayNameText);
                Assert.DoesNotMatch(HangulRegex, activeVm.TimelineHeadingTitle);
                Assert.DoesNotMatch(HangulRegex, activeVm.SplashEyebrowText);
            });

            var enRecovery = RecoveryCardCopy.Build(repo.GetSettings(), "2026-12-27");
            Assert.StartsWith("My timeline (", enRecovery.ProfileLine, StringComparison.Ordinal);
            Assert.DoesNotMatch(HangulRegex, enRecovery.ProfileLine);
            Assert.Equal(pairingCode, enRecovery.CodeValue);

            var emptyReport = PersonalReportBuilder.BuildReport(new[] { existingLog }, locale: "en");
            var enRecap = RecapCardCopy.Build(emptyReport, repo.GetSettings());
            Assert.Equal("My timeline recap", enRecap.Headline);
            Assert.DoesNotMatch(HangulRegex, enRecap.Headline);

            var koRecap = RecapCardCopy.Build(emptyReport, repo.GetSettings() with { Locale = "ko" });
            Assert.Equal("내 타임라인 돌아보기", koRecap.Headline);
            Assert.Equal("1건 (완료 1)", koRecap.TotalValue);

            // Saving avatar-only with blank nickname keeps DisplayName="" and sends nickname="" to server
            await await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
            {
                activeVm.EditAvatarKey = "book_drifter";
                activeVm.EditDisplayName = "   ";
                return activeVm.SaveProfileAsync();
            });

            var patch = Assert.Single(handler.Requests, r => r.Method == HttpMethod.Patch && r.Path == "/api/auth/profile");
            using (var doc = JsonDocument.Parse(patch.Body!))
            {
                Assert.Equal(string.Empty, doc.RootElement.GetProperty("nickname").GetString());
                Assert.Equal("book_drifter", doc.RootElement.GetProperty("personaKey").GetString());
            }

            var afterAvatarOnly = repo.GetSettings();
            Assert.Equal(string.Empty, afterAvatarOnly.DisplayName);
            Assert.Equal(userId, afterAvatarOnly.UserId);
            Assert.Equal(deviceId, afterAvatarOnly.DeviceId);
            Assert.Equal(pairingCode, afterAvatarOnly.RecoveryCode);
            Assert.Equal("2026-12-20T00:00:00Z", afterAvatarOnly.LastSyncCursor);
            Assert.Single(repo.GetAllLogs());

            // Share card signature name adapts to locale for default, preserves custom name verbatim
            var sigOpts = new ShareCardOptions(ShowProfileSignature: true);
            Assert.Equal("내 기록실", CardImageExporter.ResolveShareSignatureDisplayName(afterAvatarOnly, sigOpts, "ko"));
            Assert.Equal("My timeline", CardImageExporter.ResolveShareSignatureDisplayName(afterAvatarOnly, sigOpts, "en"));
            Assert.Null(CardImageExporter.ResolveShareSignatureDisplayName(afterAvatarOnly, new ShareCardOptions(ShowProfileSignature: false), "en"));

            await await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
            {
                activeVm.EditDisplayName = "  Daniel  ";
                return activeVm.SaveProfileAsync();
            });
            var customSettings = repo.GetSettings();
            Assert.Equal("Daniel", customSettings.DisplayName);
            Assert.Equal("Daniel", activeVm.ProfileDisplayNameText);
            Assert.Equal("Daniel’s timeline", activeVm.TimelineHeadingTitle);
            Assert.Equal("Daniel", CardImageExporter.ResolveShareSignatureDisplayName(customSettings, sigOpts, "en"));
            Assert.Equal("Daniel", CardImageExporter.ResolveShareSignatureDisplayName(customSettings, sigOpts, "ko"));
            Assert.Equal("Daniel’s timeline recap", RecapCardCopy.Build(emptyReport, customSettings with { Locale = "en" }).Headline);
            Assert.Equal("Daniel님의 타임라인 돌아보기", RecapCardCopy.Build(emptyReport, customSettings with { Locale = "ko" }).Headline);
            Assert.Equal(userId, customSettings.UserId);
            Assert.Equal(deviceId, customSettings.DeviceId);
            Assert.Equal(pairingCode, customSettings.RecoveryCode);

            // Render share card PNG on WPF STA thread to verify zero exceptions for default & custom profiles
            await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
            {
                var defaultEnBmp = CardImageExporter.RenderShareCardBitmap(existingLog, afterAvatarOnly, sigOpts, "en");
                var customEnBmp = CardImageExporter.RenderShareCardBitmap(existingLog, customSettings, sigOpts, "en");
                Assert.Equal(1080, defaultEnBmp.PixelWidth);
                Assert.Equal(1920, defaultEnBmp.PixelHeight);
                Assert.Equal(1080, customEnBmp.PixelWidth);
                Assert.Equal(1920, customEnBmp.PixelHeight);
            });
        }
        finally
        {
            if (vm != null)
            {
                await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
                {
                    try { vm.Dispose(); } catch { }
                });
            }
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task MainWindow_AutomationNamesAndLocaleSwitching_AreLocalizedCleanly()
    {
        var dbPath = CreateTempDbPath("ottline_359_uia");
        MainWindow? win = null;
        MainViewModel? vm = null;
        try
        {
            await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
            {
                var db = new OttlineDatabase(dbPath);
                var http = new HttpClient(new RecordingHandler((_, _) => Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound))));
                var api = new OttlineApiClient(http);
                var repo = new OttlineRepository(db, api);
                var movie = TitleFallback.BuildManualVideoMetadata("헤어질 결심", TitleType.movie, 2022);
                db.UpsertTitle(movie);
                db.UpsertLog(new WatchLog("log-uia-1", movie.Id, movie, LogStatus.DONE, 4.5, "SATISFIED", WatchedOn: "2026-12-20"));
                vm = new MainViewModel(repo, skipStartupNetwork: true);
                vm.ActiveWatchBanner = new WatchReminderCandidate("Netflix", 25, DateTimeOffset.Now);
                win = new MainWindow(new[] { "--headless-capture" }, vm)
                {
                    Width = 800,
                    Height = 640,
                    WindowStartupLocation = WindowStartupLocation.Manual,
                    Left = -30000,
                    Top = -30000,
                    ShowActivated = false,
                    ShowInTaskbar = false
                };

                win.Show();
                win.UpdateLayout();
                PumpDispatcher();

                var koNames = EnumerateVisualTree(win)
                    .Select(el => AutomationProperties.GetName(el))
                    .Where(n => !string.IsNullOrWhiteSpace(n))
                    .ToList();
                Assert.Contains("한국어로 전환", koNames);
                Assert.Contains("영어로 전환", koNames);
                Assert.Contains("내 프로필", koNames);

                vm.SetLocale("en");
                win.UpdateLayout();
                PumpDispatcher();

                var enNames = EnumerateVisualTree(win)
                    .Select(el => AutomationProperties.GetName(el))
                    .Where(n => !string.IsNullOrWhiteSpace(n))
                    .ToList();
                Assert.Contains("Switch to Korean", enNames);
                Assert.Contains("Switch to English", enNames);
                Assert.Contains("My profile", enNames);
                Assert.DoesNotContain("한국어로 전환", enNames);

                // Ensure visible buttons expand cleanly after live KO -> EN locale switch (no horizontal clipping)
                var checkedButtons = new HashSet<string>(StringComparer.Ordinal);
                foreach (var btn in EnumerateVisualTree(win).OfType<Button>())
                {
                    if (!btn.IsVisible) continue;
                    var cp = EnumerateVisualTree(btn).OfType<ContentPresenter>().FirstOrDefault();
                    if (cp == null) continue;
                    var label = btn.Content as string;
                    if (string.IsNullOrWhiteSpace(label))
                    {
                        label = string.Join(" ", EnumerateVisualTree(btn).OfType<TextBlock>().Select(t => t.Text).Where(s => !string.IsNullOrWhiteSpace(s)));
                    }
                    if (label is not ("+ Leave a record" or "Leave a record" or "Close" or "+ Keep today’s story"))
                    {
                        continue;
                    }
                    checkedButtons.Add(label);
                    Assert.True(
                        btn.ActualWidth >= cp.DesiredSize.Width + btn.Padding.Left + btn.Padding.Right - 1.0,
                        $"Button '{label}' clipped: ActualWidth={btn.ActualWidth:F1}, ContentDesired={cp.DesiredSize.Width:F1}, Padding=({btn.Padding.Left},{btn.Padding.Right})");
                }
                Assert.Contains("+ Leave a record", checkedButtons);
                Assert.Contains("Leave a record", checkedButtons);
                Assert.Contains("Close", checkedButtons);
                Assert.Contains("+ Keep today’s story", checkedButtons);
            });
        }
        finally
        {
            if (win != null || vm != null)
            {
                await CopyAlignmentAndToastTests.WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
                {
                    try { win?.Close(); } catch { }
                    try { vm?.Dispose(); } catch { }
                });
            }
            CleanupDb(dbPath);
        }
    }
}
