using System.IO;
using Ottline.Core.Domain;
using Ottline.Core.Models;

namespace Ottline.Core.I18n;

public sealed record RecoveryCodeActionResult(
    bool Success,
    string? Code,
    string? ToastMessage,
    bool DialogCancelled = false
);

public static class RecoveryCodeValidator
{
    private static readonly HashSet<string> LegacyPlaceholders = new(StringComparer.OrdinalIgnoreCase)
    {
        "OTTL-WIN2-NATIVE",
        "OTTL-LOCAL-SYNC",
        "—",
        "-"
    };

    public static string? NormalizeUsableCode(string? rawCode)
    {
        if (string.IsNullOrWhiteSpace(rawCode)) return null;
        var trimmed = rawCode.Trim();
        return LegacyPlaceholders.Contains(trimmed) ? null : trimmed;
    }

    public static bool IsUsableCode(string? rawCode) => NormalizeUsableCode(rawCode) != null;
}

public sealed record RecoveryCardCopyData(
    string Header,
    string ProfileLine,
    string CodeLabel,
    string CodeValue,
    string GuidanceLine
);

public static class RecoveryCardCopy
{
    public static RecoveryCardCopyData Build(LocalSettings settings, string? issuedDate = null)
    {
        var strings = OttlineStrings.ForLocale(settings.Locale);
        var isEn = strings.IsEn;
        var preset = StorybookAvatarPresetExtensions.FromKey(settings.AvatarPreset);
        var presetLabel = isEn ? preset.LabelEn() : preset.LabelKo();
        var displayName = string.IsNullOrWhiteSpace(settings.DisplayName)
            ? strings.DefaultProfileDisplayName
            : settings.DisplayName.Trim();
        var code = RecoveryCodeValidator.NormalizeUsableCode(settings.RecoveryCode)
                   ?? throw new InvalidOperationException(
                       "A verified record connection code is required to build a recovery card.");
        var today = string.IsNullOrWhiteSpace(issuedDate) ? RecordDate.TodayDate() : issuedDate.Trim();

        return new RecoveryCardCopyData(
            Header: isEn ? "ottline recovery card" : "ottline 복구 카드",
            ProfileLine: $"{displayName} ({presetLabel})",
            CodeLabel: strings.MySpaceMyCodeLabel,
            CodeValue: code,
            GuidanceLine: isEn
                ? $"Issued {today} · Open My space on a new PC or another device and enter this record connection code to continue the same timeline. Generated locally on this device and never sent to the server."
                : $"발급일 {today} · 새 PC나 다른 기기의 내 공간에서 이 기록 연결 코드를 입력하면 같은 타임라인을 이어볼 수 있어요. 이 이미지는 이 기기에서만 만들어지며 서버로 전송되지 않아요."
        );
    }
}

public sealed record RecapCardCopyData(
    string Header,
    string Headline,
    string TotalLabel,
    string TotalValue,
    string BreakdownLabel,
    string BreakdownValue,
    string MomentsHeading,
    string MomentsSummary,
    string HighlightsHeading,
    string FooterLine
);

public static class RecapCardCopy
{
    public static RecapCardCopyData Build(
        PersonalReportSummary report,
        LocalSettings settings,
        string? periodLabel = null)
    {
        var strings = OttlineStrings.ForLocale(settings.Locale);
        var isEn = strings.IsEn;
        var locale = isEn ? "en" : "ko";
        var effectivePeriod = string.IsNullOrWhiteSpace(periodLabel)
            ? strings.RecapCardDefaultPeriodLabel
            : periodLabel.Trim();
        var displayName = string.IsNullOrWhiteSpace(settings.DisplayName)
            ? strings.DefaultProfileDisplayName
            : settings.DisplayName.Trim();

        var topPlatform = report.TopPlatforms.FirstOrDefault().Label ?? (isEn ? "Various platforms" : "다양한 곳");
        var rawTopPlace = report.TopPlaces.FirstOrDefault().Label;
        var topPlace = string.IsNullOrWhiteSpace(rawTopPlace)
            ? (isEn ? "My own space" : "나만의 공간")
            : OttlinePresets.FormatPlace(rawTopPlace, locale);
        var rawTopOccasion = report.TopOccasions.FirstOrDefault().Label;
        var topOccasion = string.IsNullOrWhiteSpace(rawTopOccasion)
            ? (isEn ? "Quiet time" : "고요한 시간")
            : OttlinePresets.FormatOccasion(rawTopOccasion, locale);

        return new RecapCardCopyData(
            Header: isEn ? $"ottline · {effectivePeriod}" : $"ottline · {effectivePeriod} 리캡",
            Headline: isEn ? $"{displayName}’s timeline recap" : $"{displayName}님의 타임라인 돌아보기",
            TotalLabel: isEn ? "Total records" : "함께한 전체 기록",
            TotalValue: isEn
                ? $"{report.TotalLogs} {(report.TotalLogs == 1 ? "record" : "records")} ({report.DoneCount} finished)"
                : $"{report.TotalLogs}편 (완주 {report.DoneCount})",
            BreakdownLabel: isEn ? "Video · books" : "영상 · 책 비중",
            BreakdownValue: isEn
                ? $"Video {report.VideoCount} · Books {report.BookCount}"
                : $"영상 {report.VideoCount} · 책 {report.BookCount}",
            MomentsHeading: isEn ? "Moments you returned to" : "자주 머물렀던 순간",
            MomentsSummary: isEn
                ? $"Platform: {topPlatform}   ·   Place: {topPlace}   ·   Moment: {topOccasion}"
                : $"플랫폼: {topPlatform}   ·   장소: {topPlace}   ·   순간: {topOccasion}",
            HighlightsHeading: isEn ? "Stories that stayed with you" : "이 시기를 빛낸 작품들",
            FooterLine: isEn
                ? "What you watch and read, kept on your timeline · ottline.app"
                : "보고 읽은 순간을 나의 타임라인에 · ottline.app"
        );
    }
}

