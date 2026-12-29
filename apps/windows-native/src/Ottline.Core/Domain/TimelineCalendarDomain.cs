using System.Globalization;
using System.Text.RegularExpressions;
using Ottline.Core.Models;

namespace Ottline.Core.Domain;

public static partial class CalendarTimeZoneHelper
{
    [GeneratedRegex(@"^\d{4}-(0[1-9]|1[0-2])$")]
    private static partial Regex MonthKeyRegex();

    [GeneratedRegex(@"^\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$")]
    private static partial Regex DayKeyRegex();

    public static string ResolveIanaTimeZoneId(TimeZoneInfo? timeZone = null)
    {
        var tz = timeZone ?? TimeZoneInfo.Local;
        if (tz.Id.Contains('/', StringComparison.Ordinal))
        {
            return tz.Id;
        }
        if (string.Equals(tz.Id, "UTC", StringComparison.OrdinalIgnoreCase))
        {
            return "UTC";
        }
        if (TimeZoneInfo.TryConvertWindowsIdToIanaId(tz.Id, out var ianaId) && !string.IsNullOrWhiteSpace(ianaId))
        {
            return ianaId;
        }
        return "UTC";
    }

    public static TimeZoneInfo FindTimeZone(string id)
    {
        if (string.IsNullOrWhiteSpace(id)) return TimeZoneInfo.Local;
        var trimmed = id.Trim();
        try
        {
            return TimeZoneInfo.FindSystemTimeZoneById(trimmed);
        }
        catch
        {
            if (TimeZoneInfo.TryConvertIanaIdToWindowsId(trimmed, out var winId) && !string.IsNullOrWhiteSpace(winId))
            {
                return TimeZoneInfo.FindSystemTimeZoneById(winId);
            }
            if (TimeZoneInfo.TryConvertWindowsIdToIanaId(trimmed, out var ianaId) && !string.IsNullOrWhiteSpace(ianaId))
            {
                return TimeZoneInfo.FindSystemTimeZoneById(ianaId);
            }
            return TimeZoneInfo.Utc;
        }
    }

    public static bool IsValidMonthKey(string? value) =>
        !string.IsNullOrWhiteSpace(value) && MonthKeyRegex().IsMatch(value.Trim());

