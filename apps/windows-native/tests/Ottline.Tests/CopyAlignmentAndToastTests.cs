using System.Net;
using System.Reflection;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using Ottline.App;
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
public sealed class CopyAlignmentAndToastTests
{
    private static readonly Regex HangulRegex = new(@"[가-힣]", RegexOptions.Compiled);
    private static readonly Regex FormalKoreanEndingRegex = new(@"(?:습니다|입니다)", RegexOptions.Compiled);

    [Theory]
    [InlineData("ko", "연결 코드를 복사했어요.", "연결 코드를 복사하지 못했어요. 다시 시도해 주세요.")]
    [InlineData("en", "Copied connection code.", "Could not copy the connection code. Please try again.")]
    public void TryCopyConnectionCode_CopiesRawCodeToClipboardWithoutExposingCodeInToast_AndHandlesFailure(
        string locale,
        string expectedSuccessToast,
        string expectedFailureToast)
    {
        const string rawCode = "OTTL-7K4M-9P2Q";
        string? capturedClipboard = null;

        var (ok, toast) = OttlineActionFeedback.TryCopyConnectionCode(
            rawCode,
            text => capturedClipboard = text,
            locale
        );

        Assert.True(ok);
        Assert.Equal(rawCode, capturedClipboard);
        Assert.Equal(expectedSuccessToast, toast);
        Assert.DoesNotContain(rawCode, toast, StringComparison.OrdinalIgnoreCase);

        var (failOk, failToast) = OttlineActionFeedback.TryCopyConnectionCode(
            rawCode,
            _ => throw new InvalidOperationException("Clipboard busy"),
            locale
        );

        Assert.False(failOk);
        Assert.Equal(expectedFailureToast, failToast);
        Assert.DoesNotContain(rawCode, failToast, StringComparison.OrdinalIgnoreCase);

        var expectedLoadFailed = OttlineStrings.ForLocale(locale).ToastConnectionCodeLoadFailed;
        foreach (var badCode in new[] { "   ", "OTTL-WIN2-NATIVE", "OTTL-LOCAL-SYNC" })
        {
            var touched = false;
            var (badOk, badToast) = OttlineActionFeedback.TryCopyConnectionCode(
                badCode,
                _ => touched = true,
                locale
            );
            Assert.False(badOk);
            Assert.False(touched);
            Assert.Equal(expectedLoadFailed, badToast);
        }
    }

    [Theory]
    [InlineData("ko")]
    [InlineData("en")]
    public void SaveAndCopyFeedback_CoversSuccessAndFailureInBothLocales(string locale)
    {
        var isEn = locale == "en";

        var (csvOk, csvToast) = OttlineActionFeedback.TrySaveCsv(
            @"C:\Exports\ottline-timeline-2026-12-08.csv",
            "WatchedOn,Title",
            (_, _) => { },
            locale
        );
        Assert.True(csvOk);
        Assert.Contains("ottline-timeline-2026-12-08.csv", csvToast);
        AssertLocaleClean(csvToast, isEn);

        var (csvFail, csvFailToast) = OttlineActionFeedback.TrySaveCsv(
            @"C:\Exports\ottline-timeline-2026-12-08.csv",
            "WatchedOn,Title",
            (_, _) => throw new IOException("Disk full"),
            locale
        );
        Assert.False(csvFail);
        AssertLocaleClean(csvFailToast, isEn);

        var (recOk, recToast) = OttlineActionFeedback.TrySaveRecoveryCard(
            @"C:\Exports\ottline-recovery-card-2026-12-08.png",
            _ => { },
            locale
        );
        Assert.True(recOk);
        Assert.Contains("ottline-recovery-card-2026-12-08.png", recToast);
        if (!isEn) Assert.Contains("복구 카드", recToast);
        Assert.DoesNotContain("보관 카드", recToast);
        AssertLocaleClean(recToast, isEn);

        var (recFail, recFailToast) = OttlineActionFeedback.TrySaveRecoveryCard(
            @"C:\Exports\ottline-recovery-card-2026-12-08.png",
            _ => throw new IOException("Access denied"),
            locale
        );
        Assert.False(recFail);
        if (!isEn) Assert.Contains("복구 카드", recFailToast);
        Assert.DoesNotContain("보관 카드", recFailToast);
        AssertLocaleClean(recFailToast, isEn);

        var (recapOk, recapToast) = OttlineActionFeedback.TrySaveRecapCard(
            @"C:\Exports\ottline-recap-9x16-2026-12-08.png",
            _ => { },
            locale
        );
        Assert.True(recapOk);
        Assert.Contains("ottline-recap-9x16-2026-12-08.png", recapToast);
        AssertLocaleClean(recapToast, isEn);

        var (recapFail, recapFailToast) = OttlineActionFeedback.TrySaveRecapCard(
            @"C:\Exports\ottline-recap-9x16-2026-12-08.png",
            _ => throw new IOException("Locked"),
            locale
        );
        Assert.False(recapFail);
        AssertLocaleClean(recapFailToast, isEn);

        var (shareOk, shareToast) = OttlineActionFeedback.TrySaveShareCard(
            @"C:\Exports\ott-Dune-story.png",
            _ => { },
            locale
        );
        Assert.True(shareOk);
        Assert.Contains("ott-Dune-story.png", shareToast);
        AssertLocaleClean(shareToast, isEn);

        var (shareFail, shareFailToast) = OttlineActionFeedback.TrySaveShareCard(
            @"C:\Exports\ott-Dune-story.png",
            _ => throw new IOException("Write error"),
            locale
        );
        Assert.False(shareFail);
        AssertLocaleClean(shareFailToast, isEn);

        var (copyOk, copyToast) = OttlineActionFeedback.TryCopyShareCard(() => { }, locale);
        Assert.True(copyOk);
        AssertLocaleClean(copyToast, isEn);

        var (copyFail, copyFailToast) = OttlineActionFeedback.TryCopyShareCard(
            () => throw new InvalidOperationException("Clipboard unavailable"),
            locale
        );
        Assert.False(copyFail);
        AssertLocaleClean(copyFailToast, isEn);

        var (importOk, count, importToast) = OttlineActionFeedback.TryImportNetflixCsv(
            @"C:\Exports\ViewingActivity.csv",
            _ => 3,
            locale
        );
        Assert.True(importOk);
        Assert.Equal(3, count);
        Assert.Contains("3", importToast);
        AssertLocaleClean(importToast, isEn);

        var (importFail, failCount, importFailToast) = OttlineActionFeedback.TryImportNetflixCsv(
            @"C:\Exports\ViewingActivity.csv",
            _ => throw new IOException("Bad CSV"),
            locale
        );
        Assert.False(importFail);
        Assert.Equal(0, failCount);
        AssertLocaleClean(importFailToast, isEn);
    }