public static class OttlineActionFeedback
{
    public static (bool Success, string ToastMessage) TryCopyConnectionCode(
        string? code,
        Action<string> setClipboardText,
        string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        var usableCode = RecoveryCodeValidator.NormalizeUsableCode(code);
        if (usableCode == null)
        {
            return (false, strings.ToastConnectionCodeLoadFailed);
        }

        try
        {
            setClipboardText(usableCode);
            return (true, strings.ToastConnectionCodeCopied);
        }
        catch
        {
            return (false, strings.ToastConnectionCodeCopyFailed);
        }
    }

    public static async Task<(bool Success, string ToastMessage)> TryCopyConnectionCodeAsync(
        string? code,
        Func<string, Task> setClipboardTextAsync,
        string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        var usableCode = RecoveryCodeValidator.NormalizeUsableCode(code);
        if (usableCode == null)
        {
            return (false, strings.ToastConnectionCodeLoadFailed);
        }

        try
        {
            await setClipboardTextAsync(usableCode);
            return (true, strings.ToastConnectionCodeCopied);
        }
        catch
        {
            return (false, strings.ToastConnectionCodeCopyFailed);
        }
    }

    public static (bool Success, string ToastMessage) TrySaveCsv(
        string filePath,
        string csvContent,
        Action<string, string> writeFile,
        string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        try
        {
            writeFile(filePath, csvContent);
            return (true, strings.FormatToastCsvSaved(Path.GetFileName(filePath)));
        }
        catch
        {
            return (false, strings.ToastCsvSaveFailed);
        }
    }

    public static (bool Success, string ToastMessage) TrySaveRecoveryCard(
        string filePath,
        Action<string> exportPng,
        string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        try
        {
            exportPng(filePath);
            return (true, strings.FormatToastRecoveryCardSaved(Path.GetFileName(filePath)));
        }
        catch
        {
            return (false, strings.ToastRecoveryCardSaveFailed);
        }
    }

    public static async Task<(bool Success, string ToastMessage)> TrySaveRecoveryCardAsync(
        string filePath,
        Func<string, Task> exportPngAsync,
        string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        try
        {
            await exportPngAsync(filePath);
            return (true, strings.FormatToastRecoveryCardSaved(Path.GetFileName(filePath)));
        }
        catch
        {
            return (false, strings.ToastRecoveryCardSaveFailed);
        }
    }

    public static (bool Success, string ToastMessage) TrySaveRecapCard(
        string filePath,
        Action<string> exportPng,
        string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        try
        {
            exportPng(filePath);
            return (true, strings.FormatToastRecapCardSaved(Path.GetFileName(filePath)));
        }
        catch
        {
            return (false, strings.ToastRecapCardSaveFailed);
        }
    }

    public static (bool Success, string ToastMessage) TrySaveShareCard(
        string filePath,
        Action<string> exportPng,
        string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        try
        {
            exportPng(filePath);
            return (true, strings.FormatToastShareCardSaved(Path.GetFileName(filePath)));
        }
        catch
        {
            return (false, strings.ToastShareCardSaveFailed);
        }
    }

    public static (bool Success, string ToastMessage) TryCopyShareCard(
        Action copyImage,
        string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        try
        {
            copyImage();
            return (true, strings.ToastShareCardCopied);
        }
        catch
        {
            return (false, strings.ToastClipboardCopyFailed);
        }
    }

    public static (bool Success, int ImportedCount, string ToastMessage) TryImportNetflixCsv(
        string filePath,
        Func<string, int> importFromPath,
        string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        try
        {
            var count = importFromPath(filePath);
            return (true, count, strings.FormatToastNetflixImported(count));
        }
        catch
        {
            return (false, 0, strings.ToastNetflixImportFailed);
        }
    }

    public static (bool IsValid, string? ErrorToast) ValidateManualTitle(string? titleName, string? locale)
    {
        var strings = OttlineStrings.ForLocale(locale);
        if (string.IsNullOrWhiteSpace(titleName))
        {
            return (false, strings.ToastEnterTitleName);
        }

        return (true, null);
    }

    public static (bool IsValid, string? ErrorToast) ValidateQuickRecordDate(
        string? watchedOn,
        string? locale,
        DateTimeOffset? now = null)
    {
        var strings = OttlineStrings.ForLocale(locale);
        if (!RecordDate.IsValidDateInput(watchedOn))
        {
            return (false, strings.ToastInvalidDateFormat);
        }

        if (RecordDate.IsFutureDateInput(watchedOn, now))
        {
            return (false, strings.ToastFutureDateNotAllowed);
        }

        return (true, null);
    }
}
