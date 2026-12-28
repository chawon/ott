using Ottline.Core.I18n;

namespace Ottline.Core.Domain;

public static class ProfileDisplayName
{
    public const string LegacyDefaultSentinel = "나의 기록실";

    public static bool IsDefaultOrEmpty(string? rawDisplayName)
    {
        if (string.IsNullOrWhiteSpace(rawDisplayName))
        {
            return true;
        }

        return string.Equals(rawDisplayName.Trim(), LegacyDefaultSentinel, StringComparison.Ordinal);
    }

    public static string? NormalizeCustomName(string? rawDisplayName) =>
        IsDefaultOrEmpty(rawDisplayName) ? null : rawDisplayName!.Trim();

    public static string NormalizeForStorage(string? rawDisplayName) =>
        NormalizeCustomName(rawDisplayName) ?? string.Empty;

    public static string ResolveForDisplay(string? rawDisplayName, string? locale) =>
        NormalizeCustomName(rawDisplayName) ?? OttlineStrings.ForLocale(locale).DefaultProfileDisplayName;
}