    [Theory]
    [InlineData("ko")]
    [InlineData("en")]
    public void QuickRecordValidation_AndProfileSettingsToasts_AreLocalizedInBothLocales(string locale)
    {
        var isEn = locale == "en";
        var now = new DateTimeOffset(2026, 12, 8, 12, 0, 0, TimeSpan.FromHours(9));
        var s = OttlineStrings.ForLocale(locale);

        var (missingTitleOk, missingTitleToast) = OttlineActionFeedback.ValidateManualTitle(" ", locale);
        Assert.False(missingTitleOk);
        Assert.Equal(s.ToastEnterTitleName, missingTitleToast);
        AssertLocaleClean(missingTitleToast!, isEn);

        var (badDateOk, badDateToast) = OttlineActionFeedback.ValidateQuickRecordDate("2026/12/08", locale, now);
        Assert.False(badDateOk);
        Assert.Equal(s.ToastInvalidDateFormat, badDateToast);
        AssertLocaleClean(badDateToast!, isEn);

        var (futureDateOk, futureDateToast) = OttlineActionFeedback.ValidateQuickRecordDate("2026-12-09", locale, now);
        Assert.False(futureDateOk);
        Assert.Equal(s.ToastFutureDateNotAllowed, futureDateToast);
        AssertLocaleClean(futureDateToast!, isEn);

        var (validDateOk, validDateToast) = OttlineActionFeedback.ValidateQuickRecordDate("2026-12-08", locale, now);
        Assert.True(validDateOk);
        Assert.Null(validDateToast);

        AssertLocaleClean(s.ToastProfileSaved, isEn);
        AssertLocaleClean(s.ToastSettingsSaved, isEn);
        AssertLocaleClean(s.ToastSharedInTogether, isEn);
        AssertLocaleClean(s.ToastMinimizedToTray, isEn);
        AssertLocaleClean(s.ToastWatchReminderTestSent, isEn);
        AssertLocaleClean(s.DetailEmptyNoteText, isEn);
    }

    [Fact]
    public void RecoveryCardAndReinstallGuidance_MatchConfirmedTerminologyInKoAndEn()
    {
        var koStrings = OttlineStrings.ForLocale("ko");
        var enStrings = OttlineStrings.ForLocale("en");

        Assert.Equal("내 공간", koStrings.MySpaceEyebrow);
        Assert.Equal("내 공간", koStrings.MySpaceTitle);
        Assert.Equal("내 공간", koStrings.NavMySpace);
        Assert.Equal("My space", enStrings.MySpaceTitle);
        Assert.Equal("My space", enStrings.NavMySpace);

        Assert.Equal("복구 카드 저장", koStrings.MySpaceSaveRecoveryPngButton);
        Assert.Equal("복구 카드 저장", koStrings.ExportRecoveryCardButton);
        Assert.Equal("Save recovery card", enStrings.MySpaceSaveRecoveryPngButton);
        Assert.Equal("Save recovery card", enStrings.ExportRecoveryCardButton);

        Assert.Equal("새 PC나 다른 기기에서도 이어볼 수 있도록 복구 카드를 남겨두세요", koStrings.SingleDeviceHintTitle);
        Assert.Equal("Save a recovery card in case you switch PCs or devices", enStrings.SingleDeviceHintTitle);

        var koSettings = new LocalSettings(
            Locale: "ko",
            DisplayName: "차원의 기록",
            AvatarPreset: "fox",
            RecoveryCode: "OTTL-2026-TEST"
        );
        var koCard = RecoveryCardCopy.Build(koSettings, "2026-12-08");
        Assert.Equal("ottline 복구 카드", koCard.Header);
        Assert.Equal("내 기록 연결 코드", koCard.CodeLabel);
        Assert.Equal("OTTL-2026-TEST", koCard.CodeValue);
        Assert.Contains("내 공간", koCard.GuidanceLine);
        Assert.Contains("기록 연결 코드", koCard.GuidanceLine);
        Assert.Contains("서버로 전송되지 않아요", koCard.GuidanceLine);
        AssertLocaleClean(koCard.Header, isEn: false);
        AssertLocaleClean(koCard.GuidanceLine, isEn: false);

        var enSettings = koSettings with { Locale = "en", DisplayName = "My diary" };
        var enCard = RecoveryCardCopy.Build(enSettings, "2026-12-08");
        Assert.Equal("ottline recovery card", enCard.Header);
        Assert.Equal("My record connection code", enCard.CodeLabel);
        Assert.Equal("OTTL-2026-TEST", enCard.CodeValue);
        Assert.Contains("My space", enCard.GuidanceLine);
        Assert.Contains("record connection code", enCard.GuidanceLine);
        Assert.DoesNotContain("My Space", enCard.GuidanceLine);
        Assert.DoesNotContain("Recovery Code", enCard.CodeLabel);
        AssertLocaleClean(enCard.Header, isEn: true);
        AssertLocaleClean(enCard.ProfileLine, isEn: true);
        AssertLocaleClean(enCard.CodeLabel, isEn: true);
        AssertLocaleClean(enCard.GuidanceLine, isEn: true);

        var report = PersonalReportBuilder.BuildReport(Array.Empty<WatchLog>(), locale: "en");
        var koRecap = RecapCardCopy.Build(report, koSettings);
        var enRecap = RecapCardCopy.Build(report, enSettings);
        Assert.DoesNotContain("아카이브", koRecap.Headline);
        AssertLocaleClean(enRecap.Header, isEn: true);
        AssertLocaleClean(enRecap.Headline, isEn: true);
        AssertLocaleClean(enRecap.MomentsSummary, isEn: true);
        AssertLocaleClean(enRecap.FooterLine, isEn: true);
    }

    [Fact]
    public void TimelineTogetherFooterAndWidget_MatchConfirmedCopyAndSentenceCase()
    {
        var ko = OttlineStrings.ForLocale("ko");
        var en = OttlineStrings.ForLocale("en");

        Assert.Equal("보고 읽은 기록이 시간 순서로 모여요", ko.TimelinePageSubtitle);
        Assert.Equal("What you watched and read, in chronological order", en.TimelinePageSubtitle);

        Assert.Equal("함께 나누는 이야기", ko.TogetherTitle);
        Assert.Equal("Shared stories", en.TogetherTitle);
        Assert.Equal("Share in Together", en.ShareTogetherCheckLabel);
        Assert.Equal("Share in Together", en.TimelineRowShareTogetherAction);
        Assert.Equal("함께 나눴어요.", ko.ToastSharedInTogether);
        Assert.Equal("Shared in Together.", en.ToastSharedInTogether);

        Assert.Equal("About ottline", en.FooterAboutLink);
        Assert.Equal("Privacy policy", en.FooterPrivacyLink);
        Assert.Equal("My timeline", en.TimelineTitle);
        Assert.Equal("My usage report", en.FooterReportLink);
        Assert.Equal("My usage report", en.ReportHeadingTitle);
        Assert.Equal("My usage report", en.PersonalReportTitle);
        Assert.Equal("Total records", en.ReportTotalLabel);
        Assert.Equal("View all →", en.HomePublicViewAllLink);
        Assert.Equal("My record", en.TimelineFilterOriginLog);
        Assert.Equal("+ Quick record", en.WidgetBtnQuickRecord);
        Assert.Equal("스포일러가 포함된 기록이에요.", ko.SpoilerHiddenNotice);

        var enSnapshot = OttlineWidgetSnapshotBuilder.BuildSnapshot(Array.Empty<WatchLog>(), locale: "en");
        var enLargeCard = OttlineWidgetSnapshotBuilder.BuildAdaptiveCardJson(enSnapshot, "large");
        using (var doc = JsonDocument.Parse(enLargeCard))
        {
            var actionTitles = doc.RootElement.GetProperty("body")
                .EnumerateArray()
                .Where(el => el.TryGetProperty("actions", out _))
                .SelectMany(el => el.GetProperty("actions").EnumerateArray())
                .Select(a => a.GetProperty("title").GetString() ?? string.Empty)
                .ToArray();
            Assert.Contains("+ Quick record", actionTitles);
            Assert.DoesNotContain("+ Quick Record", actionTitles);
        }
        Assert.DoesNotContain("Open Quick Record", enLargeCard);
        Assert.DoesNotMatch(HangulRegex, enLargeCard);

        var koHub = InfoPagesContent.GetGuideHub("ko");
        var ottGuide = Assert.Single(koHub.Guides, g => g.Slug == "ott-watch-log");
        var allKoGuideText = string.Join("\n", ottGuide.Sections.SelectMany(sec => sec.Paragraphs));
        Assert.Contains("‘함께’에 공개되고", allKoGuideText);
        Assert.DoesNotContain("함께’ 화면", allKoGuideText);

        var koAbout = InfoPagesContent.GetAbout("ko");
        var enAbout = InfoPagesContent.GetAbout("en");
        Assert.Equal("어디서든 같은 타임라인으로", koAbout.PlatformsTitle);
        Assert.Equal("One timeline across your devices", enAbout.PlatformsTitle);
        Assert.Contains(koAbout.Platforms, p => p.IsCurrentPlatform && p.LinkLabel == "Microsoft Store에서 받기 ↗");
        Assert.Contains(enAbout.Platforms, p => p.IsCurrentPlatform && p.LinkLabel == "Get it from Microsoft Store ↗");
        Assert.Equal("Privacy policy", InfoPagesContent.GetPrivacy("en").Title);
    }