    public static bool IsValidDayKey(string? value)
    {
        if (string.IsNullOrWhiteSpace(value)) return false;
        var trimmed = value.Trim();
        return DayKeyRegex().IsMatch(trimmed) &&
               DateOnly.TryParseExact(trimmed, "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out _);
    }

    public static string FormatLocalToday(TimeZoneInfo? timeZone = null, DateTimeOffset? nowUtc = null)
    {
        var tz = timeZone ?? TimeZoneInfo.Local;
        var instant = nowUtc ?? DateTimeOffset.UtcNow;
        var local = TimeZoneInfo.ConvertTime(instant, tz);
        return local.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
    }

    public static string FormatCurrentMonth(TimeZoneInfo? timeZone = null, DateTimeOffset? nowUtc = null) =>
        FormatLocalToday(timeZone, nowUtc)[..7];

    /// <summary>
    /// Converts a log's timestamp into the local calendar date (yyyy-MM-dd) in the given time zone.
    /// Never slices the UTC date prefix directly when an ISO-8601 instant with offset/Z is available.
    /// </summary>
    public static string ToLocalCalendarDate(WatchLog log, TimeZoneInfo? timeZone = null)
    {
        var tz = timeZone ?? TimeZoneInfo.Local;
        var raw = log.OccurredAt?.Trim();
        if (!string.IsNullOrWhiteSpace(raw) &&
            (raw.Contains('T', StringComparison.OrdinalIgnoreCase) || raw.Contains(' ', StringComparison.Ordinal)))
        {
            if (DateTimeOffset.TryParse(raw, CultureInfo.InvariantCulture,
                    DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out var dto))
            {
                var local = TimeZoneInfo.ConvertTime(dto, tz);
                return local.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
            }
        }

        if (!string.IsNullOrWhiteSpace(log.WatchedOn) && IsValidDayKey(log.WatchedOn))
        {
            return log.WatchedOn.Trim();
        }

        if (!string.IsNullOrWhiteSpace(raw) && raw.Length >= 10 && IsValidDayKey(raw[..10]))
        {
            return raw[..10];
        }

        return FormatLocalToday(tz);
    }

    public static bool TryParseOccurredAtUtc(WatchLog log, out DateTimeOffset dto)
    {
        var raw = log.OccurredAt?.Trim();
        if (!string.IsNullOrWhiteSpace(raw) &&
            DateTimeOffset.TryParse(raw, CultureInfo.InvariantCulture,
                DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out dto))
        {
            dto = dto.ToUniversalTime();
            return true;
        }
        dto = default;
        return false;
    }

    /// <summary>
    /// Computes exact [startLocal, nextMonthStartLocal) bounds in UTC, safely handling DST transitions.
    /// </summary>
    public static (DateTimeOffset FromUtc, DateTimeOffset ToUtc) GetMonthBoundsUtc(string monthKey, TimeZoneInfo? timeZone = null)
    {
        var tz = timeZone ?? TimeZoneInfo.Local;
        var normalized = IsValidMonthKey(monthKey) ? monthKey.Trim() : FormatCurrentMonth(tz);
        var startLocal = new DateOnly(
            int.Parse(normalized[..4], CultureInfo.InvariantCulture),
            int.Parse(normalized.Substring(5, 2), CultureInfo.InvariantCulture),
            1);
        var nextLocal = startLocal.AddMonths(1);
        return (LocalMidnightToUtc(startLocal, tz), LocalMidnightToUtc(nextLocal, tz));
    }

    private static DateTimeOffset LocalMidnightToUtc(DateOnly date, TimeZoneInfo tz)
    {
        var dt = date.ToDateTime(TimeOnly.MinValue, DateTimeKind.Unspecified);
        if (tz.IsInvalidTime(dt))
        {
            // DST spring-forward gap at midnight: advance to the first valid instant of that local day.
            var rules = tz.GetAdjustmentRules();
            for (var minutes = 1; minutes <= 180; minutes++)
            {
                var candidate = dt.AddMinutes(minutes);
                if (!tz.IsInvalidTime(candidate))
                {
                    return new DateTimeOffset(candidate, tz.GetUtcOffset(candidate)).ToUniversalTime();
                }
            }
            _ = rules;
        }

        if (tz.IsAmbiguousTime(dt))
        {
            var offsets = tz.GetAmbiguousTimeOffsets(dt);
            var earliestOffset = offsets.Max(); // larger offset (+0x or less negative) occurs earlier in UTC
            return new DateTimeOffset(dt, earliestOffset).ToUniversalTime();
        }

        return new DateTimeOffset(dt, tz.GetUtcOffset(dt)).ToUniversalTime();
    }

    public static string GetLocalMondayWeekStart(DateOnly localDate)
    {
        var diff = ((int)localDate.DayOfWeek + 6) % 7; // Monday=0 .. Sunday=6
        return localDate.AddDays(-diff).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
    }

    public static string GetLocalMondayWeekStart(string dayKey)
    {
        var d = DateOnly.ParseExact(dayKey, "yyyy-MM-dd", CultureInfo.InvariantCulture);
        return GetLocalMondayWeekStart(d);
    }

    public static string ShiftCalendarMonth(string monthKey, int offset)
    {
        if (!IsValidMonthKey(monthKey)) return monthKey;
        var start = new DateOnly(
            int.Parse(monthKey[..4], CultureInfo.InvariantCulture),
            int.Parse(monthKey.Substring(5, 2), CultureInfo.InvariantCulture),
            1);
        return start.AddMonths(offset).ToString("yyyy-MM", CultureInfo.InvariantCulture);
    }

    public static string ShiftCalendarDay(string dayKey, int offset)
    {
        if (!IsValidDayKey(dayKey)) return dayKey;
        var d = DateOnly.ParseExact(dayKey, "yyyy-MM-dd", CultureInfo.InvariantCulture);
        return d.AddDays(offset).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
    }

    /// <summary>
    /// Builds Sunday-first 7-column weeks for the month, matching Web calendarWeeks().
    /// Entries outside the month are null.
    /// </summary>
    public static IReadOnlyList<IReadOnlyList<string?>> BuildCalendarWeeks(string monthKey)
    {
        var normalized = IsValidMonthKey(monthKey) ? monthKey.Trim() : FormatCurrentMonth();
        var start = new DateOnly(
            int.Parse(normalized[..4], CultureInfo.InvariantCulture),
            int.Parse(normalized.Substring(5, 2), CultureInfo.InvariantCulture),
            1);
        var firstWeekday = (int)start.DayOfWeek; // Sunday = 0 .. Saturday = 6
        var daysInMonth = DateTime.DaysInMonth(start.Year, start.Month);
        var cellCount = (int)Math.Ceiling((firstWeekday + daysInMonth) / 7.0) * 7;

        var weeks = new List<IReadOnlyList<string?>>(cellCount / 7);
        for (var row = 0; row < cellCount / 7; row++)
        {
            var week = new string?[7];
            for (var col = 0; col < 7; col++)
            {
                var idx = row * 7 + col;
                var dayNum = idx - firstWeekday + 1;
                if (dayNum >= 1 && dayNum <= daysInMonth)
                {
                    week[col] = new DateOnly(start.Year, start.Month, dayNum).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
                }
            }
            weeks.Add(week);
        }
        return weeks;
    }

    public static string FormatFullDayAccessibilityLabel(string dayKey, string locale = "ko")
    {
        if (!DateOnly.TryParseExact(dayKey, "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out var date))
        {
            return dayKey;
        }
        var isEn = string.Equals(locale, "en", StringComparison.OrdinalIgnoreCase);
        var culture = isEn ? CultureInfo.GetCultureInfo("en-US") : CultureInfo.GetCultureInfo("ko-KR");
        var dt = date.ToDateTime(new TimeOnly(12, 0));
        return isEn
            ? dt.ToString("dddd, MMMM d, yyyy", culture)
            : dt.ToString("yyyy년 M월 d일 dddd", culture);
    }

    public static bool MatchesCalendarFilter(WatchLog log, ContentFilter media, bool includeWishlist)
    {
        if (!string.IsNullOrWhiteSpace(log.DeletedAt)) return false;
        if (string.IsNullOrWhiteSpace(log.Title?.Id)) return false;
        if (log.Status != LogStatus.DONE &&
            log.Status != LogStatus.IN_PROGRESS &&
            !(includeWishlist && log.Status == LogStatus.WISHLIST))
        {
            return false;
        }
        return media switch
        {
            ContentFilter.BOOK => log.Title.Type.IsBook(),
            ContentFilter.VIDEO => !log.Title.Type.IsBook(),
            _ => true
        };
    }

    public static IReadOnlyDictionary<string, IReadOnlyList<WatchLog>> GroupRecordsByLocalDay(
        IEnumerable<WatchLog> logs,
        string monthKey,
        TimeZoneInfo? timeZone = null)
    {
        var tz = timeZone ?? TimeZoneInfo.Local;
        var seenIds = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var byDay = new Dictionary<string, List<WatchLog>>(StringComparer.Ordinal);
        var prefix = $"{monthKey}-";

        foreach (var log in logs)
        {
            if (string.IsNullOrWhiteSpace(log.Id) || !seenIds.Add(log.Id)) continue;
            var day = ToLocalCalendarDate(log, tz);
            if (!day.StartsWith(prefix, StringComparison.Ordinal)) continue;
            if (!byDay.TryGetValue(day, out var list))
            {
                list = new List<WatchLog>();
                byDay[day] = list;
            }
            list.Add(log);
        }

        var result = new Dictionary<string, IReadOnlyList<WatchLog>>(byDay.Count, StringComparer.Ordinal);
        foreach (var (day, list) in byDay)
        {
            list.Sort((a, b) =>
            {
                var hasA = TryParseOccurredAtUtc(a, out var dtoA);
                var hasB = TryParseOccurredAtUtc(b, out var dtoB);
                var cmp = (hasA && hasB)
                    ? dtoB.CompareTo(dtoA)
                    : string.CompareOrdinal(b.OccurredAt, a.OccurredAt);
                if (cmp != 0) return cmp;
                return string.CompareOrdinal(a.Id, b.Id);
            });
            result[day] = list;
        }
        return result;
    }

    public static WatchLog? SelectDayCover(IReadOnlyList<WatchLog> dayLogs)
    {
        if (dayLogs.Count == 0) return null;
        foreach (var log in dayLogs)
        {
            if (log.Status == LogStatus.DONE && !string.IsNullOrWhiteSpace(GetPreferredPosterUrl(log)))
            {
                return log;
            }
        }
        foreach (var log in dayLogs)
        {
            if (log.Status == LogStatus.DONE)
            {
                return log;
            }
        }
        foreach (var log in dayLogs)
        {
            if (!string.IsNullOrWhiteSpace(GetPreferredPosterUrl(log)))
            {
                return log;
            }
        }
        return dayLogs[0];
    }

    public static string? GetPreferredPosterUrl(WatchLog log) =>
        !string.IsNullOrWhiteSpace(log.SeasonPosterUrl)
            ? log.SeasonPosterUrl.Trim()
            : (!string.IsNullOrWhiteSpace(log.Title?.PosterUrl) ? log.Title.PosterUrl.Trim() : null);

    public static bool IsCompleteMonthResponse(CalendarMonthPageResponse page, DateTimeOffset expectedFrom, DateTimeOffset expectedTo, DateTimeOffset? firstAsOf)
    {
        if (string.IsNullOrWhiteSpace(page.AsOf) || !DateTimeOffset.TryParse(page.AsOf, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out var asOfDto))
        {
            return false;
        }
        if (!DateTimeOffset.TryParse(page.From, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out var fromDto) ||
            !DateTimeOffset.TryParse(page.To, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out var toDto))
        {
            return false;
        }
        if (fromDto.ToUniversalTime() != expectedFrom.ToUniversalTime() || toDto.ToUniversalTime() != expectedTo.ToUniversalTime())
        {
            return false;
        }
        if (firstAsOf.HasValue && asOfDto.ToUniversalTime() != firstAsOf.Value.ToUniversalTime())
        {
            return false;
        }
        return true;
    }
}
