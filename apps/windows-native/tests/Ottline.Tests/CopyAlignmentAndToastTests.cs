using System.Net;
using System.Reflection;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using Ottline.Core.Data;
using Ottline.Core.Domain;
using Ottline.Core.I18n;
using Ottline.Core.Local;
using Ottline.Core.Models;
using Ottline.Core.Remote;
using Xunit;

namespace Ottline.Tests;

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
    public void Issue263Exclusions_CsvSchemaAndFeelingNumericValuesRemainUnchanged()
    {
        Assert.Equal((4.5, "SATISFIED"), RecordFeelings.ToPayloadValues(RecordFeeling.SATISFIED));
        Assert.Equal((3.0, "NEUTRAL"), RecordFeelings.ToPayloadValues(RecordFeeling.NEUTRAL));
        Assert.Equal((1.5, "DISAPPOINTED"), RecordFeelings.ToPayloadValues(RecordFeeling.DISAPPOINTED));

        var csv = CsvExporter.ExportLogsToCsv(Array.Empty<WatchLog>());
        var firstLine = csv.TrimStart('\uFEFF').Split(new[] { "\r\n", "\n" }, StringSplitOptions.RemoveEmptyEntries)[0];
        Assert.Equal("WatchedOn,Title,Type,Status,Feeling,Platform,Place,Occasion,Season,Episode,Note,Spoiler,Revision", firstLine);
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
                if (profileShouldFail)
                {
                    return Task.FromResult(new HttpResponseMessage(HttpStatusCode.InternalServerError));
                }
                return Task.FromResult(JsonResponse(new { userId, pairingCode = "REAL7788" }));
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