    [Fact]
    public void GovernanceScan_ZeroBannedTermsFormalEndingsOrHardcodedKoreanToasts()
    {
        var bannedKo = new[] { "보관 카드", "나의 공간", "복구 코드", "함께 화면", "‘함께’ 화면", "발자취", "아카이브" };
        var bannedEn = new[]
        {
            "My Space", "Footprints", "Share to Together", "Also share in Together",
            "About Service", "Privacy Policy", "Quick Record", "My Timeline",
            "My Usage Report", "Total Records", "View All", "My Record", "Recovery Code"
        };

        var props = typeof(OttlineStrings)
            .GetProperties(BindingFlags.Public | BindingFlags.Instance)
            .Where(p => p.PropertyType == typeof(string) && p.GetIndexParameters().Length == 0)
            .ToArray();

        foreach (var prop in props)
        {
            var koVal = (string?)prop.GetValue(OttlineStrings.Korean) ?? string.Empty;
            var enVal = (string?)prop.GetValue(OttlineStrings.English) ?? string.Empty;

            foreach (var bad in bannedKo)
            {
                Assert.True(
                    !koVal.Contains(bad, StringComparison.Ordinal),
                    $"OttlineStrings.Korean.{prop.Name} contains banned phrase '{bad}': {koVal}"
                );
            }

            Assert.True(
                !FormalKoreanEndingRegex.IsMatch(koVal),
                $"OttlineStrings.Korean.{prop.Name} contains formal 합쇼체 ending: {koVal}"
            );

            Assert.True(
                !HangulRegex.IsMatch(enVal),
                $"OttlineStrings.English.{prop.Name} contains Hangul characters: {enVal}"
            );

            foreach (var bad in bannedEn)
            {
                Assert.True(
                    !enVal.Contains(bad, StringComparison.Ordinal),
                    $"OttlineStrings.English.{prop.Name} contains disallowed phrase '{bad}': {enVal}"
                );
            }
        }

        // Static scan of MainWindow.xaml.cs & MainViewModel.cs for hardcoded Korean ShowToast calls
        var repoRoot = LocateWindowsNativeRoot();
        foreach (var relPath in new[]
        {
            Path.Combine("src", "Ottline.App", "MainWindow.xaml.cs"),
            Path.Combine("src", "Ottline.App", "ViewModels", "MainViewModel.cs")
        })
        {
            var fullPath = Path.Combine(repoRoot, relPath);
            var lines = File.ReadAllLines(fullPath);
            for (var i = 0; i < lines.Length; i++)
            {
                if (lines[i].Contains("ShowToast(", StringComparison.Ordinal))
                {
                    var snippet = string.Join(" ", lines.Skip(i).Take(3));
                    Assert.True(
                        !HangulRegex.IsMatch(snippet),
                        $"Hardcoded Korean toast found at {relPath}:{i + 1}: {snippet.Trim()}"
                    );
                }
            }
        }
    }

    [Fact]
    public void Issue263Aligned_CsvSchemaAndFeelingNumericValuesFollowContract()
    {
        Assert.Equal((5.0, "SATISFIED"), RecordFeelings.ToPayloadValues(RecordFeeling.SATISFIED));
        Assert.Equal((3.0, "NEUTRAL"), RecordFeelings.ToPayloadValues(RecordFeeling.NEUTRAL));
        Assert.Equal((1.0, "DISAPPOINTED"), RecordFeelings.ToPayloadValues(RecordFeeling.DISAPPOINTED));
        Assert.Equal((null, null), RecordFeelings.ToPayloadValues(null));

        var koCsv = CsvExporter.ExportLogsToCsv(Array.Empty<WatchLog>(), "ko");
        var koHeader = koCsv.TrimStart('\uFEFF').Split(new[] { "\r\n", "\n" }, StringSplitOptions.RemoveEmptyEntries)[0];
        Assert.Equal("기록일,제목,유형,상태,느낌,플랫폼,장소,상황,시즌,회차,메모,스포일러,수정본,평점", koHeader);

        var enCsv = CsvExporter.ExportLogsToCsv(Array.Empty<WatchLog>(), "en");
        var enHeader = enCsv.TrimStart('\uFEFF').Split(new[] { "\r\n", "\n" }, StringSplitOptions.RemoveEmptyEntries)[0];
        Assert.Equal("Date,Title,Type,Status,Feeling,Platform,Place,Occasion,Season,Episode,Note,Spoiler,Revision,Rating", enHeader);
    }

    [Theory]
    [InlineData("ko")]
    [InlineData("en")]
    public async Task ConnectedAccountWithoutCode_WhenProfileFetchFails_PreservesClipboardPngAndRecoveryHint(string locale)
    {
        var userId = "11111111-2222-4333-8444-555555555555";
        var deviceId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee";
        var dbPath = CreateTempDbPath();
        var isEn = locale == "en";
        var expectedRetryToast = OttlineStrings.ForLocale(locale).ToastConnectionCodeLoadFailed;

        var profileCallCount = 0;
        var profileShouldFail = true;
        var handler = new StubHttpHandler((req, body, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                using var doc = JsonDocument.Parse(body ?? "{}");
                var accepted = doc.RootElement.GetProperty("changes").GetProperty("logs")
                    .EnumerateArray().Select(e => e.GetProperty("id").GetString()!).ToList();
                return Task.FromResult(JsonResponse(new { accepted, rejected = Array.Empty<object>(), serverTime = "2026-12-08T12:00:00.000Z" }));
            }
            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new { serverTime = "2026-12-08T12:00:01.000Z", changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() } }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
            {
                return Task.FromResult(JsonResponse(new { devices = new[] { new { id = deviceId, os = "Windows", browser = "App", isCurrent = true } } }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
            {
                profileCallCount++;
                var failNow = profileShouldFail;
                return Task.Run(async () =>
                {
                    await Task.Delay(15).ConfigureAwait(false);
                    return failNow
                        ? new HttpResponseMessage(HttpStatusCode.InternalServerError)
                        : JsonResponse(new { userId, pairingCode = "REAL7788" });
                });
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound));
        });

        try
        {
            var vault = new InMemoryDeviceVaultStore();
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userId,
                DeviceId = deviceId,
                Locale = locale,
                RecoveryCode = null
            });
            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);

            // Sync once as single-device account while /api/auth/profile is failing (code stays null, hint becomes visible).
            repo.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("Connected Film", TitleType.movie, 2025), LogStatus.DONE, null, "2026-12-08");
            var (syncOk, _) = await repo.SyncAllAsync();
            Assert.True(syncOk);
            Assert.Null(repo.GetSettings().RecoveryCode);
            Assert.True(repo.ShouldShowSingleDeviceRecoveryHint());

            // 1) Copy entrypoint while profile fetch fails: must NOT touch clipboard, must NOT show success/ready toast, must keep hint visible.
            var clipboardValue = "KEEP-EXISTING-CLIPBOARD";
            var clipboardCalls = 0;
            var copyRes = await repo.CopyRecoveryCodeAsync(text =>
            {
                clipboardCalls++;
                clipboardValue = text;
            });
            Assert.False(copyRes.Success);
            Assert.Null(copyRes.Code);
            Assert.Equal(expectedRetryToast, copyRes.ToastMessage);
            Assert.NotEqual(OttlineStrings.ForLocale(locale).ToastConnectionCodeReady, copyRes.ToastMessage);
            Assert.NotEqual(OttlineStrings.ForLocale(locale).ToastConnectionCodeCopied, copyRes.ToastMessage);
            Assert.Equal(0, clipboardCalls);
            Assert.Equal("KEEP-EXISTING-CLIPBOARD", clipboardValue);
            Assert.Null(repo.GetSettings().RecoveryCode);
            Assert.True(repo.ShouldShowSingleDeviceRecoveryHint());
            AssertLocaleClean(copyRes.ToastMessage!, isEn);

            // 2) Export recovery card PNG entrypoint while profile fetch fails: must NOT open save dialog, must NOT write PNG, must keep hint visible.
            var dialogCalls = 0;
            var exportCalls = 0;
            var exportPath = Path.Combine(Path.GetTempPath(), $"ottline-should-not-exist-{Guid.NewGuid():N}.png");
            var exportRes = await repo.ExportRecoveryCardAsync(
                promptOutputPath: () =>
                {
                    dialogCalls++;
                    return exportPath;
                },
                exportPng: (_, p) =>
                {
                    exportCalls++;
                    File.WriteAllText(p, "should-not-be-written");
                }
            );
            Assert.False(exportRes.Success);
            Assert.Null(exportRes.Code);
            Assert.Equal(expectedRetryToast, exportRes.ToastMessage);
            Assert.Equal(0, dialogCalls);
            Assert.Equal(0, exportCalls);
            Assert.False(File.Exists(exportPath));
            Assert.True(repo.ShouldShowSingleDeviceRecoveryHint());
            AssertLocaleClean(exportRes.ToastMessage!, isEn);

            // 3) Once /api/auth/profile recovers, cancelling the SaveFileDialog must preserve the hint,
            //    then completing ExportRecoveryCardAsync writes PNG with the real server code and marks hint handled.
            profileShouldFail = false;
            var cancelRes = await repo.ExportRecoveryCardAsync(
                promptOutputPath: () => null,
                exportPng: (_, _) => exportCalls++
            );
            Assert.False(cancelRes.Success);
            Assert.True(cancelRes.DialogCancelled);
            Assert.Null(cancelRes.ToastMessage);
            Assert.Equal("REAL7788", cancelRes.Code);
            Assert.Equal(0, exportCalls);
            Assert.True(repo.ShouldShowSingleDeviceRecoveryHint());

            RecoveryCardCopyData? renderedCopy = null;
            var recoveredExport = await repo.ExportRecoveryCardAsync(
                promptOutputPath: () =>
                {
                    dialogCalls++;
                    return exportPath;
                },
                exportPng: (settings, _) =>
                {
                    exportCalls++;
                    renderedCopy = RecoveryCardCopy.Build(settings, "2026-12-08");
                }
            );
            Assert.True(recoveredExport.Success);
            Assert.Equal("REAL7788", recoveredExport.Code);
            Assert.Equal(OttlineStrings.ForLocale(locale).FormatToastRecoveryCardSaved(Path.GetFileName(exportPath)), recoveredExport.ToastMessage);
            Assert.Equal(1, dialogCalls);
            Assert.Equal(1, exportCalls);
            Assert.NotNull(renderedCopy);
            Assert.Equal("REAL7788", renderedCopy!.CodeValue);
            Assert.Equal("REAL7788", repo.GetSettings().RecoveryCode);
            Assert.Equal("REAL7788", vault.RawRecord?.PairingCode);
            Assert.False(repo.ShouldShowSingleDeviceRecoveryHint());
            Assert.True(profileCallCount >= 3);

            // 4) Subsequent CopyRecoveryCodeAsync uses the verified code without exposing it in the toast.
            var recoveredCopy = await repo.CopyRecoveryCodeAsync(text =>
            {
                clipboardCalls++;
                clipboardValue = text;
            });
            Assert.True(recoveredCopy.Success);
            Assert.Equal("REAL7788", recoveredCopy.Code);
            Assert.Equal("REAL7788", clipboardValue);
            Assert.Equal(1, clipboardCalls);
            Assert.Equal(OttlineStrings.ForLocale(locale).ToastConnectionCodeCopied, recoveredCopy.ToastMessage);
            Assert.DoesNotContain("REAL7788", recoveredCopy.ToastMessage!, StringComparison.OrdinalIgnoreCase);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Theory]
    [InlineData("ko")]
    [InlineData("en")]
    public async Task ConnectedAccountWithCachedValidCode_CopiesAndExportsOfflineWithoutProfileRequest(string locale)
    {
        var userId = "22222222-3333-4444-8555-666666666666";
        var deviceId = "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff";
        var dbPath = CreateTempDbPath();
        var profileCalls = 0;

        var handler = new StubHttpHandler((req, _, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
            {
                profileCalls++;
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.ServiceUnavailable));
        });

        try
        {
            var vault = new InMemoryDeviceVaultStore();
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userId,
                DeviceId = deviceId,
                Locale = locale,
                RecoveryCode = "CACH1234"
            });
            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);

            string? copiedCode = null;
            var copyRes = await repo.CopyRecoveryCodeAsync(c => copiedCode = c);
            Assert.True(copyRes.Success);
            Assert.Equal("CACH1234", copyRes.Code);
            Assert.Equal("CACH1234", copiedCode);
            Assert.Equal(OttlineStrings.ForLocale(locale).ToastConnectionCodeCopied, copyRes.ToastMessage);
            Assert.DoesNotContain("CACH1234", copyRes.ToastMessage!, StringComparison.OrdinalIgnoreCase);
            Assert.Equal(0, profileCalls);

            RecoveryCardCopyData? exportedCopy = null;
            var exportRes = await repo.ExportRecoveryCardAsync(
                promptOutputPath: () => @"C:\Exports\ottline-recovery-card-2026-12-08.png",
                exportPng: (settings, _) => exportedCopy = RecoveryCardCopy.Build(settings, "2026-12-08")
            );
            Assert.True(exportRes.Success);
            Assert.Equal("CACH1234", exportRes.Code);
            Assert.NotNull(exportedCopy);
            Assert.Equal("CACH1234", exportedCopy!.CodeValue);
            Assert.Equal(OttlineStrings.ForLocale(locale).FormatToastRecoveryCardSaved("ottline-recovery-card-2026-12-08.png"), exportRes.ToastMessage);
            Assert.Equal(0, profileCalls);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Fact]
    public async Task UnconnectedOfflineAndPlaceholderRecoveryCode_NeverFabricateOrExportFakeCode()
    {
        var dbPath = CreateTempDbPath();
        var handler = new StubHttpHandler((_, _, _) =>
            Task.FromResult(new HttpResponseMessage(HttpStatusCode.ServiceUnavailable)));

        try
        {
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = null,
                DeviceId = string.Empty,
                Locale = "en",
                RecoveryCode = null
            });
            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), new InMemoryDeviceVaultStore());

            var clipboardCalls = 0;
            var copyRes = await repo.CopyRecoveryCodeAsync(_ => clipboardCalls++);
            Assert.False(copyRes.Success);
            Assert.Null(copyRes.Code);
            Assert.Equal(0, clipboardCalls);
            Assert.Equal(OttlineStrings.English.ToastConnectionCodeLoadFailed, copyRes.ToastMessage);
            Assert.Null(repo.GetSettings().RecoveryCode);

            foreach (var bad in new string?[] { null, "", "   ", "OTTL-WIN2-NATIVE", "OTTL-LOCAL-SYNC" })
            {
                var badSettings = new LocalSettings(Locale: "ko", DisplayName: "Demo", RecoveryCode: bad);
                Assert.Throws<InvalidOperationException>(() => RecoveryCardCopy.Build(badSettings, "2026-12-08"));
            }
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    [Theory]
    [InlineData("ko")]
    [InlineData("en")]
    public async Task MainWindow_WhenProfileCompletesAsynchronouslyOffUiThread_RunsCopyDialogAndExportOnWpfDispatcherAndPreservesHintOnCancelOrFailure(
        string locale)
    {
        var dbPath = CreateTempDbPath();
        var pngPath = Path.Combine(Path.GetTempPath(), $"ottline-wpf-recovery-{Guid.NewGuid():N}.png");
        var userId = Guid.NewGuid().ToString("D");
        var deviceId = Guid.NewGuid().ToString("D");
        var strings = OttlineStrings.ForLocale(locale);

        var profileShouldFail = true;
        var profileCodeToReturn = "ASYNC778";
        ApartmentState? lastProfileCompletionApartment = null;
        bool? lastProfileCompletionOnWindowDispatcher = null;
        MainWindow? windowRef = null;

        var handler = new StubHttpHandler((req, body, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/sync/push")
            {
                using var doc = JsonDocument.Parse(body ?? "{}");
                var accepted = doc.RootElement.GetProperty("changes").GetProperty("logs")
                    .EnumerateArray().Select(e => e.GetProperty("id").GetString()!).ToList();
                return Task.FromResult(JsonResponse(new { accepted, rejected = Array.Empty<object>(), serverTime = "2026-12-08T12:00:00.000Z" }));
            }
            if (req.Method == HttpMethod.Get && path.StartsWith("/api/sync/pull", StringComparison.Ordinal))
            {
                return Task.FromResult(JsonResponse(new { serverTime = "2026-12-08T12:00:01.000Z", changes = new { titles = Array.Empty<object>(), logs = Array.Empty<object>() } }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/devices")
            {
                return Task.FromResult(JsonResponse(new { devices = new[] { new { id = deviceId, os = "Windows", browser = "App", isCurrent = true } } }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
            {
                var failNow = profileShouldFail;
                var codeNow = profileCodeToReturn;
                return Task.Run(async () =>
                {
                    await Task.Delay(25).ConfigureAwait(false);
                    lastProfileCompletionApartment = Thread.CurrentThread.GetApartmentState();
                    lastProfileCompletionOnWindowDispatcher = windowRef?.Dispatcher.CheckAccess();
                    return failNow
                        ? new HttpResponseMessage(HttpStatusCode.InternalServerError)
                        : JsonResponse(new { userId, pairingCode = codeNow, profileUpdatedAt = "2026-12-08T12:30:00Z" });
                });
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound));
        });

        MainViewModel? vm = null;
        MainWindow? win = null;
        try
        {
            var vault = new InMemoryDeviceVaultStore();
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userId,
                DeviceId = deviceId,
                Locale = locale,
                RecoveryCode = null
            });
            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);

            repo.SaveLogLocalFirst(TitleFallback.BuildManualVideoMetadata("WPF Film", TitleType.movie, 2025), LogStatus.DONE, null, "2026-12-08");
            var (syncOk, _) = await repo.SyncAllAsync();
            Assert.True(syncOk);
            Assert.Null(repo.GetSettings().RecoveryCode);
            Assert.True(repo.ShouldShowSingleDeviceRecoveryHint());

            (vm, win) = await WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
            {
                var createdVm = new MainViewModel(repo, skipStartupNetwork: true);
                var createdWin = new MainWindow(new[] { "--headless-capture" }, createdVm);
                return (createdVm, createdWin);
            });
            windowRef = win;

            var clipboardCalls = 0;
            string? copiedText = null;
            bool? copyRanOnDispatcher = null;
            ApartmentState? copyApartment = null;
            win.ClipboardTextSetter = text =>
            {
                win.VerifyAccess();
                clipboardCalls++;
                copiedText = text;
                copyRanOnDispatcher = win.Dispatcher.CheckAccess();
                copyApartment = Thread.CurrentThread.GetApartmentState();
            };

            var dialogCalls = 0;
            string? dialogReturnPath = null;
            bool? dialogRanOnDispatcher = null;
            ApartmentState? dialogApartment = null;
            win.SaveRecoveryCardDialogOverride = owner =>
            {
                owner.VerifyAccess();
                dialogCalls++;
                dialogRanOnDispatcher = owner.Dispatcher.CheckAccess();
                dialogApartment = Thread.CurrentThread.GetApartmentState();
                return dialogReturnPath;
            };

            // 1) Async profile failure off UI thread: preserves clipboard, SaveFileDialog, PNG, and recovery hint
            var failCopy = await await WpfDispatcherTestHost.InvokeOnDispatcherAsync(() => win.CopyRecoveryCodeFromUiAsync());
            Assert.False(failCopy.Success);
            Assert.Equal(ApartmentState.MTA, lastProfileCompletionApartment);
            Assert.False(lastProfileCompletionOnWindowDispatcher);
            Assert.Equal(0, clipboardCalls);
            Assert.Equal(strings.ToastConnectionCodeLoadFailed, vm.ToastMessage);
            Assert.True(vm.ShowSingleDeviceRecoveryHint);

            var failExport = await await WpfDispatcherTestHost.InvokeOnDispatcherAsync(() => win.ExportRecoveryCardFromUiAsync());
            Assert.False(failExport.Success);
            Assert.Equal(0, dialogCalls);
            Assert.False(File.Exists(pngPath));
            Assert.Equal(strings.ToastConnectionCodeLoadFailed, vm.ToastMessage);
            Assert.True(vm.ShowSingleDeviceRecoveryHint);

            // 2) Forced async MTA profile success + SaveFileDialog cancel: runs dialog on WPF Dispatcher and preserves hint
            profileShouldFail = false;
            dialogReturnPath = null;
            var cancelExport = await Task.Run(() => win.ExportRecoveryCardFromUiAsync());
            Assert.False(cancelExport.Success);
            Assert.True(cancelExport.DialogCancelled);
            Assert.Null(cancelExport.ToastMessage);
            Assert.Equal(ApartmentState.MTA, lastProfileCompletionApartment);
            Assert.False(lastProfileCompletionOnWindowDispatcher);
            Assert.Equal(1, dialogCalls);
            Assert.True(dialogRanOnDispatcher);
            Assert.Equal(ApartmentState.STA, dialogApartment);
            Assert.False(File.Exists(pngPath));
            Assert.True(vm.ShowSingleDeviceRecoveryHint);

            // 3) Clear cached code -> forced async MTA profile success + real CardImageExporter PNG on WPF Dispatcher
            repo.UpdateSettings(s => s with { RecoveryCode = null });
            dialogReturnPath = pngPath;
            var okExport = await Task.Run(() => win.ExportRecoveryCardFromUiAsync());
            Assert.True(okExport.Success);
            Assert.Equal("ASYNC778", okExport.Code);
            Assert.Equal(ApartmentState.MTA, lastProfileCompletionApartment);
            Assert.False(lastProfileCompletionOnWindowDispatcher);
            Assert.Equal(2, dialogCalls);
            Assert.True(dialogRanOnDispatcher);
            Assert.Equal(ApartmentState.STA, dialogApartment);
            Assert.True(File.Exists(pngPath));
            var pngBytes = await File.ReadAllBytesAsync(pngPath);
            Assert.True(pngBytes.Length > 5000);
            Assert.Equal(0x89, pngBytes[0]);
            Assert.Equal(0x50, pngBytes[1]);
            Assert.Equal(0x4E, pngBytes[2]);
            Assert.Equal(0x47, pngBytes[3]);
            Assert.Equal(strings.FormatToastRecoveryCardSaved(Path.GetFileName(pngPath)), vm.ToastMessage);
            Assert.False(vm.ShowSingleDeviceRecoveryHint);

            // 4) Clear cached code & reset hint -> forced async MTA profile success + clipboard setter on WPF Dispatcher
            repo.UpdateSettings(s => s with { RecoveryCode = null });
            db.SetAppSetting($"single_device_recovery_hint_dismissed:{userId.ToLowerInvariant()}", null);
            profileCodeToReturn = "ASYNC990";
            var okCopy = await Task.Run(() => win.CopyRecoveryCodeFromUiAsync());
            Assert.True(okCopy.Success);
            Assert.Equal("ASYNC990", okCopy.Code);
            Assert.Equal(ApartmentState.MTA, lastProfileCompletionApartment);
            Assert.False(lastProfileCompletionOnWindowDispatcher);
            Assert.Equal(1, clipboardCalls);
            Assert.Equal("ASYNC990", copiedText);
            Assert.True(copyRanOnDispatcher);
            Assert.Equal(ApartmentState.STA, copyApartment);
            Assert.Equal(strings.ToastConnectionCodeCopied, vm.ToastMessage);
            Assert.DoesNotContain("ASYNC990", vm.ToastMessage);
            Assert.False(vm.ShowSingleDeviceRecoveryHint);
        }
        finally
        {
            if (win != null || vm != null)
            {
                await WpfDispatcherTestHost.InvokeOnDispatcherAsync(() =>
                {
                    try { win?.Close(); } catch { }
                    try { vm?.Dispose(); } catch { }
                });
            }
            try { if (File.Exists(pngPath)) File.Delete(pngPath); } catch { }
            CleanupDb(dbPath);
        }
    }

    [Theory]
    [InlineData("ko")]
    [InlineData("en")]
    public async Task DelayedProfileResponse_WhenAccountSwitchesOrResetsInFlight_NeverAppliesCopiesExportsOrDismissesNewSession(
        string locale)
    {
        var dbPath = CreateTempDbPath();
        var userIdA = Guid.NewGuid().ToString("D");
        var deviceIdA = Guid.NewGuid().ToString("D");
        var deviceIdA2 = Guid.NewGuid().ToString("D");
        var userIdB = Guid.NewGuid().ToString("D");
        var deviceIdB = Guid.NewGuid().ToString("D");
        var regUserId = Guid.NewGuid().ToString("D");
        var regDeviceId = Guid.NewGuid().ToString("D");
        var strings = OttlineStrings.ForLocale(locale);

        var gateLock = new object();
        var profileGateQueue = new Queue<(TaskCompletionSource<bool> Started, TaskCompletionSource<HttpResponseMessage> Release)>();
        var registerProfileFirstCallFail = false;

        (TaskCompletionSource<bool> Started, TaskCompletionSource<HttpResponseMessage> Release) EnqueueProfileGate()
        {
            var pair = (
                new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously),
                new TaskCompletionSource<HttpResponseMessage>(TaskCreationOptions.RunContinuationsAsynchronously)
            );
            lock (gateLock)
            {
                profileGateQueue.Enqueue(pair);
            }
            return pair;
        }

        var handler = new StubHttpHandler((req, _, _) =>
        {
            var path = req.RequestUri?.PathAndQuery ?? string.Empty;
            if (req.Method == HttpMethod.Post && path == "/api/auth/register")
            {
                // Return a placeholder pairingCode so EnsureRegisteredAsync leaves RecoveryCode null
                // and EnsureRecoveryCodeAsync enters the post-registration /api/auth/profile branch.
                return Task.FromResult(JsonResponse(new
                {
                    userId = regUserId,
                    deviceId = regDeviceId,
                    pairingCode = "OTTL-LOCAL-SYNC",
                    issuedAt = "2026-12-08T11:00:00Z"
                }));
            }
            if (req.Method == HttpMethod.Get && path == "/api/auth/profile")
            {
                if (registerProfileFirstCallFail)
                {
                    registerProfileFirstCallFail = false;
                    return Task.FromResult(new HttpResponseMessage(HttpStatusCode.ServiceUnavailable));
                }

                (TaskCompletionSource<bool> Started, TaskCompletionSource<HttpResponseMessage> Release) gate;
                lock (gateLock)
                {
                    if (profileGateQueue.Count == 0)
                    {
                        return Task.FromResult(new HttpResponseMessage(HttpStatusCode.InternalServerError));
                    }
                    gate = profileGateQueue.Dequeue();
                }

                gate.Started.TrySetResult(true);
                return gate.Release.Task;
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound));
        });

        void SeedSingleDeviceSyncedLog(OttlineDatabase database, OttlineRepository repository, string targetUserId)
        {
            var saved = repository.SaveLogLocalFirst(
                TitleFallback.BuildManualVideoMetadata($"Film-{targetUserId[..6]}", TitleType.movie, 2025),
                LogStatus.DONE,
                null,
                "2026-12-08");
            database.MarkLogSynced(saved.Id);
            database.SetAppSetting($"connected_device_count:{targetUserId.ToLowerInvariant()}", "1");
            database.SetAppSetting($"single_device_recovery_hint_dismissed:{targetUserId.ToLowerInvariant()}", null);
        }

        try
        {
            var vault = new InMemoryDeviceVaultStore();
            var db = new OttlineDatabase(dbPath);
            db.SaveSettings(db.LoadSettings() with
            {
                BaseUrl = "https://mock.ottline.test",
                UserId = userIdA,
                DeviceId = deviceIdA,
                Locale = locale,
                RecoveryCode = null,
                RecoveryCodeIssuedAt = null
            });
            using var repo = new OttlineRepository(db, new OttlineApiClient(new HttpClient(handler)), vault);

            // Case 1: Connected Account A starts Copy & Export -> switches to Account B (no cached code, recovery hint visible) -> Account A's delayed 200 OK arrives
            var copyGate1 = EnqueueProfileGate();
            var exportGate1 = EnqueueProfileGate();

            var clipboardCalls = 0;
            var dialogCalls = 0;
            var exportCalls = 0;
            var copyTask1 = repo.CopyRecoveryCodeAsync(_ => clipboardCalls++);
            var exportTask1 = repo.ExportRecoveryCardAsync(
                promptOutputPath: () => { dialogCalls++; return @"C:\ShouldNotWrite\stale.png"; },
                exportPng: (_, _) => exportCalls++);

            await copyGate1.Started.Task.WaitAsync(TimeSpan.FromSeconds(5));
            await exportGate1.Started.Task.WaitAsync(TimeSpan.FromSeconds(5));

            repo.CommitManualPairSession(userIdB, deviceIdB, recoveryCode: null);
            SeedSingleDeviceSyncedLog(db, repo, userIdB);
            Assert.True(repo.ShouldShowSingleDeviceRecoveryHint());

            _ = Task.Run(() => copyGate1.Release.TrySetResult(
                JsonResponse(new { userId = userIdA, pairingCode = "STALE111", profileUpdatedAt = "2026-12-08T01:00:00Z" })));
            _ = Task.Run(() => exportGate1.Release.TrySetResult(
                JsonResponse(new { userId = userIdA, pairingCode = "STALE111", profileUpdatedAt = "2026-12-08T01:00:00Z" })));

            var copyRes1 = await copyTask1;
            var exportRes1 = await exportTask1;
            Assert.False(copyRes1.Success);
            Assert.Null(copyRes1.Code);
            Assert.Equal(strings.ToastConnectionCodeLoadFailed, copyRes1.ToastMessage);
            Assert.False(exportRes1.Success);
            Assert.Null(exportRes1.Code);
            Assert.Equal(strings.ToastConnectionCodeLoadFailed, exportRes1.ToastMessage);
            Assert.Equal(0, clipboardCalls);
            Assert.Equal(0, dialogCalls);
            Assert.Equal(0, exportCalls);

            var afterSwitch1 = repo.GetSettings();
            Assert.Equal(userIdB, afterSwitch1.UserId);
            Assert.Equal(deviceIdB, afterSwitch1.DeviceId);
            Assert.Null(afterSwitch1.RecoveryCode);
            Assert.Null(afterSwitch1.RecoveryCodeIssuedAt);
            Assert.Equal(userIdB, vault.ReadLocalDeviceCredential()?.UserId);
            Assert.Null(vault.ReadLocalDeviceCredential()?.PairingCode);
            Assert.True(repo.ShouldShowSingleDeviceRecoveryHint());

            // Case 2: Connected Account A -> switches to Account B with its own valid code "NEWB2222" -> delayed Account A 200 OK & 401 must NOT overwrite or revoke Account B
            repo.CommitManualPairSession(userIdA, deviceIdA, recoveryCode: null);
            var gate2Ok = EnqueueProfileGate();
            var gate2Unauth = EnqueueProfileGate();

            var copyTask2Ok = repo.CopyRecoveryCodeAsync(_ => clipboardCalls++);
            var copyTask2Unauth = repo.CopyRecoveryCodeAsync(_ => clipboardCalls++);
            await gate2Ok.Started.Task.WaitAsync(TimeSpan.FromSeconds(5));
            await gate2Unauth.Started.Task.WaitAsync(TimeSpan.FromSeconds(5));

            repo.CommitManualPairSession(userIdB, deviceIdB, recoveryCode: "NEWB2222");

            _ = Task.Run(() => gate2Ok.Release.TrySetResult(
                JsonResponse(new { userId = userIdA, pairingCode = "STALE222", profileUpdatedAt = "2026-12-08T02:00:00Z" })));
            _ = Task.Run(() => gate2Unauth.Release.TrySetResult(
                new HttpResponseMessage(HttpStatusCode.Unauthorized)));

            var res2Ok = await copyTask2Ok;
            var res2Unauth = await copyTask2Unauth;
            Assert.False(res2Ok.Success);
            Assert.False(res2Unauth.Success);
            Assert.Equal(strings.ToastConnectionCodeLoadFailed, res2Unauth.ToastMessage);
            Assert.False(repo.IsRevokedReconnectPending);
            Assert.Equal(userIdB, repo.GetSettings().UserId);
            Assert.Equal("NEWB2222", repo.GetSettings().RecoveryCode);
            Assert.Equal("NEWB2222", vault.ReadLocalDeviceCredential()?.PairingCode);
            Assert.Equal(0, clipboardCalls);

            // Case 2b: Same user A reconnected on a NEW deviceIdA2 while old deviceIdA's 401 is in flight -> must NOT revoke deviceIdA2
            repo.CommitManualPairSession(userIdA, deviceIdA, recoveryCode: null);
            var gate2bUnauth = EnqueueProfileGate();
            var copyTask2b = repo.CopyRecoveryCodeAsync(_ => clipboardCalls++);
            await gate2bUnauth.Started.Task.WaitAsync(TimeSpan.FromSeconds(5));

            repo.CommitManualPairSession(userIdA, deviceIdA2, recoveryCode: "RECON333");
            _ = Task.Run(() => gate2bUnauth.Release.TrySetResult(new HttpResponseMessage(HttpStatusCode.Unauthorized)));

            var res2b = await copyTask2b;
            Assert.False(res2b.Success);
            Assert.Equal(strings.ToastConnectionCodeLoadFailed, res2b.ToastMessage);
            Assert.False(repo.IsRevokedReconnectPending);
            Assert.Equal(deviceIdA2, repo.GetSettings().DeviceId);
            Assert.Equal("RECON333", repo.GetSettings().RecoveryCode);

            // Case 3: Connected Account A starts Export -> local device reset happens in flight -> delayed 200 OK must NOT repopulate settings/vault or export
            repo.CommitManualPairSession(userIdA, deviceIdA, recoveryCode: null);
            repo.UpdateSettings(s => s with { RecoveryCode = null, RecoveryCodeIssuedAt = null });
            var gate3 = EnqueueProfileGate();
            var exportTask3 = repo.ExportRecoveryCardAsync(
                promptOutputPath: () => { dialogCalls++; return @"C:\ShouldNotWrite\reset.png"; },
                exportPng: (_, _) => exportCalls++);
            await gate3.Started.Task.WaitAsync(TimeSpan.FromSeconds(5));

            repo.ResetLocalDeviceSession();
            _ = Task.Run(() => gate3.Release.TrySetResult(
                JsonResponse(new { userId = userIdA, pairingCode = "STALE999", profileUpdatedAt = "2026-12-08T03:00:00Z" })));

            var res3 = await exportTask3;
            Assert.False(res3.Success);
            Assert.Null(res3.Code);
            Assert.Null(repo.GetSettings().UserId);
            Assert.Null(repo.GetSettings().RecoveryCode);
            Assert.Null(vault.ReadLocalDeviceCredential());
            Assert.Equal(0, dialogCalls);
            Assert.Equal(0, exportCalls);

            // Case 4: Unconnected -> EnsureRegisteredAsync -> post-register /api/auth/profile branch delayed while switching to Account B
            registerProfileFirstCallFail = true;
            var gate4 = EnqueueProfileGate();
            var copyTask4 = repo.CopyRecoveryCodeAsync(_ => clipboardCalls++);
            await gate4.Started.Task.WaitAsync(TimeSpan.FromSeconds(5));
            Assert.Equal(regUserId, repo.GetSettings().UserId);
            Assert.Null(repo.GetSettings().RecoveryCode);

            repo.CommitManualPairSession(userIdB, deviceIdB, recoveryCode: "NEWB7777");
            SeedSingleDeviceSyncedLog(db, repo, userIdB);
            Assert.True(repo.ShouldShowSingleDeviceRecoveryHint());

            _ = Task.Run(() => gate4.Release.TrySetResult(
                JsonResponse(new { userId = regUserId, pairingCode = "STALEREG", profileUpdatedAt = "2026-12-08T04:00:00Z" })));

            var res4 = await copyTask4;
            Assert.False(res4.Success);
            Assert.Null(res4.Code);
            Assert.Equal(strings.ToastConnectionCodeLoadFailed, res4.ToastMessage);
            Assert.Equal(userIdB, repo.GetSettings().UserId);
            Assert.Equal(deviceIdB, repo.GetSettings().DeviceId);
            Assert.Equal("NEWB7777", repo.GetSettings().RecoveryCode);
            Assert.Equal(userIdB, vault.ReadLocalDeviceCredential()?.UserId);
            Assert.Equal("NEWB7777", vault.ReadLocalDeviceCredential()?.PairingCode);
            Assert.True(repo.ShouldShowSingleDeviceRecoveryHint());
            Assert.Equal(0, clipboardCalls);
        }
        finally
        {
            CleanupDb(dbPath);
        }
    }

    internal static class WpfDispatcherTestHost
    {
        private static readonly Lazy<System.Windows.Threading.Dispatcher> LazyDispatcher = new(StartStaDispatcher, isThreadSafe: true);

        public static System.Windows.Threading.Dispatcher Dispatcher => LazyDispatcher.Value;

        private static System.Windows.Threading.Dispatcher StartStaDispatcher()
        {
            var ready = new TaskCompletionSource<System.Windows.Threading.Dispatcher>(TaskCreationOptions.RunContinuationsAsynchronously);
            var thread = new Thread(() =>
            {
                try
                {
                    var dispatcher = System.Windows.Threading.Dispatcher.CurrentDispatcher;
                    SynchronizationContext.SetSynchronizationContext(
                        new System.Windows.Threading.DispatcherSynchronizationContext(dispatcher));
                    Ottline.App.App.IsHeadlessAssetExport = true;
                    System.Windows.Media.RenderOptions.ProcessRenderMode = System.Windows.Interop.RenderMode.SoftwareOnly;
                    if (System.Windows.Application.Current == null)
                    {
                        var app = new Ottline.App.App
                        {
                            ShutdownMode = System.Windows.ShutdownMode.OnExplicitShutdown
                        };
                        app.InitializeComponent();
                        Ottline.App.Theme.OttlineThemeManager.ApplyTheme(ThemeMode.LIGHT);
                    }
                    ready.SetResult(dispatcher);
                    System.Windows.Threading.Dispatcher.Run();
                }
                catch (Exception ex)
                {
                    ready.TrySetException(ex);
                }
            })
            {
                IsBackground = true,
                Name = "OttlineWpfTestStaDispatcher"
            };
            thread.SetApartmentState(ApartmentState.STA);
            thread.Start();
            return ready.Task.GetAwaiter().GetResult();
        }

        public static Task<T> InvokeOnDispatcherAsync<T>(Func<T> func) =>
            Dispatcher.InvokeAsync(func).Task;

        public static Task InvokeOnDispatcherAsync(Action action) =>
            Dispatcher.InvokeAsync(action).Task;
    }

    private sealed class StubHttpHandler : HttpMessageHandler
    {
        private readonly Func<HttpRequestMessage, string?, CancellationToken, Task<HttpResponseMessage>> _fn;

        public StubHttpHandler(Func<HttpRequestMessage, string?, CancellationToken, Task<HttpResponseMessage>> fn) => _fn = fn;

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            var body = request.Content != null
                ? await request.Content.ReadAsStringAsync(cancellationToken).ConfigureAwait(false)
                : null;
            return await _fn(request, body, cancellationToken).ConfigureAwait(false);
        }
    }

    private static HttpResponseMessage JsonResponse(object payload, HttpStatusCode statusCode = HttpStatusCode.OK) =>
        new(statusCode)
        {
            Content = new StringContent(JsonSerializer.Serialize(payload), Encoding.UTF8, "application/json")
        };

    private static string CreateTempDbPath() =>
        Path.Combine(Path.GetTempPath(), $"ottline-copy-test-{Guid.NewGuid():N}.db");

    private static void CleanupDb(string dbPath)
    {
        foreach (var candidate in new[] { dbPath, $"{dbPath}-wal", $"{dbPath}-shm" })
        {
            try
            {
                if (File.Exists(candidate)) File.Delete(candidate);
            }
            catch
            {
                // Ignore temp cleanup lock
            }
        }
    }

    private static void AssertLocaleClean(string text, bool isEn)
    {
        Assert.False(string.IsNullOrWhiteSpace(text));
        if (isEn)
        {
            Assert.DoesNotMatch(HangulRegex, text);
        }
        else
        {
            Assert.DoesNotMatch(FormalKoreanEndingRegex, text);
        }
    }

    private static string LocateWindowsNativeRoot()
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
        throw new DirectoryNotFoundException("Could not locate OttlineWindows.sln root directory.");
    }
}
