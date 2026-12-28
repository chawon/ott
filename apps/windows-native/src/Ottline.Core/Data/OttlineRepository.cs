using System.Globalization;
using System.Net;
using System.Text.Json;
using Ottline.Core.Domain;
using Ottline.Core.I18n;
using Ottline.Core.Local;
using Ottline.Core.Models;
using Ottline.Core.Remote;

namespace Ottline.Core.Data;

public sealed class OttlineRepository : IDisposable
{
    public const string LocalResetSuppressedKey = "local_reset_suppressed";
    public const string AuthRevokedReconnectPendingKey = "auth_revoked_reconnect_pending";
    public const string VaultReadDeferredKey = "vault_read_deferred";

    public bool IsVaultReadDeferred =>
        string.Equals(_db.GetAppSetting(VaultReadDeferredKey), "1", StringComparison.Ordinal);

    private readonly OttlineDatabase _db;
    private readonly OttlineApiClient _api;
    private readonly IDeviceVaultStore _vault;
    private readonly SemaphoreSlim _syncLock = new(1, 1);
    private readonly object _settingsLock = new();
    private readonly object _recFlightLock = new();
    private readonly Dictionary<string, Task<RecommendationLoadResult>> _inFlightRecommendationTasks = new(StringComparer.OrdinalIgnoreCase);
    private readonly Dictionary<string, RecommendationStateSnapshot> _recommendationStateCache = new(StringComparer.OrdinalIgnoreCase);
    private readonly HashSet<string> _recommendationAutoAttemptedDates = new(StringComparer.OrdinalIgnoreCase);

    public TimeSpan RecommendationPollInterval { get; set; } = TimeSpan.FromMilliseconds(1500);
    public int RecommendationMaxPollAttempts { get; set; } = 80;
    public int RecommendationMaxConsecutivePollFailures { get; set; } = 5;
    public bool EnableRecommendationPosterEnrichment { get; set; } = true;

    public OttlineRepository(
        OttlineDatabase? db = null,
        OttlineApiClient? api = null,
        IDeviceVaultStore? vaultStore = null)
    {
        _db = db ?? new OttlineDatabase();
        _api = api ?? new OttlineApiClient();
        _vault = vaultStore ?? (db == null ? new WindowsCredentialVaultStore() : NullDeviceVaultStore.Instance);
        InitializeOrRestoreDeviceSession();
        RefreshApiConfiguration();
    }

    public OttlineDatabase Database => _db;
    public OttlineApiClient Api => _api;
    public IDeviceVaultStore Vault => _vault;

    public LocalSettings GetSettings() => _db.LoadSettings();

    private long _sessionGeneration;
    public long SessionGeneration => Interlocked.Read(ref _sessionGeneration);

    public LocalSettings UpdateSettings(Func<LocalSettings, LocalSettings> mutator)
    {
        lock (_settingsLock)
        {
            var current = _db.LoadSettings();
            var updated = mutator(current);
            if (!string.Equals(current.UserId, updated.UserId, StringComparison.OrdinalIgnoreCase) ||
                !string.Equals(current.DeviceId, updated.DeviceId, StringComparison.OrdinalIgnoreCase))
            {
                Interlocked.Increment(ref _sessionGeneration);
            }
            _db.SaveSettings(updated);
            RefreshApiConfiguration(updated);
            return updated;
        }
    }

    private void RefreshApiConfiguration(LocalSettings? settings = null)
    {
        var s = settings ?? _db.LoadSettings();
        var effectiveDeviceId = Guid.TryParse(s.DeviceId, out _)
            ? s.DeviceId
            : (Guid.TryParse(s.AuthToken, out _) ? s.AuthToken! : s.DeviceId);
        _api.Configure(s.BaseUrl, s.AuthToken, effectiveDeviceId, s.Locale, s.UserId, s.ClientId);
    }

    public void RefreshApi() => RefreshApiConfiguration();

    private static string? ResolveEffectiveDeviceId(LocalSettings settings)
    {
        if (Guid.TryParse(settings.DeviceId, out _)) return settings.DeviceId.Trim();
        if (Guid.TryParse(settings.AuthToken, out _)) return settings.AuthToken!.Trim();
        return null;
    }

    private static string ConnectedDeviceCountKey(string userId) =>
        $"connected_device_count:{userId.Trim().ToLowerInvariant()}";

    private static string SingleDeviceRecoveryHintDismissedKey(string userId) =>
        $"single_device_recovery_hint_dismissed:{userId.Trim().ToLowerInvariant()}";

    private static string ReconnectSyncPendingKey(string userId) =>
        $"reconnect_sync_pending:{userId.Trim().ToLowerInvariant()}";

    public bool IsReconnectSyncPending
    {
        get
        {
            if (IsRevokedReconnectPending) return false;
            var s = _db.LoadSettings();
            if (!Guid.TryParse(s.UserId, out _)) return false;
            return string.Equals(_db.GetAppSetting(ReconnectSyncPendingKey(s.UserId!)), "1", StringComparison.Ordinal);
        }
    }

    public bool HasPendingDeviceRecovery => IsRevokedReconnectPending || IsReconnectSyncPending;

    public RevokedReconnectState? GetRevokedReconnectState()
    {
        var raw = _db.GetAppSetting(AuthRevokedReconnectPendingKey);
        if (string.IsNullOrWhiteSpace(raw)) return null;
        try
        {
            var parsed = JsonSerializer.Deserialize<RevokedReconnectState>(raw);
            if (parsed != null && Guid.TryParse(parsed.UserId, out _) && Guid.TryParse(parsed.RevokedDeviceId, out _))
            {
                return parsed;
            }
        }
        catch
        {
            // Ignore corrupt state
        }
        return null;
    }

    public bool IsRevokedReconnectPending => GetRevokedReconnectState() != null;

    private void MarkDeviceRevoked(string userId, string deviceId, bool codeRejected = false)
    {
        if (!Guid.TryParse(userId, out _) || !Guid.TryParse(deviceId, out _)) return;
        var existing = GetRevokedReconnectState();
        var state = new RevokedReconnectState(
            UserId: userId.Trim(),
            RevokedDeviceId: deviceId.Trim(),
            DetectedAt: existing?.DetectedAt ?? DateTimeOffset.UtcNow.ToString("O", CultureInfo.InvariantCulture),
            CodeRejected: codeRejected || (existing?.CodeRejected ?? false)
        );
        _db.SetAppSetting(AuthRevokedReconnectPendingKey, JsonSerializer.Serialize(state));
        Interlocked.Increment(ref _sessionGeneration);
    }

    private void ClearRevokedReconnectState()
    {
        var existing = GetRevokedReconnectState();
        if (existing != null && Guid.TryParse(existing.UserId, out _))
        {
            _db.SetAppSetting(ReconnectSyncPendingKey(existing.UserId), null);
        }
        var current = _db.LoadSettings();
        if (Guid.TryParse(current.UserId, out _))
        {
            _db.SetAppSetting(ReconnectSyncPendingKey(current.UserId!), null);
        }
        _db.SetAppSetting(AuthRevokedReconnectPendingKey, null);
    }

    private void PersistVaultFromSettings(LocalSettings settings)
    {
        if (IsRevokedReconnectPending) return;
        var effectiveDeviceId = ResolveEffectiveDeviceId(settings);
        if (!Guid.TryParse(settings.UserId, out _) || string.IsNullOrWhiteSpace(effectiveDeviceId))
        {
            return;
        }

        _vault.WriteLocalDeviceCredential(
            settings.UserId.Trim(),
            effectiveDeviceId,
            string.IsNullOrWhiteSpace(settings.RecoveryCode) ? null : settings.RecoveryCode.Trim()
        );
    }

    public void SyncVaultFromCurrentSettings()
    {
        PersistVaultFromSettings(_db.LoadSettings());
    }

    private DeviceVaultReadOutcome TryResolveVaultBeforeAuth()
    {
        var settings = _db.LoadSettings();
        var effectiveDeviceId = ResolveEffectiveDeviceId(settings);
        if (Guid.TryParse(settings.UserId, out _) && !string.IsNullOrWhiteSpace(effectiveDeviceId))
        {
            _db.SetAppSetting(VaultReadDeferredKey, null);
            return DeviceVaultReadOutcome.Found;
        }

        if (string.Equals(_db.GetAppSetting(LocalResetSuppressedKey), "1", StringComparison.Ordinal))
        {
            if (_db.GetAllLogs().Count == 0 && _db.GetPendingOutbox().Count == 0)
            {
                return DeviceVaultReadOutcome.NotFound;
            }

            // User intentionally created new local records after an explicit local reset.
            // Ensure any stale vault entry is deleted before clearing suppression and registering anew.
            if (!_vault.DeleteLocalDeviceCredential())
            {
                _db.SetAppSetting(VaultReadDeferredKey, "1");
                return DeviceVaultReadOutcome.ReadFailed;
            }
            _db.SetAppSetting(LocalResetSuppressedKey, null);
            _db.SetAppSetting(VaultReadDeferredKey, null);
            return DeviceVaultReadOutcome.NotFound;
        }

        var probe = _vault.ProbeLocalDeviceCredential();
        if (probe.Outcome == DeviceVaultReadOutcome.ReadFailed)
        {
            _db.SetAppSetting(VaultReadDeferredKey, "1");
            return DeviceVaultReadOutcome.ReadFailed;
        }

        if (probe.Outcome == DeviceVaultReadOutcome.Found && probe.Record != null)
        {
            var restoredUserId = probe.Record.UserId.Trim();
            var restoredDeviceId = probe.Record.DeviceId.Trim();
            var restoredCode = string.IsNullOrWhiteSpace(probe.Record.PairingCode) ? null : probe.Record.PairingCode.Trim();

            var restored = settings with
            {
                UserId = restoredUserId,
                DeviceId = restoredDeviceId,
                AuthToken = null,
                RecoveryCode = restoredCode,
                LastSyncCursor = null,
                LastSyncedAt = null,
                HasCompletedBrowserHandoff = true,
                HasDismissedMigrationBanner = true
            };
            _db.SaveSettings(restored);
            _db.SetAppSetting(SyncForceFullPullKey(restoredUserId), "1");
            _db.SetAppSetting(VaultReadDeferredKey, null);
            RefreshApiConfiguration(restored);
            return DeviceVaultReadOutcome.Found;
        }

        _db.SetAppSetting(VaultReadDeferredKey, null);
        return DeviceVaultReadOutcome.NotFound;
    }

    private void InitializeOrRestoreDeviceSession()
    {
        var settings = _db.LoadSettings();
        var effectiveDeviceId = ResolveEffectiveDeviceId(settings);

        // Case A: Existing active installation with valid (UserId, DeviceId) — preserve all local data and backfill vault.
        if (Guid.TryParse(settings.UserId, out _) && !string.IsNullOrWhiteSpace(effectiveDeviceId))
        {
            _db.SetAppSetting(LocalResetSuppressedKey, null);
            _db.SetAppSetting(VaultReadDeferredKey, null);
            var normalized = string.Equals(settings.DeviceId, effectiveDeviceId, StringComparison.Ordinal)
                ? settings
                : settings with { DeviceId = effectiveDeviceId };
            if (!ReferenceEquals(normalized, settings))
            {
                _db.SaveSettings(normalized);
            }
            if (!IsRevokedReconnectPending)
            {
                PersistVaultFromSettings(normalized);
            }
            return;
        }

        // Respect explicit local device reset so restarting never resurrects a cleared timeline.
        if (string.Equals(_db.GetAppSetting(LocalResetSuppressedKey), "1", StringComparison.Ordinal))
        {
            return;
        }

        // Case B: Unlinked local DB on same PC & same Windows user.
        // Always probe when DB is empty OR when a prior vault read failed and buffered local edits.
        if (IsVaultReadDeferred || (_db.GetAllLogs().Count == 0 && _db.GetPendingOutbox().Count == 0))
        {
            TryResolveVaultBeforeAuth();
        }
    }

    public string? GetSavedReconnectPairingCode()
    {
        var settings = _db.LoadSettings();
        if (!string.IsNullOrWhiteSpace(settings.RecoveryCode))
        {
            return settings.RecoveryCode.Trim();
        }
        var vaultRec = _vault.ReadLocalDeviceCredential();
        return string.IsNullOrWhiteSpace(vaultRec?.PairingCode) ? null : vaultRec!.PairingCode!.Trim();
    }

    public async Task<PairReconnectResult> ConfirmRevokedDeviceReconnectAsync(
        string? manualCodeOverride = null,
        CancellationToken ct = default)
    {
        var currentSettings = _db.LoadSettings();
        var revokedState = GetRevokedReconnectState();

        // If POST /api/auth/pair already succeeded on an earlier attempt and issued a new deviceId,
        // retry only the remaining outbox push + full pull (since=null, valid serverTime) using
        // that SAME newly issued deviceId rather than calling /api/auth/pair again.
        if (revokedState == null && IsReconnectSyncPending)
        {
            var existingDeviceId = ResolveEffectiveDeviceId(currentSettings);
            await SyncAllAsync(ct).ConfigureAwait(false);
            var afterRetry = _db.LoadSettings();
            var completed = !IsReconnectSyncPending && !IsRevokedReconnectPending;
            return new PairReconnectResult(
                Outcome: completed ? PairReconnectOutcome.Paired : PairReconnectOutcome.PairedSyncPending,
                UserId: afterRetry.UserId,
                DeviceId: existingDeviceId ?? afterRetry.DeviceId,
                PairingCode: afterRetry.RecoveryCode,
                StatusCode: 200
            );
        }

        var expectedUserId = revokedState?.UserId
                             ?? (Guid.TryParse(currentSettings.UserId, out _) ? currentSettings.UserId!.Trim() : null);

        var codeToUse = !string.IsNullOrWhiteSpace(manualCodeOverride)
            ? manualCodeOverride.Trim()
            : GetSavedReconnectPairingCode();

        if (string.IsNullOrWhiteSpace(codeToUse))
        {
            if (revokedState != null)
            {
                MarkDeviceRevoked(revokedState.UserId, revokedState.RevokedDeviceId, codeRejected: true);
            }
            return new PairReconnectResult(PairReconnectOutcome.InvalidOrExpiredCode, StatusCode: 400);
        }

        RefreshApiConfiguration(currentSettings);
        var pairRes = await _api.PairForReconnectAsync(codeToUse, ct).ConfigureAwait(false);
        if (pairRes.Outcome == PairReconnectOutcome.InvalidOrExpiredCode)
        {
            if (revokedState != null)
            {
                MarkDeviceRevoked(revokedState.UserId, revokedState.RevokedDeviceId, codeRejected: true);
            }
            return pairRes;
        }

        if (!pairRes.IsSuccess || string.IsNullOrWhiteSpace(pairRes.UserId) || string.IsNullOrWhiteSpace(pairRes.DeviceId))
        {
            return pairRes;
        }

        var hasLocalData = _db.GetAllLogs().Count > 0 || _db.GetPendingOutbox().Count > 0;
        if (hasLocalData
            && !string.IsNullOrWhiteSpace(expectedUserId)
            && !string.Equals(expectedUserId, pairRes.UserId, StringComparison.OrdinalIgnoreCase))
        {
            return new PairReconnectResult(
                PairReconnectOutcome.AccountMismatch,
                UserId: pairRes.UserId,
                StatusCode: pairRes.StatusCode
            );
        }

        ClearRevokedReconnectState();
        _db.SetAppSetting(LocalResetSuppressedKey, null);
        _db.SetAppSetting(SyncForceFullPullKey(pairRes.UserId), "1");
        _db.SetAppSetting(ReconnectSyncPendingKey(pairRes.UserId), "1");

        var updated = UpdateSettings(s => s with
        {
            UserId = pairRes.UserId,
            DeviceId = pairRes.DeviceId,
            AuthToken = null,
            RecoveryCode = !string.IsNullOrWhiteSpace(pairRes.PairingCode) ? pairRes.PairingCode : codeToUse,
            LastSyncCursor = null,
            HasCompletedBrowserHandoff = true,
            HasDismissedMigrationBanner = true
        });
        PersistVaultFromSettings(updated);

        await SyncAllAsync(ct).ConfigureAwait(false);
        if (IsReconnectSyncPending || IsRevokedReconnectPending)
        {
            return pairRes with { Outcome = PairReconnectOutcome.PairedSyncPending };
        }
        return pairRes;
    }

    public void CommitManualPairSession(string userId, string deviceId, string? recoveryCode)
    {
        lock (_settingsLock)
        {
            ClearRevokedReconnectState();
            _db.SetAppSetting(LocalResetSuppressedKey, null);
            if (Guid.TryParse(userId, out _))
            {
                _db.SetAppSetting(SyncForceFullPullKey(userId), "1");
                _db.SetAppSetting(ReconnectSyncPendingKey(userId), null);
            }
            var normalizedCode = RecoveryCodeValidator.NormalizeUsableCode(recoveryCode);
            Interlocked.Increment(ref _sessionGeneration);
            var updated = UpdateSettings(s =>
            {
                var nextUserId = string.IsNullOrWhiteSpace(userId) ? s.UserId : userId.Trim();
                var isSameUser = Guid.TryParse(s.UserId, out _)
                                 && Guid.TryParse(nextUserId, out _)
                                 && string.Equals(s.UserId!.Trim(), nextUserId!.Trim(), StringComparison.OrdinalIgnoreCase);
                return s with
                {
                    UserId = nextUserId,
                    DeviceId = string.IsNullOrWhiteSpace(deviceId) ? s.DeviceId : deviceId.Trim(),
                    AuthToken = null,
                    RecoveryCode = normalizedCode ?? (isSameUser ? s.RecoveryCode : null),
                    RecoveryCodeIssuedAt = isSameUser ? s.RecoveryCodeIssuedAt : null,
                    LastSyncCursor = null,
                    HasCompletedBrowserHandoff = true,
                    HasDismissedMigrationBanner = true
                };
            });
            PersistVaultFromSettings(updated);
        }
    }

    public void StartFreshOnThisDevice() => ResetLocalDeviceSession();

    public void ResetLocalDeviceSession()
    {
        lock (_settingsLock)
        {
            var currentSettings = _db.LoadSettings();
            _db.ResetLocalData(preserveSettings: false);
            Interlocked.Increment(ref _sessionGeneration);
            var resetSettings = new LocalSettings(
                BaseUrl: currentSettings.BaseUrl,
                AuthToken: null,
                UserId: null,
                DeviceId: Guid.NewGuid().ToString("D"),
                DeviceName: currentSettings.DeviceName,
                Locale: currentSettings.Locale,
                ThemeMode: currentSettings.ThemeMode,
                DisplayName: "",
                Handle: "",
                AvatarPreset: "cinema_keeper",
                Bio: "",
                RecoveryCode: null,
                RecoveryCodeIssuedAt: null,
                LastSyncCursor: null,
                LastSyncedAt: null,
                WatchReminderEnabled: currentSettings.WatchReminderEnabled,
                RevisitReminderEnabled: currentSettings.RevisitReminderEnabled,
                MinimizeToTray: currentSettings.MinimizeToTray,
                GlobalHotkeyEnabled: currentSettings.GlobalHotkeyEnabled,
                HasCompletedBrowserHandoff: false,
                HasDismissedMigrationBanner: true,
                HasSeenIntroThisSession: currentSettings.HasSeenIntroThisSession,
                HasAutoAttemptedUpgradeHandoff: true,
                ClientId: Guid.NewGuid().ToString("D")
            );
            _db.SaveSettings(resetSettings);
            _db.SetAppSetting(LocalResetSuppressedKey, "1");
            _vault.DeleteLocalDeviceCredential();
            Interlocked.Increment(ref _sessionGeneration);
            RefreshApiConfiguration(resetSettings);
            ClearCachedRecommendations();
        }
    }

    public void MergeCalendarPulledLogs(IReadOnlyList<WatchLog> logs) => _db.MergeCalendarPulledLogs(logs);
    public IReadOnlySet<string> GetActiveLogOutboxIds() => _db.GetActiveLogOutboxIds();
    public IReadOnlyList<string> GetDismissedRecallIds(string userId, string weekStart) => _db.GetDismissedRecallIds(userId, weekStart);
    public void AddDismissedRecallId(string userId, string weekStart, string logId) => _db.AddDismissedRecallId(userId, weekStart, logId);
    public void EnqueueCalendarAnalyticsEvent(CalendarAnalyticsEventRecord evt) => _db.EnqueueCalendarAnalyticsEvent(evt);
    public IReadOnlyList<CalendarAnalyticsEventRecord> GetPendingCalendarAnalyticsEvents() => _db.GetPendingCalendarAnalyticsEvents();
    public void DeleteCalendarAnalyticsEvent(string eventId) => _db.DeleteCalendarAnalyticsEvent(eventId);
    public void IncrementCalendarAnalyticsRetry(string eventId) => _db.IncrementCalendarAnalyticsRetry(eventId);
    public void PruneOldCalendarAnalyticsEvents(DateTimeOffset cutoffUtc) => _db.PruneOldCalendarAnalyticsEvents(cutoffUtc);

    public bool ShouldShowSingleDeviceRecoveryHint()
    {
        if (IsRevokedReconnectPending) return false;
        var s = _db.LoadSettings();
        var effectiveDeviceId = ResolveEffectiveDeviceId(s);
        if (!Guid.TryParse(s.UserId, out _)
            || string.IsNullOrWhiteSpace(effectiveDeviceId))
        {
            return false;
        }

        var userId = s.UserId!.Trim();
        var dismissedKey = SingleDeviceRecoveryHintDismissedKey(userId);
        if (string.Equals(_db.GetAppSetting(dismissedKey), "1", StringComparison.Ordinal))
        {
            return false;
        }

        var rawCount = _db.GetAppSetting(ConnectedDeviceCountKey(userId));
        if (!int.TryParse(rawCount, NumberStyles.Integer, CultureInfo.InvariantCulture, out var deviceCount))
        {
            return false;
        }

        if (deviceCount >= 2)
        {
            _db.SetAppSetting(dismissedKey, "1");
            return false;
        }

        if (deviceCount != 1)
        {
            return false;
        }

        return _db.GetAllLogs().Any(l => string.Equals(l.SyncState, "synced", StringComparison.OrdinalIgnoreCase));
    }

    private sealed record VerifiedSessionCodeResult(
        RecoveryCodeActionResult ActionResult,
        string? SessionUserId,
        string? SessionDeviceId
    );

    private static bool MatchesSessionIdentity(LocalSettings settings, string? expectedUserId, string? expectedDeviceId)
    {
        if (!Guid.TryParse(expectedUserId, out _) || string.IsNullOrWhiteSpace(expectedDeviceId))
        {
            return false;
        }

        var currentDeviceId = ResolveEffectiveDeviceId(settings);
        return Guid.TryParse(settings.UserId, out _)
               && !string.IsNullOrWhiteSpace(currentDeviceId)
               && string.Equals(settings.UserId!.Trim(), expectedUserId!.Trim(), StringComparison.OrdinalIgnoreCase)
               && string.Equals(currentDeviceId.Trim(), expectedDeviceId!.Trim(), StringComparison.OrdinalIgnoreCase);
    }

    private bool IsSameActiveSession(string? expectedUserId, string? expectedDeviceId)
    {
        lock (_settingsLock)
        {
            if (IsRevokedReconnectPending)
            {
                return false;
            }
            return MatchesSessionIdentity(_db.LoadSettings(), expectedUserId, expectedDeviceId);
        }
    }

    private bool TryMarkDeviceRevokedForSession(string expectedUserId, string expectedDeviceId)
    {
        lock (_settingsLock)
        {
            var current = _db.LoadSettings();
            if (!MatchesSessionIdentity(current, expectedUserId, expectedDeviceId))
            {
                return false;
            }

            if (!IsRevokedReconnectPending)
            {
                MarkDeviceRevoked(expectedUserId.Trim(), expectedDeviceId.Trim());
            }
            return true;
        }
    }

    private bool TryPersistRecoveryCodeForSession(
        string expectedUserId,
        string expectedDeviceId,
        string verifiedCode,
        string? issuedAt,
        out LocalSettings updatedSettings)
    {
        lock (_settingsLock)
        {
            var current = _db.LoadSettings();
            if (IsRevokedReconnectPending || !MatchesSessionIdentity(current, expectedUserId, expectedDeviceId))
            {
                updatedSettings = current;
                return false;
            }

            var nextIssuedAt = !string.IsNullOrWhiteSpace(issuedAt) ? issuedAt : current.RecoveryCodeIssuedAt;
            if (!string.Equals(current.RecoveryCode, verifiedCode, StringComparison.Ordinal)
                || !string.Equals(current.RecoveryCodeIssuedAt, nextIssuedAt, StringComparison.Ordinal))
            {
                updatedSettings = current with
                {
                    RecoveryCode = verifiedCode,
                    RecoveryCodeIssuedAt = nextIssuedAt
                };
                _db.SaveSettings(updatedSettings);
                RefreshApiConfiguration(updatedSettings);
            }
            else
            {
                updatedSettings = current;
            }

            PersistVaultFromSettings(updatedSettings);
            return true;
        }
    }

    private bool TryMarkSingleDeviceRecoveryHintHandledForSession(string expectedUserId, string expectedDeviceId)
    {
        lock (_settingsLock)
        {
            var current = _db.LoadSettings();
            if (IsRevokedReconnectPending || !MatchesSessionIdentity(current, expectedUserId, expectedDeviceId))
            {
                return false;
            }

            _db.SetAppSetting(SingleDeviceRecoveryHintDismissedKey(expectedUserId.Trim()), "1");
            return true;
        }
    }

    private bool TrySnapshotSettingsForSession(
        string? expectedUserId,
        string? expectedDeviceId,
        string verifiedCode,
        out LocalSettings snapshot)
    {
        lock (_settingsLock)
        {
            var current = _db.LoadSettings();
            if (IsRevokedReconnectPending || !MatchesSessionIdentity(current, expectedUserId, expectedDeviceId))
            {
                snapshot = current;
                return false;
            }

            snapshot = current with { RecoveryCode = verifiedCode };
            return true;
        }
    }

    public void MarkSingleDeviceRecoveryHintHandled()
    {
        lock (_settingsLock)
        {
            var s = _db.LoadSettings();
            if (!Guid.TryParse(s.UserId, out _)) return;
            _db.SetAppSetting(SingleDeviceRecoveryHintDismissedKey(s.UserId!.Trim()), "1");
        }
    }

    public async Task<RecoveryCodeActionResult> EnsureRecoveryCodeAsync(CancellationToken ct = default)
    {
        var verified = await EnsureRecoveryCodeCoreAsync(ct).ConfigureAwait(false);
        return verified.ActionResult;
    }

    private async Task<VerifiedSessionCodeResult> EnsureRecoveryCodeCoreAsync(CancellationToken ct = default)
    {
        var s = _db.LoadSettings();
        var strings = OttlineStrings.ForLocale(s.Locale);

        if (IsRevokedReconnectPending)
        {
            return new VerifiedSessionCodeResult(
                new RecoveryCodeActionResult(false, null, strings.ToastReconnectBeforeRecoveryCode),
                null,
                null);
        }

        var effectiveDeviceId = ResolveEffectiveDeviceId(s);
        var isConnected = Guid.TryParse(s.UserId, out _) && !string.IsNullOrWhiteSpace(effectiveDeviceId);

        if (isConnected)
        {
            var requestedUserId = s.UserId!.Trim();
            var requestedDeviceId = effectiveDeviceId!.Trim();

            var cachedCode = RecoveryCodeValidator.NormalizeUsableCode(s.RecoveryCode);
            if (cachedCode != null)
            {
                if (!TryPersistRecoveryCodeForSession(requestedUserId, requestedDeviceId, cachedCode, null, out _))
                {
                    var latestStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
                    return new VerifiedSessionCodeResult(
                        new RecoveryCodeActionResult(false, null, latestStrings.ToastConnectionCodeLoadFailed),
                        null,
                        null);
                }

                return new VerifiedSessionCodeResult(
                    new RecoveryCodeActionResult(true, cachedCode, strings.ToastConnectionCodeReady),
                    requestedUserId,
                    requestedDeviceId);
            }

            RefreshApiConfiguration(s);
            var (profile, statusCode, _) = await _api.FetchProfileWithStatusAsync(ct).ConfigureAwait(false);
            var currentStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
            if (statusCode == HttpStatusCode.Unauthorized)
            {
                if (TryMarkDeviceRevokedForSession(requestedUserId, requestedDeviceId))
                {
                    return new VerifiedSessionCodeResult(
                        new RecoveryCodeActionResult(false, null, currentStrings.ToastReconnectBeforeRecoveryCode),
                        null,
                        null);
                }

                return new VerifiedSessionCodeResult(
                    new RecoveryCodeActionResult(false, null, currentStrings.ToastConnectionCodeLoadFailed),
                    null,
                    null);
            }

            if (!string.IsNullOrWhiteSpace(profile?.UserId)
                && !string.Equals(profile.UserId.Trim(), requestedUserId, StringComparison.OrdinalIgnoreCase))
            {
                return new VerifiedSessionCodeResult(
                    new RecoveryCodeActionResult(false, null, currentStrings.ToastConnectionCodeLoadFailed),
                    null,
                    null);
            }

            var fetchedCode = RecoveryCodeValidator.NormalizeUsableCode(profile?.RecoveryCode);
            if (fetchedCode == null)
            {
                return new VerifiedSessionCodeResult(
                    new RecoveryCodeActionResult(false, null, currentStrings.ToastConnectionCodeLoadFailed),
                    null,
                    null);
            }

            if (!TryPersistRecoveryCodeForSession(
                    requestedUserId,
                    requestedDeviceId,
                    fetchedCode,
                    profile!.RecoveryCodeIssuedAt,
                    out _))
            {
                var latestStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
                return new VerifiedSessionCodeResult(
                    new RecoveryCodeActionResult(false, null, latestStrings.ToastConnectionCodeLoadFailed),
                    null,
                    null);
            }

            return new VerifiedSessionCodeResult(
                new RecoveryCodeActionResult(true, fetchedCode, currentStrings.ToastConnectionCodeReady),
                requestedUserId,
                requestedDeviceId);
        }

        await EnsureRegisteredAsync(ct).ConfigureAwait(false);
        if (IsVaultReadDeferred)
        {
            var deferredStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
            return new VerifiedSessionCodeResult(
                new RecoveryCodeActionResult(false, null, deferredStrings.ToastVaultVerifying),
                null,
                null);
        }

        s = _db.LoadSettings();
        strings = OttlineStrings.ForLocale(s.Locale);
        effectiveDeviceId = ResolveEffectiveDeviceId(s);
        if (IsRevokedReconnectPending
            || !Guid.TryParse(s.UserId, out _)
            || string.IsNullOrWhiteSpace(effectiveDeviceId))
        {
            return new VerifiedSessionCodeResult(
                new RecoveryCodeActionResult(false, null, strings.ToastConnectionCodeLoadFailed),
                null,
                null);
        }

        var regUserId = s.UserId!.Trim();
        var regDeviceId = effectiveDeviceId!.Trim();
        var registeredCode = RecoveryCodeValidator.NormalizeUsableCode(s.RecoveryCode);
        if (registeredCode == null)
        {
            RefreshApiConfiguration(s);
            var (profile, statusCode, _) = await _api.FetchProfileWithStatusAsync(ct).ConfigureAwait(false);
            var currentStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
            if (statusCode == HttpStatusCode.Unauthorized)
            {
                if (TryMarkDeviceRevokedForSession(regUserId, regDeviceId))
                {
                    return new VerifiedSessionCodeResult(
                        new RecoveryCodeActionResult(false, null, currentStrings.ToastReconnectBeforeRecoveryCode),
                        null,
                        null);
                }

                return new VerifiedSessionCodeResult(
                    new RecoveryCodeActionResult(false, null, currentStrings.ToastConnectionCodeLoadFailed),
                    null,
                    null);
            }

            if (!string.IsNullOrWhiteSpace(profile?.UserId)
                && !string.Equals(profile.UserId.Trim(), regUserId, StringComparison.OrdinalIgnoreCase))
            {
                return new VerifiedSessionCodeResult(
                    new RecoveryCodeActionResult(false, null, currentStrings.ToastConnectionCodeLoadFailed),
                    null,
                    null);
            }

            registeredCode = RecoveryCodeValidator.NormalizeUsableCode(profile?.RecoveryCode);
            if (registeredCode == null)
            {
                return new VerifiedSessionCodeResult(
                    new RecoveryCodeActionResult(false, null, currentStrings.ToastConnectionCodeLoadFailed),
                    null,
                    null);
            }

            if (!TryPersistRecoveryCodeForSession(
                    regUserId,
                    regDeviceId,
                    registeredCode,
                    profile!.RecoveryCodeIssuedAt,
                    out _))
            {
                var latestStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
                return new VerifiedSessionCodeResult(
                    new RecoveryCodeActionResult(false, null, latestStrings.ToastConnectionCodeLoadFailed),
                    null,
                    null);
            }

            return new VerifiedSessionCodeResult(
                new RecoveryCodeActionResult(true, registeredCode, currentStrings.ToastConnectionCodeReady),
                regUserId,
                regDeviceId);
        }

        if (!TryPersistRecoveryCodeForSession(regUserId, regDeviceId, registeredCode, null, out _))
        {
            var latestStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
            return new VerifiedSessionCodeResult(
                new RecoveryCodeActionResult(false, null, latestStrings.ToastConnectionCodeLoadFailed),
                null,
                null);
        }

        return new VerifiedSessionCodeResult(
            new RecoveryCodeActionResult(true, registeredCode, strings.ToastConnectionCodeReady),
            regUserId,
            regDeviceId);
    }

    public Task<RecoveryCodeActionResult> CopyRecoveryCodeAsync(
        Action<string> setClipboardText,
        CancellationToken ct = default) =>
        CopyRecoveryCodeAsync(
            text =>
            {
                setClipboardText(text);
                return Task.CompletedTask;
            },
            ct);

    public async Task<RecoveryCodeActionResult> CopyRecoveryCodeAsync(
        Func<string, Task> setClipboardTextAsync,
        CancellationToken ct = default)
    {
        var verified = await EnsureRecoveryCodeCoreAsync(ct);
        if (!verified.ActionResult.Success
            || string.IsNullOrWhiteSpace(verified.ActionResult.Code)
            || string.IsNullOrWhiteSpace(verified.SessionUserId)
            || string.IsNullOrWhiteSpace(verified.SessionDeviceId))
        {
            return verified.ActionResult;
        }

        if (!IsSameActiveSession(verified.SessionUserId, verified.SessionDeviceId))
        {
            var staleStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
            return new RecoveryCodeActionResult(false, null, staleStrings.ToastConnectionCodeLoadFailed);
        }

        var locale = _db.LoadSettings().Locale;
        var (copied, copyToast) = await OttlineActionFeedback.TryCopyConnectionCodeAsync(
            verified.ActionResult.Code!,
            setClipboardTextAsync,
            locale);
        if (copied)
        {
            if (!TryMarkSingleDeviceRecoveryHintHandledForSession(verified.SessionUserId, verified.SessionDeviceId))
            {
                var staleStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
                return new RecoveryCodeActionResult(false, null, staleStrings.ToastConnectionCodeLoadFailed);
            }
        }
        return new RecoveryCodeActionResult(copied, copied ? verified.ActionResult.Code : null, copyToast);
    }

    public Task<RecoveryCodeActionResult> ExportRecoveryCardAsync(
        Func<string?> promptOutputPath,
        Action<LocalSettings, string> exportPng,
        CancellationToken ct = default) =>
        ExportRecoveryCardAsync(
            () => Task.FromResult(promptOutputPath()),
            (settings, path) =>
            {
                exportPng(settings, path);
                return Task.CompletedTask;
            },
            ct);

    public async Task<RecoveryCodeActionResult> ExportRecoveryCardAsync(
        Func<Task<string?>> promptOutputPathAsync,
        Func<LocalSettings, string, Task> exportPngAsync,
        CancellationToken ct = default)
    {
        var verified = await EnsureRecoveryCodeCoreAsync(ct);
        if (!verified.ActionResult.Success
            || string.IsNullOrWhiteSpace(verified.ActionResult.Code)
            || string.IsNullOrWhiteSpace(verified.SessionUserId)
            || string.IsNullOrWhiteSpace(verified.SessionDeviceId))
        {
            return verified.ActionResult;
        }

        if (!IsSameActiveSession(verified.SessionUserId, verified.SessionDeviceId))
        {
            var staleStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
            return new RecoveryCodeActionResult(false, null, staleStrings.ToastConnectionCodeLoadFailed);
        }

        var targetPath = await promptOutputPathAsync();
        if (string.IsNullOrWhiteSpace(targetPath))
        {
            return new RecoveryCodeActionResult(false, verified.ActionResult.Code, null, DialogCancelled: true);
        }

        if (!TrySnapshotSettingsForSession(
                verified.SessionUserId,
                verified.SessionDeviceId,
                verified.ActionResult.Code!,
                out var verifiedSettings))
        {
            var staleStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
            return new RecoveryCodeActionResult(false, null, staleStrings.ToastConnectionCodeLoadFailed);
        }

        var (saved, saveToast) = await OttlineActionFeedback.TrySaveRecoveryCardAsync(
            targetPath,
            path => exportPngAsync(verifiedSettings, path),
            verifiedSettings.Locale
        );
        if (saved)
        {
            if (!TryMarkSingleDeviceRecoveryHintHandledForSession(verified.SessionUserId, verified.SessionDeviceId))
            {
                var staleStrings = OttlineStrings.ForLocale(_db.LoadSettings().Locale);
                return new RecoveryCodeActionResult(false, null, staleStrings.ToastConnectionCodeLoadFailed);
            }
        }
        return new RecoveryCodeActionResult(saved, saved ? verified.ActionResult.Code : null, saveToast);
    }

    public async Task<IReadOnlyList<LinkedDevice>> RefreshLinkedDevicesAsync(CancellationToken ct = default)
    {
        var s = _db.LoadSettings();
        var effectiveDeviceId = ResolveEffectiveDeviceId(s);
        if (IsRevokedReconnectPending
            || !Guid.TryParse(s.UserId, out _)
            || string.IsNullOrWhiteSpace(effectiveDeviceId))
        {
            return Array.Empty<LinkedDevice>();
        }

        var requestedUserId = s.UserId!.Trim();
        var requestedDeviceId = effectiveDeviceId.Trim();
        RefreshApiConfiguration(s);
        var (devices, statusCode, _) = await _api.FetchLinkedDevicesWithStatusAsync(ct).ConfigureAwait(false);
        if (statusCode == HttpStatusCode.Unauthorized)
        {
            TryMarkDeviceRevokedForSession(requestedUserId, requestedDeviceId);
            return Array.Empty<LinkedDevice>();
        }

        if (statusCode == HttpStatusCode.OK
            && devices.Count > 0
            && IsSameActiveSession(requestedUserId, requestedDeviceId))
        {
            RecordConnectedDeviceCount(requestedUserId, devices.Count);
        }

        return devices;
    }

    private void RecordConnectedDeviceCount(string userId, int count)
    {
        if (!Guid.TryParse(userId, out _) || count <= 0) return;
        _db.SetAppSetting(ConnectedDeviceCountKey(userId), count.ToString(CultureInfo.InvariantCulture));
        if (count >= 2)
        {
            _db.SetAppSetting(SingleDeviceRecoveryHintDismissedKey(userId), "1");
        }
    }

    public async Task<ServerAccountDeleteResult> DeleteServerAccountAsync(CancellationToken ct = default)
    {
        if (IsRevokedReconnectPending)
        {
            return new ServerAccountDeleteResult(
                ServerAccountDeleteOutcome.HttpError,
                401,
                "Device reconnection required before deleting server account"
            );
        }

        var currentSettings = _db.LoadSettings();
        RefreshApiConfiguration(currentSettings);

        var effectiveDeviceId = ResolveEffectiveDeviceId(currentSettings);

        if (!Guid.TryParse(currentSettings.UserId, out _) || string.IsNullOrWhiteSpace(effectiveDeviceId))
        {
            return new ServerAccountDeleteResult(ServerAccountDeleteOutcome.NotConnected);
        }

        var result = await _api.DeleteServerAccountAsync(ct).ConfigureAwait(false);
        if (!result.IsSuccess)
        {
            // Preserve both local SQLite and device-local vault on any server/network failure.
            return result;
        }

        lock (_settingsLock)
        {
            var vaultRec = _vault.ReadLocalDeviceCredential();
            if (vaultRec == null
                || string.Equals(vaultRec.UserId, currentSettings.UserId, StringComparison.OrdinalIgnoreCase))
            {
                _vault.DeleteLocalDeviceCredential();
            }

            _db.ResetLocalData(preserveSettings: false);
            Interlocked.Increment(ref _sessionGeneration);
            var resetSettings = new LocalSettings(
                BaseUrl: currentSettings.BaseUrl,
                AuthToken: null,
                UserId: null,
                DeviceId: Guid.NewGuid().ToString("D"),
                DeviceName: currentSettings.DeviceName,
                Locale: currentSettings.Locale,
                ThemeMode: currentSettings.ThemeMode,
                DisplayName: "",
                Handle: "",
                AvatarPreset: "cinema_keeper",
                Bio: "",
                RecoveryCode: null,
                RecoveryCodeIssuedAt: null,
                LastSyncCursor: null,
                LastSyncedAt: null,
                WatchReminderEnabled: currentSettings.WatchReminderEnabled,
                RevisitReminderEnabled: currentSettings.RevisitReminderEnabled,
                MinimizeToTray: currentSettings.MinimizeToTray,
                GlobalHotkeyEnabled: currentSettings.GlobalHotkeyEnabled,
                HasCompletedBrowserHandoff: false,
                HasDismissedMigrationBanner: false,
                HasSeenIntroThisSession: currentSettings.HasSeenIntroThisSession,
                HasAutoAttemptedUpgradeHandoff: currentSettings.HasAutoAttemptedUpgradeHandoff,
                ClientId: Guid.NewGuid().ToString("D")
            );
            _db.SaveSettings(resetSettings);
            _db.SetAppSetting(LocalResetSuppressedKey, "1");
            RefreshApiConfiguration(resetSettings);
            ClearCachedRecommendations();
        }
        return result;
    }

    private static string RecommendationScopeKey(string userId, string language) =>
        $"{userId.Trim().ToLowerInvariant()}:{OttlineDatabase.NormalizeRecommendationLanguage(language)}";

    private static (string? UserId, string? DeviceId, string Language) ResolveRecommendationScope(LocalSettings settings)
    {
        var effectiveDeviceId = Guid.TryParse(settings.DeviceId, out _)
            ? settings.DeviceId.Trim()
            : (Guid.TryParse(settings.AuthToken, out _) ? settings.AuthToken!.Trim() : null);
        var userId = Guid.TryParse(settings.UserId, out _) ? settings.UserId!.Trim() : null;
        var language = OttlineDatabase.NormalizeRecommendationLanguage(settings.Locale);
        return (userId, effectiveDeviceId, language);
    }

    public RecommendationStateSnapshot? GetCachedRecommendationState(string? localeOverride = null)
    {
        var settings = _db.LoadSettings();
        var (userId, _, lang) = ResolveRecommendationScope(settings);
        if (string.IsNullOrWhiteSpace(userId)) return null;
        var effectiveLang = string.IsNullOrWhiteSpace(localeOverride)
            ? lang
            : OttlineDatabase.NormalizeRecommendationLanguage(localeOverride);
        var scopeKey = RecommendationScopeKey(userId, effectiveLang);
        lock (_recFlightLock)
        {
            return _recommendationStateCache.TryGetValue(scopeKey, out var cached) ? cached : null;
        }
    }

    public PendingRecommendationAttempt? GetPendingRecommendationAttempt(string? localeOverride = null)
    {
        var settings = _db.LoadSettings();
        var (userId, _, lang) = ResolveRecommendationScope(settings);
        if (string.IsNullOrWhiteSpace(userId)) return null;
        var effectiveLang = string.IsNullOrWhiteSpace(localeOverride)
            ? lang
            : OttlineDatabase.NormalizeRecommendationLanguage(localeOverride);
        return _db.GetPendingRecommendationAttempt(userId, effectiveLang);
    }

    public void ClearCachedRecommendations()
    {
        lock (_recFlightLock)
        {
            _recommendationStateCache.Clear();
            _recommendationAutoAttemptedDates.Clear();
        }
    }

    public void RemoveRecommendationItemFromCache(RecommendationItem item)
    {
        var settings = _db.LoadSettings();
        var (userId, _, lang) = ResolveRecommendationScope(settings);
        if (string.IsNullOrWhiteSpace(userId)) return;
        var scopeKey = RecommendationScopeKey(userId, lang);
        lock (_recFlightLock)
        {
            if (_recommendationStateCache.TryGetValue(scopeKey, out var cached))
            {
                var remaining = cached.Items
                    .Where(x => !string.Equals(x.Title.Id, item.Title.Id, StringComparison.OrdinalIgnoreCase)
                                && !string.Equals(x.Title.Title, item.Title.Title, StringComparison.OrdinalIgnoreCase))
                    .ToList();
                _recommendationStateCache[scopeKey] = cached with { Items = remaining };
            }
        }
    }

    public Task<RecommendationLoadResult> LoadRecommendationsAsync(
        bool allowAutoGenerate = true,
        CancellationToken ct = default)
    {
        return RunCoalescedRecommendationTaskAsync(
            (userId, lang, scopeKey, innerCt) => LoadRecommendationsCoreAsync(userId, lang, scopeKey, allowAutoGenerate, innerCt),
            ct
        );
    }

    public Task<RecommendationLoadResult> GenerateRecommendationsAsync(CancellationToken ct = default)
    {
        return RunCoalescedRecommendationTaskAsync(
            (userId, lang, scopeKey, innerCt) => GenerateRecommendationsCoreAsync(userId, lang, scopeKey, innerCt),
            ct
        );
    }

    private Task<RecommendationLoadResult> RunCoalescedRecommendationTaskAsync(
        Func<string, string, string, CancellationToken, Task<RecommendationLoadResult>> operation,
        CancellationToken ct)
    {
        var settings = _db.LoadSettings();
        RefreshApiConfiguration(settings);
        var (userId, deviceId, lang) = ResolveRecommendationScope(settings);
        if (string.IsNullOrWhiteSpace(userId) || string.IsNullOrWhiteSpace(deviceId))
        {
            return Task.FromResult(new RecommendationLoadResult(
                State: null,
                ErrorKind: RecommendationErrorKind.NotConnected
            ));
        }

        var scopeKey = RecommendationScopeKey(userId, lang);
        Task<RecommendationLoadResult> task;
        lock (_recFlightLock)
        {
            if (_inFlightRecommendationTasks.TryGetValue(scopeKey, out var existing) && !existing.IsCompleted)
            {
                task = existing;
            }
            else
            {
                task = ExecuteAndCleanAsync(scopeKey, () => operation(userId, lang, scopeKey, ct));
                _inFlightRecommendationTasks[scopeKey] = task;
            }
        }

        return ct.CanBeCanceled ? task.WaitAsync(ct) : task;
    }

    private async Task<RecommendationLoadResult> ExecuteAndCleanAsync(
        string scopeKey,
        Func<Task<RecommendationLoadResult>> runner)
    {
        try
        {
            return await runner().ConfigureAwait(false);
        }
        finally
        {
            lock (_recFlightLock)
            {
                if (_inFlightRecommendationTasks.TryGetValue(scopeKey, out var current) && current.IsCompleted)
                {
                    _inFlightRecommendationTasks.Remove(scopeKey);
                }
            }
        }
    }

    private RecommendationStateSnapshot? ReadCachedState(string scopeKey)
    {
        lock (_recFlightLock)
        {
            return _recommendationStateCache.TryGetValue(scopeKey, out var cached) ? cached : null;
        }
    }

    private void SaveCachedState(string scopeKey, RecommendationStateSnapshot state)
    {
        lock (_recFlightLock)
        {
            _recommendationStateCache[scopeKey] = state;
        }
    }

    private static bool IsConfirmedCompleted(
        RecommendationStateSnapshot state,
        PendingRecommendationAttempt pending)
    {
        if (!state.HasBatch) return false;
        if (string.IsNullOrWhiteSpace(state.GenerationId)) return false;
        if (string.Equals(state.GenerationId, pending.RequestId, StringComparison.OrdinalIgnoreCase))
        {
            return true;
        }

        // Concurrent same-language 202 completion: generationId changed in THIS language from our baseline.
        // Crucially, another language completing only increments quota.used while leaving this language's
        // generationId equal to BaselineGenerationId (or null), so it will NEVER satisfy this check.
        return !string.Equals(state.GenerationId, pending.BaselineGenerationId, StringComparison.OrdinalIgnoreCase);
    }

    private async Task<RecommendationStateSnapshot> EnrichStatePostersIfNeededAsync(
        RecommendationStateSnapshot state,
        CancellationToken ct)
    {
        if (!EnableRecommendationPosterEnrichment || state.Items.Count == 0)
        {
            return state;
        }

        var enriched = await _api.EnrichMissingRecommendationPostersAsync(state.Items, ct).ConfigureAwait(false);
        return state with { Items = enriched };
    }

    private async Task<(bool Settled, RecommendationStateSnapshot State, bool NetworkFailed)> PollRecommendationStateUntilSettledAsync(
        string scopeKey,
        RecommendationStateSnapshot initial,
        CancellationToken ct)
    {
        var current = initial;
        var consecutiveFailures = 0;

        for (var attempt = 0; current.Generating && attempt < RecommendationMaxPollAttempts; attempt++)
        {
            if (RecommendationPollInterval > TimeSpan.Zero)
            {
                await Task.Delay(RecommendationPollInterval, ct).ConfigureAwait(false);
            }

            var pollRes = await _api.FetchRecommendationStateAsync(ct).ConfigureAwait(false);
            if (pollRes.IsSuccess && pollRes.State != null)
            {
                consecutiveFailures = 0;
                current = pollRes.State;
                SaveCachedState(scopeKey, current);
            }
            else
            {
                consecutiveFailures++;
                if (consecutiveFailures >= RecommendationMaxConsecutivePollFailures)
                {
                    return (false, current, true);
                }
            }
        }

        return (!current.Generating, current, false);
    }

    private async Task<RecommendationLoadResult> LoadRecommendationsCoreAsync(
        string userId,
        string language,
        string scopeKey,
        bool allowAutoGenerate,
        CancellationToken ct)
    {
        var fallback = ReadCachedState(scopeKey);
        var stateRes = await _api.FetchRecommendationStateAsync(ct).ConfigureAwait(false);
        if (!stateRes.IsSuccess || stateRes.State == null)
        {
            var pendingOnErr = _db.GetPendingRecommendationAttempt(userId, language);
            return new RecommendationLoadResult(
                State: fallback,
                ErrorKind: RecommendationErrorKind.LoadFailed,
                UsedExistingFallback: fallback != null,
                PendingRequestId: pendingOnErr?.RequestId,
                ErrorMessage: stateRes.ErrorMessage
            );
        }

        var current = await EnrichStatePostersIfNeededAsync(stateRes.State, ct).ConfigureAwait(false);
        SaveCachedState(scopeKey, current);
        var pending = _db.GetPendingRecommendationAttempt(userId, language);

        if (current.Generating)
        {
            MarkAutoAttempted(scopeKey, current.Quota.Date);
            var (settled, polledState, networkFailed) = await PollRecommendationStateUntilSettledAsync(scopeKey, current, ct).ConfigureAwait(false);
            polledState = await EnrichStatePostersIfNeededAsync(polledState, ct).ConfigureAwait(false);
            SaveCachedState(scopeKey, polledState);

            if (!settled)
            {
                return new RecommendationLoadResult(
                    State: polledState,
                    ErrorKind: networkFailed ? RecommendationErrorKind.GenerateFailed : RecommendationErrorKind.StillGenerating,
                    UsedExistingFallback: polledState.Items.Count > 0,
                    PendingRequestId: pending?.RequestId
                );
            }

            if (pending != null)
            {
                if (IsConfirmedCompleted(polledState, pending))
                {
                    _db.SetPendingRecommendationAttempt(userId, language, null);
                    return new RecommendationLoadResult(polledState, RecommendationErrorKind.None, GeneratedNewBatch: true);
                }

                if (polledState.Quota.Remaining <= 0)
                {
                    _db.SetPendingRecommendationAttempt(userId, language, null);
                    return new RecommendationLoadResult(
                        polledState,
                        RecommendationErrorKind.LimitReached,
                        UsedExistingFallback: polledState.Items.Count > 0
                    );
                }

                return new RecommendationLoadResult(
                    polledState,
                    RecommendationErrorKind.GenerateFailed,
                    UsedExistingFallback: polledState.Items.Count > 0,
                    PendingRequestId: pending.RequestId
                );
            }

            if (polledState.HasBatch)
            {
                return new RecommendationLoadResult(polledState, RecommendationErrorKind.None);
            }

            if (polledState.Quota.Remaining <= 0)
            {
                return new RecommendationLoadResult(
                    polledState,
                    RecommendationErrorKind.LimitReached,
                    UsedExistingFallback: polledState.Items.Count > 0
                );
            }

            return new RecommendationLoadResult(
                polledState,
                RecommendationErrorKind.GenerateFailed,
                UsedExistingFallback: polledState.Items.Count > 0
            );
        }

        if (pending != null)
        {
            if (IsConfirmedCompleted(current, pending))
            {
                _db.SetPendingRecommendationAttempt(userId, language, null);
                return new RecommendationLoadResult(current, RecommendationErrorKind.None, GeneratedNewBatch: true);
            }

            if (!current.Eligible)
            {
                _db.SetPendingRecommendationAttempt(userId, language, null);
                return new RecommendationLoadResult(current, RecommendationErrorKind.None);
            }

            if (current.Quota.Remaining <= 0)
            {
                _db.SetPendingRecommendationAttempt(userId, language, null);
                return new RecommendationLoadResult(
                    current,
                    RecommendationErrorKind.LimitReached,
                    UsedExistingFallback: current.Items.Count > 0
                );
            }

            return new RecommendationLoadResult(
                current,
                RecommendationErrorKind.GenerateFailed,
                UsedExistingFallback: current.Items.Count > 0,
                PendingRequestId: pending.RequestId
            );
        }

        if (allowAutoGenerate
            && current.Eligible
            && !current.HasBatch
            && current.Quota.Remaining > 0
            && !HasAutoAttempted(scopeKey, current.Quota.Date))
        {
            MarkAutoAttempted(scopeKey, current.Quota.Date);
            return await ExecuteGenerateAttemptAsync(userId, language, scopeKey, current, existingPending: null, ct).ConfigureAwait(false);
        }

        return new RecommendationLoadResult(
            current,
            current.Eligible && !current.HasBatch && current.Quota.Remaining <= 0
                ? RecommendationErrorKind.LimitReached
                : RecommendationErrorKind.None
        );
    }

    private async Task<RecommendationLoadResult> GenerateRecommendationsCoreAsync(
        string userId,
        string language,
        string scopeKey,
        CancellationToken ct)
    {
        var current = ReadCachedState(scopeKey);
        var pending = _db.GetPendingRecommendationAttempt(userId, language);

        // Always consult /state first when recovering a pending attempt or when we have no cached snapshot yet.
        if (pending != null || current == null)
        {
            var stateRes = await _api.FetchRecommendationStateAsync(ct).ConfigureAwait(false);
            if (stateRes.IsSuccess && stateRes.State != null)
            {
                current = await EnrichStatePostersIfNeededAsync(stateRes.State, ct).ConfigureAwait(false);
                SaveCachedState(scopeKey, current);

                if (current.Generating)
                {
                    var (settled, polledState, networkFailed) = await PollRecommendationStateUntilSettledAsync(scopeKey, current, ct).ConfigureAwait(false);
                    polledState = await EnrichStatePostersIfNeededAsync(polledState, ct).ConfigureAwait(false);
                    SaveCachedState(scopeKey, polledState);
                    current = polledState;

                    if (!settled)
                    {
                        return new RecommendationLoadResult(
                            polledState,
                            networkFailed ? RecommendationErrorKind.GenerateFailed : RecommendationErrorKind.StillGenerating,
                            UsedExistingFallback: polledState.Items.Count > 0,
                            PendingRequestId: pending?.RequestId
                        );
                    }

                    if (pending != null && IsConfirmedCompleted(polledState, pending))
                    {
                        _db.SetPendingRecommendationAttempt(userId, language, null);
                        return new RecommendationLoadResult(polledState, RecommendationErrorKind.None, GeneratedNewBatch: true);
                    }

                    if (pending == null && polledState.HasBatch)
                    {
                        return new RecommendationLoadResult(polledState, RecommendationErrorKind.None);
                    }
                }
                else if (pending != null && IsConfirmedCompleted(current, pending))
                {
                    _db.SetPendingRecommendationAttempt(userId, language, null);
                    return new RecommendationLoadResult(current, RecommendationErrorKind.None, GeneratedNewBatch: true);
                }

                if (!current.Eligible)
                {
                    if (pending != null) _db.SetPendingRecommendationAttempt(userId, language, null);
                    return new RecommendationLoadResult(current, RecommendationErrorKind.None);
                }

                if (current.Quota.Remaining <= 0)
                {
                    if (pending != null) _db.SetPendingRecommendationAttempt(userId, language, null);
                    return new RecommendationLoadResult(
                        current,
                        RecommendationErrorKind.LimitReached,
                        UsedExistingFallback: current.Items.Count > 0
                    );
                }
            }
            else if (pending == null)
            {
                return new RecommendationLoadResult(
                    State: current,
                    ErrorKind: RecommendationErrorKind.LoadFailed,
                    UsedExistingFallback: current != null && current.Items.Count > 0,
                    ErrorMessage: stateRes.ErrorMessage
                );
            }
        }

        if (current != null && !current.Eligible)
        {
            if (pending != null) _db.SetPendingRecommendationAttempt(userId, language, null);
            return new RecommendationLoadResult(current, RecommendationErrorKind.None);
        }

        if (current != null && current.Quota.Remaining <= 0 && pending == null)
        {
            return new RecommendationLoadResult(
                current,
                RecommendationErrorKind.LimitReached,
                UsedExistingFallback: current.Items.Count > 0
            );
        }

        return await ExecuteGenerateAttemptAsync(userId, language, scopeKey, current, pending, ct).ConfigureAwait(false);
    }

    private async Task<RecommendationLoadResult> ExecuteGenerateAttemptAsync(
        string userId,
        string language,
        string scopeKey,
        RecommendationStateSnapshot? fallbackState,
        PendingRecommendationAttempt? existingPending,
        CancellationToken ct)
    {
        var pending = existingPending ?? new PendingRecommendationAttempt(
            RequestId: Guid.NewGuid().ToString("D"),
            BaselineGenerationId: fallbackState?.GenerationId,
            CreatedAt: DateTimeOffset.UtcNow.ToString("O", CultureInfo.InvariantCulture)
        );

        _db.SetPendingRecommendationAttempt(userId, language, pending);

        var genRes = await _api.GenerateRecommendationsAsync(pending.RequestId, ct).ConfigureAwait(false);

        if (genRes.StatusCode == 429)
        {
            var limitState = genRes.State != null
                ? await EnrichStatePostersIfNeededAsync(genRes.State, ct).ConfigureAwait(false)
                : fallbackState;
            if (limitState != null) SaveCachedState(scopeKey, limitState);
            _db.SetPendingRecommendationAttempt(userId, language, null);
            return new RecommendationLoadResult(
                State: limitState,
                ErrorKind: RecommendationErrorKind.LimitReached,
                UsedExistingFallback: limitState != null && limitState.Items.Count > 0,
                ErrorMessage: genRes.ErrorMessage
            );
        }

        if (genRes.IsSuccess && genRes.State != null)
        {
            var state = await EnrichStatePostersIfNeededAsync(genRes.State, ct).ConfigureAwait(false);
            SaveCachedState(scopeKey, state);

            if (genRes.StatusCode == 202 || state.Generating)
            {
                var (settled, polledState, networkFailed) = await PollRecommendationStateUntilSettledAsync(scopeKey, state, ct).ConfigureAwait(false);
                polledState = await EnrichStatePostersIfNeededAsync(polledState, ct).ConfigureAwait(false);
                SaveCachedState(scopeKey, polledState);

                if (!settled)
                {
                    return new RecommendationLoadResult(
                        State: polledState,
                        ErrorKind: networkFailed ? RecommendationErrorKind.GenerateFailed : RecommendationErrorKind.StillGenerating,
                        UsedExistingFallback: polledState.Items.Count > 0,
                        PendingRequestId: pending.RequestId
                    );
                }

                state = polledState;
            }

            if (!state.Eligible)
            {
                _db.SetPendingRecommendationAttempt(userId, language, null);
                return new RecommendationLoadResult(state, RecommendationErrorKind.None);
            }

            if (IsConfirmedCompleted(state, pending))
            {
                _db.SetPendingRecommendationAttempt(userId, language, null);
                return new RecommendationLoadResult(state, RecommendationErrorKind.None, GeneratedNewBatch: true);
            }

            if (state.Quota.Remaining <= 0)
            {
                _db.SetPendingRecommendationAttempt(userId, language, null);
                return new RecommendationLoadResult(
                    state,
                    RecommendationErrorKind.LimitReached,
                    UsedExistingFallback: state.Items.Count > 0
                );
            }

            // Concurrent generation belonged to another language or did not produce a new batch for THIS language.
            return new RecommendationLoadResult(
                State: state,
                ErrorKind: RecommendationErrorKind.GenerateFailed,
                UsedExistingFallback: state.Items.Count > 0,
                PendingRequestId: pending.RequestId
            );
        }

        // Timeout, dropped connection, or 5xx on /generate: immediately attempt /state recovery + polling.
        var recoveryRes = await _api.FetchRecommendationStateAsync(ct).ConfigureAwait(false);
        if (recoveryRes.IsSuccess && recoveryRes.State != null)
        {
            var recovered = await EnrichStatePostersIfNeededAsync(recoveryRes.State, ct).ConfigureAwait(false);
            SaveCachedState(scopeKey, recovered);

            if (recovered.Generating)
            {
                var (settled, polledState, networkFailed) = await PollRecommendationStateUntilSettledAsync(scopeKey, recovered, ct).ConfigureAwait(false);
                polledState = await EnrichStatePostersIfNeededAsync(polledState, ct).ConfigureAwait(false);
                SaveCachedState(scopeKey, polledState);

                if (!settled)
                {
                    return new RecommendationLoadResult(
                        State: polledState,
                        ErrorKind: networkFailed ? RecommendationErrorKind.GenerateFailed : RecommendationErrorKind.StillGenerating,
                        UsedExistingFallback: polledState.Items.Count > 0,
                        PendingRequestId: pending.RequestId
                    );
                }

                recovered = polledState;
            }

            if (IsConfirmedCompleted(recovered, pending))
            {
                _db.SetPendingRecommendationAttempt(userId, language, null);
                return new RecommendationLoadResult(recovered, RecommendationErrorKind.None, GeneratedNewBatch: true);
            }

            if (recovered.Quota.Remaining <= 0)
            {
                _db.SetPendingRecommendationAttempt(userId, language, null);
                return new RecommendationLoadResult(
                    recovered,
                    RecommendationErrorKind.LimitReached,
                    UsedExistingFallback: recovered.Items.Count > 0
                );
            }

            return new RecommendationLoadResult(
                State: recovered,
                ErrorKind: RecommendationErrorKind.GenerateFailed,
                UsedExistingFallback: recovered.Items.Count > 0,
                PendingRequestId: pending.RequestId,
                ErrorMessage: genRes.ErrorMessage
            );
        }

        // Neither /generate nor /state succeeded: preserve existing fallback items AND persisted pending requestId for retry.
        return new RecommendationLoadResult(
            State: fallbackState,
            ErrorKind: RecommendationErrorKind.GenerateFailed,
            UsedExistingFallback: fallbackState != null && fallbackState.Items.Count > 0,
            PendingRequestId: pending.RequestId,
            ErrorMessage: genRes.ErrorMessage ?? recoveryRes.ErrorMessage
        );
    }

    private bool HasAutoAttempted(string scopeKey, string quotaDate)
    {
        if (string.IsNullOrWhiteSpace(quotaDate)) return false;
        lock (_recFlightLock)
        {
            return _recommendationAutoAttemptedDates.Contains($"{scopeKey}:{quotaDate}");
        }
    }

    private void MarkAutoAttempted(string scopeKey, string quotaDate)
    {
        if (string.IsNullOrWhiteSpace(quotaDate)) return;
        lock (_recFlightLock)
        {
            _recommendationAutoAttemptedDates.Add($"{scopeKey}:{quotaDate}");
        }
    }

    public async Task EnsureRegisteredAsync(CancellationToken ct = default)
    {
        if (IsRevokedReconnectPending)
        {
            return;
        }

        var vaultOutcome = TryResolveVaultBeforeAuth();
        var s = _db.LoadSettings();
        RefreshApiConfiguration(s);

        if (vaultOutcome == DeviceVaultReadOutcome.ReadFailed)
        {
            // Never register a new anonymous account or overwrite an existing vault credential
            // when Windows Credential Manager is temporarily unreadable.
            return;
        }

        if (!string.IsNullOrWhiteSpace(s.UserId) && Guid.TryParse(s.DeviceId, out _))
        {
            PersistVaultFromSettings(s);
            return;
        }

        var initialDeviceId = s.DeviceId;
        var registered = await _api.RegisterDeviceAsync(ct).ConfigureAwait(false);
        if (registered.HasValue)
        {
            var regUserId = registered.Value.UserId.Trim();
            var regDeviceId = registered.Value.DeviceId.Trim();
            var regCode = RecoveryCodeValidator.NormalizeUsableCode(registered.Value.Code);
            LocalSettings updated;
            lock (_settingsLock)
            {
                var current = _db.LoadSettings();
                if (IsRevokedReconnectPending
                    || Guid.TryParse(current.UserId, out _)
                    || !string.Equals(current.DeviceId, initialDeviceId, StringComparison.OrdinalIgnoreCase))
                {
                    return;
                }

                _db.SetAppSetting(LocalResetSuppressedKey, null);
                _db.SetAppSetting(VaultReadDeferredKey, null);
                updated = current with
                {
                    UserId = regUserId,
                    DeviceId = regDeviceId,
                    AuthToken = null,
                    RecoveryCode = regCode,
                    RecoveryCodeIssuedAt = registered.Value.IssuedAt
                };
                _db.SaveSettings(updated);
                RefreshApiConfiguration(updated);
            }

            var profile = await _api.FetchProfileAsync(ct).ConfigureAwait(false);
            lock (_settingsLock)
            {
                var current = _db.LoadSettings();
                if (IsRevokedReconnectPending || !MatchesSessionIdentity(current, regUserId, regDeviceId))
                {
                    return;
                }

                if (profile != null
                    && (string.IsNullOrWhiteSpace(profile.UserId)
                        || string.Equals(profile.UserId.Trim(), regUserId, StringComparison.OrdinalIgnoreCase)))
                {
                    var profileCode = RecoveryCodeValidator.NormalizeUsableCode(profile.RecoveryCode);
                    updated = current with
                    {
                        DisplayName = ProfileDisplayName.NormalizeCustomName(profile.DisplayName) ?? ProfileDisplayName.NormalizeForStorage(current.DisplayName),
                        AvatarPreset = !string.IsNullOrWhiteSpace(profile.AvatarPreset) ? profile.AvatarPreset : current.AvatarPreset,
                        RecoveryCode = profileCode ?? current.RecoveryCode,
                        RecoveryCodeIssuedAt = !string.IsNullOrWhiteSpace(profile.RecoveryCodeIssuedAt)
                            ? profile.RecoveryCodeIssuedAt
                            : current.RecoveryCodeIssuedAt
                    };
                    _db.SaveSettings(updated);
                    RefreshApiConfiguration(updated);
                }
                else
                {
                    updated = current;
                }

                PersistVaultFromSettings(updated);
            }
        }
    }

    public IReadOnlyList<WatchLog> GetAllLogs() => _db.GetAllLogs();

    public WatchLog? GetLogByTitleId(string titleId) => _db.GetLogByTitleId(titleId);

    public WatchLog? FindExistingLogForTitle(TitleSummary title)
    {
        var resolvedTitle = ResolveCanonicalLocalTitle(title);
        return _db.GetLogByTitleId(resolvedTitle.Id);
    }

    public IReadOnlyList<WatchLogHistoryEntry> GetHistoryForTitle(string titleId) =>
        _db.GetHistoryForTitle(titleId);

    public int GetPendingOutboxCount() => _db.GetPendingOutbox().Count;

    public async Task<IReadOnlyList<TitleSummary>> SearchTitlesAsync(
        string query,
        ContentFilter filter = ContentFilter.ALL,
        CancellationToken ct = default)
    {
        RefreshApiConfiguration();
        var clean = query?.Trim() ?? string.Empty;
        if (string.IsNullOrWhiteSpace(clean))
        {
            return await _api.FetchTitleSuggestionsAsync(filter, 6, ct).ConfigureAwait(false);
        }

        var merged = new List<TitleSummary>();
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        try
        {
            var remote = await _api.SearchTitlesAsync(clean, filter, ct).ConfigureAwait(false);
            foreach (var item in remote)
            {
                _db.UpsertTitle(item);
                if (seen.Add(item.Id))
                {
                    merged.Add(item);
                }
            }
        }
        catch
        {
            // Offline or timeout: fall back to local DB logged titles
        }

        foreach (var local in _db.SearchLocalTitles(clean, filter, 20))
        {
            if (seen.Add(local.Id))
            {
                merged.Add(local);
            }
        }

        return merged;
    }

    private static TitleSummary MergeTitleMetadata(TitleSummary existing, TitleSummary incoming)
    {
        var existingProvider = SyncIdNormalizer.NormalizeServerProvider(existing.Provider);
        var incomingProvider = SyncIdNormalizer.NormalizeServerProvider(incoming.Provider);
        var keepExistingExternal = SyncIdNormalizer.IsExternalProvider(existingProvider) && !SyncIdNormalizer.IsExternalProvider(incomingProvider);

        return existing with
        {
            Provider = keepExistingExternal ? existing.Provider : (string.IsNullOrWhiteSpace(incoming.Provider) ? existing.Provider : incoming.Provider),
            ProviderId = keepExistingExternal ? existing.ProviderId : (string.IsNullOrWhiteSpace(incoming.ProviderId) ? existing.ProviderId : incoming.ProviderId),
            Title = string.IsNullOrWhiteSpace(incoming.Title) ? existing.Title : incoming.Title,
            OriginalTitle = incoming.OriginalTitle ?? existing.OriginalTitle,
            Year = incoming.Year ?? existing.Year,
            PosterUrl = incoming.PosterUrl ?? existing.PosterUrl,
            Overview = incoming.Overview ?? existing.Overview,
            Genres = incoming.SafeGenres.Count > 0 ? incoming.SafeGenres : existing.SafeGenres,
            RuntimeMinutes = incoming.RuntimeMinutes ?? existing.RuntimeMinutes,
            Authors = incoming.SafeAuthors.Count > 0 ? incoming.SafeAuthors : existing.SafeAuthors,
            Publisher = incoming.Publisher ?? existing.Publisher,
            Isbn10 = incoming.Isbn10 ?? existing.Isbn10,
            Isbn13 = incoming.Isbn13 ?? existing.Isbn13,
            Pubdate = incoming.Pubdate ?? existing.Pubdate,
            PageCount = incoming.PageCount ?? existing.PageCount,
            KdcCode = incoming.KdcCode ?? existing.KdcCode,
            SeasonCount = incoming.SeasonCount ?? existing.SeasonCount,
            EpisodeCount = incoming.EpisodeCount ?? existing.EpisodeCount
        };
    }

    private TitleSummary ResolveCanonicalLocalTitle(TitleSummary incoming)
    {
        var matches = _db.FindMatchingTitles(incoming);
        if (matches.Count == 0)
        {
            return incoming;
        }

        TitleSummary? preferred = null;
        foreach (var candidate in matches)
        {
            var logs = _db.GetLogsByTitleId(candidate.Id);
            if (logs.Any(l => string.Equals(l.SyncState, "synced", StringComparison.OrdinalIgnoreCase)))
            {
                preferred = candidate;
                break;
            }
        }
        preferred ??= matches.FirstOrDefault(m => _db.GetLogsByTitleId(m.Id).Count > 0);
        preferred ??= matches.FirstOrDefault(m => string.Equals(m.Id, incoming.Id, StringComparison.OrdinalIgnoreCase));
        preferred ??= matches[0];

        return MergeTitleMetadata(preferred, incoming);
    }

    private static string SerializeLogOutboxPayload(WatchLog saved, SyncLogFeelingIntent intent) =>
        JsonSerializer.Serialize(new
        {
            logId = saved.Id,
            titleId = saved.TitleId,
            title = saved.Title,
            status = saved.Status.ToWire(),
            rating = saved.Rating,
            reaction = saved.Reaction,
            feelingIntent = intent.Kind switch
            {
                SyncFeelingIntentKind.Clear => "clear",
                SyncFeelingIntentKind.Set => "set",
                _ => "unchanged"
            },
            clearRating = intent.Kind == SyncFeelingIntentKind.Clear,
            ott = saved.Ott,
            place = saved.Place,
            occasion = saved.Occasion,
            seasonNumber = saved.SeasonNumber,
            episodeNumber = saved.EpisodeNumber,
            note = saved.Note,
            spoiler = saved.Spoiler,
            occurredAt = saved.OccurredAt,
            watchedOn = saved.WatchedOn,
            updatedAt = saved.UpdatedAt,
            revision = saved.Revision,
            origin = saved.Origin.ToWire()
        });

    private static string SerializeRecoveryUpsertOutboxPayload(WatchLog saved) =>
        SerializeLogOutboxPayload(
            saved,
            RecordFeelings.IsValidRating(saved.Rating)
                ? SyncLogFeelingIntent.Set(saved.Rating!.Value)
                : SyncLogFeelingIntent.Unchanged);

    public WatchLog SaveLogLocalFirst(
        TitleSummary title,
        LogStatus status,
        RecordFeeling? feeling,
        string watchedOnDate,
        string? ott = null,
        string? place = null,
        string? occasion = null,
        int? seasonNumber = null,
        int? episodeNumber = null,
        string? note = null,
        bool? spoiler = false,
        bool shareToTogether = false,
        LogOrigin origin = LogOrigin.LOG,
        FeelingUpdateMode feelingUpdateMode = FeelingUpdateMode.Auto)
    {
        var hadActiveLogsBefore = _db.GetAllLogs().Count > 0;
        var resolvedTitle = ResolveCanonicalLocalTitle(title);
        var existing = _db.GetLogByTitleId(resolvedTitle.Id);
        var (rating, reaction) = RecordFeelings.ToPayloadValues(feeling);
        var normalizedDate = RecordDate.IsValidDateInput(watchedOnDate) ? watchedOnDate.Trim() : RecordDate.TodayDate();
        var occurredAt = RecordDate.ToNoonUtcIso(normalizedDate);
        var nowIso = DateTimeOffset.UtcNow.ToString("O", CultureInfo.InvariantCulture);

        var draft = new WatchLog(
            Id: existing?.Id ?? Guid.NewGuid().ToString("D"),
            TitleId: resolvedTitle.Id,
            Title: resolvedTitle,
            Status: status,
            Rating: rating,
            Reaction: reaction,
            Ott: string.IsNullOrWhiteSpace(ott) ? null : ott.Trim(),
            Place: OttlinePresets.ToPlaceWire(place),
            Occasion: OttlinePresets.ToOccasionWire(occasion),
            SeasonNumber: seasonNumber,
            EpisodeNumber: episodeNumber,
            Note: string.IsNullOrWhiteSpace(note) ? null : note.Trim(),
            Spoiler: spoiler.GetValueOrDefault(),
            OccurredAt: occurredAt,
            WatchedOn: normalizedDate,
            CreatedAt: existing?.CreatedAt ?? nowIso,
            UpdatedAt: nowIso,
            Revision: existing != null ? existing.Revision + 1 : 1,
            Origin: origin,
            SyncState: "pending"
        );

        var outboxType = existing == null ? "UPSERT_LOG" : "UPDATE_LOG";
        (string Type, Func<WatchLog, string> PayloadSerializer)? discussionOutbox = null;
        if (shareToTogether && !string.IsNullOrWhiteSpace(draft.Note))
        {
            discussionOutbox = (
                "CREATE_DISCUSSION",
                s => JsonSerializer.Serialize(new
                {
                    titleId = s.TitleId,
                    title = s.Title,
                    body = s.Note,
                    spoiler = s.Spoiler
                })
            );
        }

        var saved = _db.SaveLogAndOutboxAtomic(
            draft,
            recordHistory: true,
            outboxType: outboxType,
            requestedFeeling: feeling,
            feelingUpdateMode: feelingUpdateMode,
            payloadSerializer: SerializeLogOutboxPayload,
            extraOutbox: discussionOutbox,
            preserveExistingSpoiler: !spoiler.HasValue
        );

        if (existing == null)
        {
            var eventProps = new Dictionary<string, object?>
            {
                ["contentType"] = saved.Title.Type.ToWire(),
                ["titleType"] = saved.Title.Type.ToWire(),
                ["status"] = saved.Status.ToWire(),
                ["hasNote"] = !string.IsNullOrWhiteSpace(saved.Note),
                ["hasPlace"] = !string.IsNullOrWhiteSpace(saved.Place),
                ["hasOccasion"] = !string.IsNullOrWhiteSpace(saved.Occasion),
                ["origin"] = saved.Origin.ToWire()
            };
            if (!hadActiveLogsBefore)
            {
                _ = _api.TrackAnalyticsEventAsync("first_log_create", eventProps);
            }
            _ = _api.TrackAnalyticsEventAsync("log_create", eventProps);
        }

        return saved;
    }

    public WatchLog ApplyDiscussionReactionLocalFirst(
        DiscussionPost post,
        DiscussionReactionType reactionType,
        bool enqueueRemoteReaction = true)
    {
        var resolvedTitle = ResolveCanonicalLocalTitle(post.Title);
        var existing = _db.GetLogByTitleId(resolvedTitle.Id);
        var mappedStatus = reactionType.ToLogStatus();
        // Preserve DONE status if user already finished the title
        if (existing?.Status == LogStatus.DONE && mappedStatus != LogStatus.DONE)
        {
            mappedStatus = LogStatus.DONE;
        }

        var existingFeeling = existing != null
            ? RecordFeelings.ResolveRecordFeeling(existing.Rating, existing.Reaction)
            : null;

        var saved = SaveLogLocalFirst(
            title: resolvedTitle,
            status: mappedStatus,
            feeling: existingFeeling,
            watchedOnDate: existing?.WatchedOn ?? RecordDate.TodayDate(),
            ott: existing?.Ott,
            place: existing?.Place,
            occasion: existing?.Occasion,
            seasonNumber: existing?.SeasonNumber,
            episodeNumber: existing?.EpisodeNumber,
            note: existing?.Note,
            spoiler: existing?.Spoiler ?? false,
            shareToTogether: false,
            origin: existing?.Origin ?? LogOrigin.REACTION,
            feelingUpdateMode: FeelingUpdateMode.PreserveExisting
        );

        if (enqueueRemoteReaction)
        {
            EnqueueOfflineDiscussionReaction(post.Id, reactionType);
        }

        return saved;
    }

    public void EnqueueOfflineDiscussionReaction(string discussionId, DiscussionReactionType reactionType)
    {
        if (string.IsNullOrWhiteSpace(discussionId)) return;
        var reactionPayload = JsonSerializer.Serialize(new
        {
            discussionId = discussionId.Trim(),
            type = reactionType.ToString(),
            reactionType = reactionType.ToString()
        });
        _db.EnqueueOutbox("TOGGLE_REACTION", discussionId.Trim(), reactionPayload);
    }

    private static string SyncPushV2RecoveryKey(string userId) =>
        $"sync_push_v2_recovery_done:{userId.Trim().ToLowerInvariant()}";

    private static string SyncForceFullPullKey(string userId) =>
        $"sync_force_full_pull:{userId.Trim().ToLowerInvariant()}";

    private static string SyncRecoveryTieConflictsKey(string userId) =>
        $"sync_recovery_tie_conflicts:{userId.Trim().ToLowerInvariant()}";

    private string BuildTieConflictAuditJson(string userId, string logId, string timestampIso, string? localNote, string? serverNote)
    {
        var key = SyncRecoveryTieConflictsKey(userId);
        List<Dictionary<string, string?>> entries;
        var existingRaw = _db.GetAppSetting(key);
        if (!string.IsNullOrWhiteSpace(existingRaw))
        {
            try
            {
                entries = JsonSerializer.Deserialize<List<Dictionary<string, string?>>>(existingRaw) ?? new();
            }
            catch
            {
                entries = new();
            }
        }
        else
        {
            entries = new();
        }

        entries.Add(new Dictionary<string, string?>
        {
            ["logId"] = logId,
            ["timestamp"] = timestampIso,
            ["localNote"] = localNote,
            ["serverNote"] = serverNote,
            ["recordedAt"] = DateTimeOffset.UtcNow.ToString("O", CultureInfo.InvariantCulture)
        });
        return JsonSerializer.Serialize(entries);
    }

    private WatchLog EnsureValidSyncUuidsForLog(WatchLog log)
    {
        var currentTitleId = log.TitleId;
        var currentLogId = log.Id;

        if (!SyncIdNormalizer.IsValidUuid(currentTitleId))
        {
            var newTitleUuid = SyncIdNormalizer.EnsureUuid(currentTitleId);
            _db.RemapTitleId(currentTitleId, newTitleUuid);
            currentTitleId = newTitleUuid;
        }

        if (!SyncIdNormalizer.IsValidUuid(currentLogId))
        {
            var newLogUuid = SyncIdNormalizer.EnsureUuid(currentLogId);
            _db.RemapLogId(currentLogId, newLogUuid, markSynced: false);
            currentLogId = newLogUuid;
        }

        return _db.GetLog(currentLogId) ?? log with
        {
            Id = currentLogId,
            TitleId = currentTitleId,
            Title = log.Title with { Id = currentTitleId }
        };
    }

    private static WatchLog? FindMatchingServerLog(WatchLog local, IReadOnlyList<WatchLog> serverLogs)
    {
        var byLogId = serverLogs.FirstOrDefault(s => SyncIdNormalizer.IsSameLogIdentity(local.Id, s.Id));
        if (byLogId != null) return byLogId;

        var byTitleId = serverLogs.FirstOrDefault(s => string.Equals(s.TitleId, local.TitleId, StringComparison.OrdinalIgnoreCase));
        if (byTitleId != null) return byTitleId;

        return serverLogs.FirstOrDefault(s => SyncIdNormalizer.AreTitlesEquivalent(local.Title, s.Title));
    }

    private static SyncDeletedLog? FindMatchingServerDeletedLog(WatchLog local, IReadOnlyList<SyncDeletedLog> deletedLogs)
    {
        // Strictly prove same log identity (exact ID/UUID match or legacy non-UUID -> deterministic UUID v5).
        // Never match by TitleId alone so a deleted record can never clobber a separate record on the same title.
        return deletedLogs.FirstOrDefault(d => SyncIdNormalizer.IsSameLogIdentity(local.Id, d.Id));
    }

    private static bool IsStaleRecordConfirmedInFullPull(WatchLog staleLog, SyncPullResult fullPull)
    {
        if (FindMatchingServerLog(staleLog, fullPull.UpsertedLogs) != null)
        {
            return true;
        }

        return fullPull.SafeDeletedLogs.Any(d =>
            SyncIdNormalizer.IsSameLogIdentity(staleLog.Id, d.Id));
    }

    private void ReenqueueOrphanedUnsyncedLogs()
    {
        var activeLogs = _db.GetAllLogs();
        foreach (var log in activeLogs)
        {
            if (string.Equals(log.SyncState, "synced", StringComparison.OrdinalIgnoreCase)) continue;
            if (_db.HasPendingLogOutbox(log.Id)) continue;

            var targetTitleId = SyncIdNormalizer.IsValidUuid(log.TitleId) ? null : SyncIdNormalizer.EnsureUuid(log.TitleId);
            var targetLogId = SyncIdNormalizer.IsValidUuid(log.Id) ? null : SyncIdNormalizer.EnsureUuid(log.Id);
            _db.CommitRecoveryCandidateAtomic(
                local: log,
                outboxType: "UPSERT_LOG",
                payloadSerializer: SerializeRecoveryUpsertOutboxPayload,
                targetTitleId: targetTitleId,
                targetLogId: targetLogId
            );
        }
    }

    private async Task<(SyncPullResult? FullPull, bool EnqueuedAny)> RunOneTimeSyncPushV2RecoveryIfNeededAsync(
        string userId,
        CancellationToken ct)
    {
        var recoveryKey = SyncPushV2RecoveryKey(userId);
        var recoveryAlreadyDone = !string.IsNullOrWhiteSpace(_db.GetAppSetting(recoveryKey));

        // First-time v2 recovery inspects ALL active local logs without a pending outbox row.
        // If recovery_done was already persisted on an earlier build (e.g. 2.0.2.0) while legacy
        // non-UUID active rows remained stranded behind an advanced LastSyncCursor, perform a full
        // pull for strictly those remaining legacy non-UUID rows until all active logs are canonicalized
        // or reconciled to their server soft-deleted state.
        var localLogs = _db.GetAllLogs();
        var recoveryCandidates = recoveryAlreadyDone
            ? localLogs
                .Where(l => !SyncIdNormalizer.IsValidUuid(l.Id) && !_db.HasPendingLogOutbox(l.Id))
                .ToList()
            : localLogs
                .Where(l => !_db.HasPendingLogOutbox(l.Id))
                .ToList();

        if (recoveryCandidates.Count == 0)
        {
            return (null, false);
        }

        var fullPull = await _api.PullSyncAsync(
            sinceCursor: null,
            ct: ct,
            localTitleResolver: id => _db.GetTitle(id)
        ).ConfigureAwait(false);

        if (!fullPull.HasServerTime)
        {
            return (null, false);
        }

        var enqueuedAny = false;
        foreach (var snapshotLocal in recoveryCandidates)
        {
            // Re-read after awaiting fullPull so a concurrent local edit made while pull was in flight
            // is handled by its own active outbox entry rather than overwritten by stale recovery state.
            var local = _db.GetLog(snapshotLocal.Id);
            if (local == null || _db.HasPendingLogOutbox(local.Id))
            {
                continue;
            }

            var matchedServerByIdentity = fullPull.UpsertedLogs.FirstOrDefault(s =>
                SyncIdNormalizer.IsSameLogIdentity(local.Id, s.Id));
            var matchedDeleted = matchedServerByIdentity == null
                ? FindMatchingServerDeletedLog(local, fullPull.SafeDeletedLogs)
                : null;
            var matchedServer = matchedServerByIdentity
                ?? (matchedDeleted == null ? FindMatchingServerLog(local, fullPull.UpsertedLogs) : null);

            if (matchedServer == null)
            {
                if (matchedDeleted != null)
                {
                    var hasLocalDelUtc = SyncIdNormalizer.TryParseUtc(local.UpdatedAt, out var localDelUtc);
                    var hasServerDelUtc = SyncIdNormalizer.TryResolveServerDeletedEffectiveUtc(matchedDeleted, out var serverDelUtc);
                    var localIsNewerOrTie = hasLocalDelUtc && hasServerDelUtc && localDelUtc >= serverDelUtc;
                    if (!localIsNewerOrTie)
                    {
                        // Server deletion is strictly newer (or timestamps unparseable) for this proven
                        // identical record: preserve history snapshot and let ReconcilePulledChanges
                        // atomically remap + mark the local row soft-deleted.
                        _db.EnsureHistorySnapshot(local);
                        continue;
                    }
                }

                // Mis-marked "synced" (or interrupted recovery, or local edit strictly newer than server
                // deletion) and missing from active server state: atomically normalize UUIDs, preserve
                // history, mark pending, and enqueue outbox while preserving original local UpdatedAt (T2).
                string? targetTitleId;
                TitleSummary? canonicalTitle = null;
                if (matchedDeleted != null &&
                    !string.IsNullOrWhiteSpace(matchedDeleted.TitleId) &&
                    SyncIdNormalizer.IsValidUuid(matchedDeleted.TitleId) &&
                    !string.Equals(local.TitleId, matchedDeleted.TitleId, StringComparison.OrdinalIgnoreCase))
                {
                    targetTitleId = matchedDeleted.TitleId.Trim();
                    var serverDeletedTitle = fullPull.SafeUpsertedTitles.FirstOrDefault(t =>
                        string.Equals(t.Id, targetTitleId, StringComparison.OrdinalIgnoreCase));
                    if (serverDeletedTitle != null)
                    {
                        canonicalTitle = MergeTitleMetadata(serverDeletedTitle, local.Title);
                    }
                }
                else
                {
                    targetTitleId = SyncIdNormalizer.IsValidUuid(local.TitleId) ? null : SyncIdNormalizer.EnsureUuid(local.TitleId);
                }

                var targetLogId = SyncIdNormalizer.IsValidUuid(local.Id) ? null : SyncIdNormalizer.EnsureUuid(local.Id);
                _db.CommitRecoveryCandidateAtomic(
                    local: local,
                    outboxType: "UPSERT_LOG",
                    payloadSerializer: SerializeRecoveryUpsertOutboxPayload,
                    targetTitleId: targetTitleId,
                    canonicalTitle: canonicalTitle,
                    targetLogId: targetLogId
                );
                enqueuedAny = true;
                continue;
            }

            if (!SyncIdNormalizer.HasMeaningfulLogDifference(local, matchedServer))
            {
                if (!string.Equals(local.SyncState, "synced", StringComparison.OrdinalIgnoreCase))
                {
                    _db.MarkLogSynced(local.Id);
                }
                continue;
            }

            var hasLocalUtc = SyncIdNormalizer.TryParseUtc(local.UpdatedAt, out var localUtc);
            var hasServerUtc = SyncIdNormalizer.TryParseUtc(matchedServer.UpdatedAt, out var serverUtc);

            if (hasLocalUtc && hasServerUtc && localUtc >= serverUtc)
            {
                // Strict comparison (no tolerance drop for sub-second newer edits) + exact-timestamp tie handling:
                // atomically remap to canonical server IDs, preserve history (and tie audit), set pending,
                // and enqueue outbox with exact original local UpdatedAt (T2) in a single SQLite transaction.
                var targetTitleId = !string.Equals(local.TitleId, matchedServer.TitleId, StringComparison.OrdinalIgnoreCase)
                    ? matchedServer.TitleId
                    : null;
                var canonicalTitle = targetTitleId != null
                    ? MergeTitleMetadata(matchedServer.Title, local.Title)
                    : null;
                var targetLogId = !string.Equals(local.Id, matchedServer.Id, StringComparison.OrdinalIgnoreCase)
                    ? matchedServer.Id
                    : null;

                var isTie = localUtc == serverUtc;
                var tieAuditKey = isTie ? SyncRecoveryTieConflictsKey(userId) : null;
                var tieAuditJson = isTie
                    ? BuildTieConflictAuditJson(userId, matchedServer.Id, local.UpdatedAt, local.Note, matchedServer.Note)
                    : null;

                // Explicit clears already have an outbox entry and skip recovery.
                // A missing legacy rating alone cannot authorize clearing the server rating.
                var recoveryIntent = SyncLogFeelingIntent.Unchanged;
                if (local.Rating is double rating && RecordFeelings.IsValidRating(rating) &&
                    (matchedServer.Rating is not double current || Math.Abs(rating - current) > 1e-6))
                {
                    recoveryIntent = SyncLogFeelingIntent.Set(rating);
                }

                _db.CommitRecoveryCandidateAtomic(
                    local: local,
                    outboxType: "UPDATE_LOG",
                    payloadSerializer: savedLog => SerializeLogOutboxPayload(savedLog, recoveryIntent),
                    targetTitleId: targetTitleId,
                    canonicalTitle: canonicalTitle,
                    targetLogId: targetLogId,
                    extraHistorySnapshot: isTie ? matchedServer : null,
                    tieAuditKey: tieAuditKey,
                    tieAuditJson: tieAuditJson
                );
                enqueuedAny = true;
            }
            else
            {
                // Server is strictly newer (or timestamps unparseable): preserve local differing copy
                // in revision history before server winner reconciles the active row.
                _db.EnsureHistorySnapshot(local);
            }
        }

        return (fullPull, enqueuedAny);
    }

    private void ReconcilePulledChanges(SyncPullResult pullRes)
    {
        foreach (var serverTitle in pullRes.SafeUpsertedTitles)
        {
            var localMatches = _db.FindMatchingTitles(serverTitle);
            foreach (var localTitle in localMatches)
            {
                if (!string.Equals(localTitle.Id, serverTitle.Id, StringComparison.OrdinalIgnoreCase))
                {
                    _db.RemapTitleId(localTitle.Id, serverTitle.Id, serverTitle);
                }
            }
            _db.UpsertTitle(serverTitle);
        }

        // Apply proven server soft-deletions BEFORE active log upserts so a soft-deleted legacy record
        // is remapped to its canonical UUID and archived out of active queries before any separate
        // newer active log on the same title is reconciled.
        foreach (var deletedLog in pullRes.SafeDeletedLogs)
        {
            var matchedLocals = _db.FindLogsByIdentityIncludingDeleted(deletedLog.Id);
            if (matchedLocals.Count == 0)
            {
                continue;
            }

            // Never clobber a concurrent or subsequent unsynced local edit queued in outbox
            // under either the canonical server UUID or a legacy non-UUID local ID.
            if (_db.HasPendingLogOutbox(deletedLog.Id) ||
                matchedLocals.Any(m => _db.HasPendingLogOutbox(m.Id)))
            {
                continue;
            }

            var hasServerDelUtc = SyncIdNormalizer.TryResolveServerDeletedEffectiveUtc(deletedLog, out var serverDelUtc);

            foreach (var existingLocal in matchedLocals)
            {
                if (existingLocal.DeletedAt == null &&
                    hasServerDelUtc &&
                    SyncIdNormalizer.TryParseUtc(existingLocal.UpdatedAt, out var localUtc) &&
                    localUtc >= serverDelUtc)
                {
                    // Protect a strictly newer (or same-timestamp) active local edit from older tombstones.
                    continue;
                }

                // Atomically re-verify pending outbox & latest UpdatedAt inside SQLite transaction,
                // preserve revision history, remap legacy non-UUID ID to canonical server UUID,
                // and mark soft-deleted without touching any separate log on the same title.
                _db.ApplyServerDeletedLogAtomic(existingLocal, deletedLog);
            }
        }

        foreach (var remoteLog in pullRes.UpsertedLogs)
        {
            var localTitleMatches = _db.FindMatchingTitles(remoteLog.Title);
            foreach (var localTitle in localTitleMatches)
            {
                if (!string.Equals(localTitle.Id, remoteLog.TitleId, StringComparison.OrdinalIgnoreCase))
                {
                    _db.RemapTitleId(localTitle.Id, remoteLog.TitleId, remoteLog.Title);
                }
            }

            var existingById = _db.GetLogIncludingDeleted(remoteLog.Id);
            if (existingById != null && !string.Equals(existingById.TitleId, remoteLog.TitleId, StringComparison.OrdinalIgnoreCase))
            {
                _db.RemapTitleId(existingById.TitleId, remoteLog.TitleId, remoteLog.Title);
            }

            var existingForTitle = _db.GetLogsByTitleId(remoteLog.TitleId);
            var primaryLocal = _db.GetLog(remoteLog.Id) ?? existingForTitle.FirstOrDefault();
            var hasUnsyncedLocal = (primaryLocal != null && _db.HasPendingLogOutbox(primaryLocal.Id))
                                   || _db.HasPendingLogOutbox(remoteLog.Id);

            foreach (var prev in existingForTitle)
            {
                if (!string.Equals(prev.Id, remoteLog.Id, StringComparison.OrdinalIgnoreCase))
                {
                    _db.RemapLogId(prev.Id, remoteLog.Id, markSynced: !hasUnsyncedLocal);
                }
            }

            if (hasUnsyncedLocal)
            {
                // Preserve unsynced local edits under canonical server IDs; next push will send them cleanly.
                _db.UpsertTitle(remoteLog.Title);
                continue;
            }

            _db.DeleteLogsByTitleExcept(remoteLog.TitleId, remoteLog.Id);
            _db.ApplyPulledLog(remoteLog with { SyncState = "synced", DeletedAt = null });
        }
    }

    private async Task<bool> ReplayNonLogOutboxEventsAsync(
        IReadOnlyList<OutboxEvent> discussionEvents,
        IReadOnlyList<OutboxEvent> reactionEvents,
        CancellationToken ct)
    {
        var allSucceeded = true;

        foreach (var evt in discussionEvents)
        {
            try
            {
                using var doc = JsonDocument.Parse(evt.PayloadJson);
                var root = doc.RootElement;
                var body = root.TryGetProperty("body", out var bEl) && bEl.ValueKind == JsonValueKind.String
                    ? bEl.GetString()
                    : null;
                var spoiler = root.TryGetProperty("spoiler", out var sEl) && sEl.ValueKind == JsonValueKind.True;

                var log = _db.GetLog(evt.EntityId);
                var title = log?.Title;
                if (title == null && root.TryGetProperty("titleId", out var tidEl) && tidEl.ValueKind == JsonValueKind.String)
                {
                    var tid = tidEl.GetString();
                    if (!string.IsNullOrWhiteSpace(tid))
                    {
                        title = _db.GetTitle(tid) ?? new TitleSummary(tid);
                    }
                }

                if (title == null || !Guid.TryParse(title.Id, out _) || string.IsNullOrWhiteSpace(body))
                {
                    _db.IncrementOutboxRetry(evt.Id, "Canonical server titleId unavailable for discussion");
                    allSucceeded = false;
                    continue;
                }

                var created = await _api.CreateDiscussionAsync(title, body, spoiler, ct).ConfigureAwait(false);
                if (created != null)
                {
                    _db.DeleteOutboxIfExists(evt.Id);
                }
                else
                {
                    _db.IncrementOutboxRetry(evt.Id, "Failed to create discussion or comment");
                    allSucceeded = false;
                }
            }
            catch (Exception ex)
            {
                _db.IncrementOutboxRetry(evt.Id, ex.Message);
                allSucceeded = false;
            }
        }

        foreach (var evt in reactionEvents)
        {
            try
            {
                using var doc = JsonDocument.Parse(evt.PayloadJson);
                var root = doc.RootElement;
                var discussionId = root.TryGetProperty("discussionId", out var dEl) && dEl.ValueKind == JsonValueKind.String
                    ? dEl.GetString()
                    : evt.EntityId;
                var rawType = root.TryGetProperty("type", out var tEl) && tEl.ValueKind == JsonValueKind.String
                    ? tEl.GetString()
                    : (root.TryGetProperty("reactionType", out var rtEl) && rtEl.ValueKind == JsonValueKind.String
                        ? rtEl.GetString()
                        : null);

                var parsedType = DiscussionReactionTypeExtensions.FromWire(rawType);
                if (string.IsNullOrWhiteSpace(discussionId) || !parsedType.HasValue)
                {
                    _db.DeleteOutboxIfExists(evt.Id);
                    continue;
                }

                var result = await _api.ToggleReactionAsync(discussionId.Trim(), parsedType.Value, ct).ConfigureAwait(false);
                if (result != null)
                {
                    _db.DeleteOutboxIfExists(evt.Id);
                }
                else
                {
                    _db.IncrementOutboxRetry(evt.Id, "Failed to sync discussion reaction");
                    allSucceeded = false;
                }
            }
            catch (Exception ex)
            {
                _db.IncrementOutboxRetry(evt.Id, ex.Message);
                allSucceeded = false;
            }
        }

        return allSucceeded;
    }

    public async Task<(bool Success, string Message)> SyncAllAsync(CancellationToken ct = default)
    {
        await _syncLock.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            RefreshApiConfiguration();
            var settings = GetSettings();
            var isEn = string.Equals(settings.Locale, "en", StringComparison.OrdinalIgnoreCase);

            if (IsRevokedReconnectPending)
            {
                return (false, isEn ? "Device reconnection needed" : "기기 다시 연결 확인 필요");
            }

            var initialPending = _db.GetPendingOutbox();

            if (string.IsNullOrWhiteSpace(settings.UserId) || !Guid.TryParse(ResolveEffectiveDeviceId(settings), out _))
            {
                var vaultOutcome = TryResolveVaultBeforeAuth();
                RefreshApiConfiguration();
                settings = GetSettings();

                if (vaultOutcome == DeviceVaultReadOutcome.ReadFailed)
                {
                    return (false, isEn
                        ? $"Kept on this device (waiting to verify credentials, {initialPending.Count} pending)"
                        : $"오프라인 보관 중 (자격 증명 확인 대기 {initialPending.Count}건)");
                }

                if (vaultOutcome == DeviceVaultReadOutcome.NotFound
                    && initialPending.Count > 0
                    && (string.IsNullOrWhiteSpace(settings.UserId) || !Guid.TryParse(settings.DeviceId, out _)))
                {
                    await EnsureRegisteredAsync(ct).ConfigureAwait(false);
                    RefreshApiConfiguration();
                    settings = GetSettings();
                }
            }

            var effectiveDeviceId = ResolveEffectiveDeviceId(settings);

            if (!Guid.TryParse(settings.UserId, out _) || string.IsNullOrWhiteSpace(effectiveDeviceId))
            {
                if (initialPending.Count > 0)
                {
                    return (false, isEn
                        ? $"Kept on this device ({initialPending.Count} pending)"
                        : $"오프라인 보관 중 (대기 {initialPending.Count}건)");
                }
                return (true, isEn ? "Kept on this device" : "이 기기에 보관 중");
            }

            var userId = settings.UserId!.Trim();
            var forceFullPullKey = SyncForceFullPullKey(userId);
            var reconnectSyncKey = ReconnectSyncPendingKey(userId);
            var persistedForceFullPull = !string.IsNullOrWhiteSpace(_db.GetAppSetting(forceFullPullKey));
            var isReconnectPendingSync = string.Equals(_db.GetAppSetting(reconnectSyncKey), "1", StringComparison.Ordinal);
            var wasEmptyDbAtSyncStart = _db.GetAllLogs().Count == 0;

            SyncPullResult? initialRecoveryPull = null;
            var recoveryEnqueuedAny = false;
            if (!persistedForceFullPull && !isReconnectPendingSync)
            {
                try
                {
                    (initialRecoveryPull, recoveryEnqueuedAny) = await RunOneTimeSyncPushV2RecoveryIfNeededAsync(userId, ct).ConfigureAwait(false);
                }
                catch (OttlineUnauthorizedException)
                {
                    MarkDeviceRevoked(userId, effectiveDeviceId);
                    return (false, isEn ? "Device reconnection needed" : "기기 다시 연결 확인 필요");
                }
                catch
                {
                    return (false, isEn ? "Kept on this device (offline)" : "이 기기에 보관 중 (오프라인)");
                }
            }

            // Self-heal any active pending/failed rows left without an outbox entry (e.g. crash before fix).
            ReenqueueOrphanedUnsyncedLogs();

            var pending = _db.GetPendingOutbox();
            var allLogEvents = pending.Where(e => e.Type is "UPSERT_LOG" or "UPDATE_LOG").ToList();
            var activePushEvents = allLogEvents
                .Where(e => !string.Equals(e.LastError, OttlineDatabase.StalePendingPullMarker, StringComparison.Ordinal))
                .ToList();
            var persistedStaleEvents = allLogEvents
                .Where(e => string.Equals(e.LastError, OttlineDatabase.StalePendingPullMarker, StringComparison.Ordinal))
                .ToList();
            var discussionEvents = pending.Where(e => e.Type == "CREATE_DISCUSSION").ToList();
            var reactionEvents = pending.Where(e => e.Type == "TOGGLE_REACTION").ToList();

            var pushedCount = 0;
            var hadPushFailure = false;
            var stalePendingPullPairs = new List<(OutboxEvent Event, WatchLog Log)>();

            foreach (var staleEvt in persistedStaleEvents)
            {
                var localLog = _db.GetLog(staleEvt.EntityId);
                if (localLog == null)
                {
                    _db.DeleteOutboxIfExists(staleEvt.Id);
                    continue;
                }
                stalePendingPullPairs.Add((staleEvt, localLog));
            }

            if (activePushEvents.Count > 0)
            {
                var pushPairs = new List<(OutboxEvent Event, WatchLog Log, SyncLogFeelingIntent Intent)>();
                var titlesToPush = new List<TitleSummary>();
                var seenLogIds = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

                foreach (var evt in activePushEvents)
                {
                    var localLog = _db.GetLog(evt.EntityId);
                    if (localLog == null)
                    {
                        _db.DeleteOutboxIfExists(evt.Id);
                        continue;
                    }

                    var intent = OttlineDatabase.ParseOutboxFeelingIntent(evt.PayloadJson, localLog);
                    var normalizedLog = EnsureValidSyncUuidsForLog(localLog);
                    if (!seenLogIds.Add(normalizedLog.Id))
                    {
                        // Duplicate stale outbox row for the same log: keep latest only
                        _db.DeleteOutboxIfExists(evt.Id);
                        continue;
                    }

                    pushPairs.Add((evt, normalizedLog, intent));
                    titlesToPush.Add(normalizedLog.Title);
                }

                if (pushPairs.Count > 0)
                {
                    try
                    {
                        var pushRes = await _api.PushSyncAsync(
                            titlesToPush,
                            pushPairs.Select(p => new SyncPushLogChange(p.Log, p.Intent)).ToList(),
                            ct
                        ).ConfigureAwait(false);

                        var acceptedSet = new HashSet<string>(pushRes.AcceptedIds, StringComparer.OrdinalIgnoreCase);
                        var rejectedMap = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
                        foreach (var rej in pushRes.Rejected)
                        {
                            rejectedMap[rej.Id] = rej.Reason;
                        }

                        foreach (var (evt, normalizedLog, _) in pushPairs)
                        {
                            if (acceptedSet.Contains(normalizedLog.Id))
                            {
                                var deleted = _db.DeleteOutboxIfExists(evt.Id);
                                if (deleted > 0 && !_db.HasPendingLogOutbox(normalizedLog.Id))
                                {
                                    _db.MarkLogSynced(normalizedLog.Id);
                                }
                                pushedCount++;
                            }
                            else if (rejectedMap.TryGetValue(normalizedLog.Id, out var reason))
                            {
                                if (string.Equals(reason, "stale", StringComparison.OrdinalIgnoreCase))
                                {
                                    // Preserve stale outbox entry and durable force-full-pull flag until
                                    // the full pull succeeds and positively confirms the server winner.
                                    _db.MarkOutboxStalePendingPull(evt.Id);
                                    _db.SetAppSetting(forceFullPullKey, "1");
                                    stalePendingPullPairs.Add((evt, normalizedLog));
                                }
                                else
                                {
                                    _db.IncrementOutboxRetry(evt.Id, $"Sync rejected: {reason}");
                                    _db.UpdateLogSyncState(normalizedLog.Id, "failed");
                                    hadPushFailure = true;
                                }
                            }
                            else
                            {
                                _db.IncrementOutboxRetry(evt.Id, "Sync push did not acknowledge log ID");
                                _db.UpdateLogSyncState(normalizedLog.Id, "failed");
                                hadPushFailure = true;
                            }
                        }
                    }
                    catch (OttlineUnauthorizedException)
                    {
                        MarkDeviceRevoked(userId, effectiveDeviceId);
                        return (false, isEn ? "Device reconnection needed" : "기기 다시 연결 확인 필요");
                    }
                    catch (Exception ex)
                    {
                        foreach (var (evt, normalizedLog, _) in pushPairs)
                        {
                            _db.IncrementOutboxRetry(evt.Id, ex.Message);
                            _db.UpdateLogSyncState(normalizedLog.Id, "failed");
                        }
                        return (false, isEn
                            ? $"Kept on this device ({pushPairs.Count} pending)"
                            : $"오프라인 보관 중 (대기 {pushPairs.Count}건)");
                    }
                }
            }

            try
            {
                settings = GetSettings();
                var requireFullPull = persistedForceFullPull
                                      || isReconnectPendingSync
                                      || stalePendingPullPairs.Count > 0
                                      || (initialRecoveryPull != null && (activePushEvents.Count > 0 || recoveryEnqueuedAny))
                                      || wasEmptyDbAtSyncStart
                                      || _db.GetAllLogs().Count == 0;

                SyncPullResult pullRes;
                if (initialRecoveryPull != null
                    && initialRecoveryPull.HasServerTime
                    && activePushEvents.Count == 0
                    && !recoveryEnqueuedAny
                    && !requireFullPull)
                {
                    pullRes = initialRecoveryPull;
                }
                else
                {
                    var sinceCursor = requireFullPull ? null : settings.LastSyncCursor;
                    pullRes = await _api.PullSyncAsync(
                        sinceCursor,
                        ct,
                        localTitleResolver: id => _db.GetTitle(id)
                    ).ConfigureAwait(false);
                }

                var hadUnresolvedStale = false;
                foreach (var (staleEvt, staleLog) in stalePendingPullPairs)
                {
                    if (IsStaleRecordConfirmedInFullPull(staleLog, pullRes))
                    {
                        // Only remove the exact stale outbox entry after server state is confirmed.
                        // If the user edited the log again concurrently, staleEvt.Id was already
                        // replaced by a new outbox ID, so DeleteOutboxIfExists returns 0 and
                        // ReconcilePulledChanges protects the newer concurrent edit.
                        _db.EnsureHistorySnapshot(staleLog);
                        _db.DeleteOutboxIfExists(staleEvt.Id);
                    }
                    else
                    {
                        // Server full pull did not return a confirming state for this conflicted record;
                        // keep the stale outbox row and force-full-pull flag intact for next retry.
                        _db.SetAppSetting(forceFullPullKey, "1");
                        hadUnresolvedStale = true;
                    }
                }

                ReconcilePulledChanges(pullRes);

                if (hadUnresolvedStale)
                {
                    var unresolvedCount = _db.GetPendingOutbox().Count;
                    return (false, isEn
                        ? $"Waiting to confirm updated records ({unresolvedCount} pending)"
                        : $"충돌 기록 서버 확인 대기 중 (대기 {unresolvedCount}건)");
                }

                var nonLogOk = await ReplayNonLogOutboxEventsAsync(discussionEvents, reactionEvents, ct).ConfigureAwait(false);
                if (!nonLogOk)
                {
                    hadPushFailure = true;
                }

                AccountProfile? remoteProfile = null;
                var (fetchedProfile, profileStatus, _) = await _api.FetchProfileWithStatusAsync(ct).ConfigureAwait(false);
                if (profileStatus == HttpStatusCode.Unauthorized)
                {
                    if (TryMarkDeviceRevokedForSession(userId, effectiveDeviceId))
                    {
                        return (false, isEn ? "Device reconnection needed" : "기기 다시 연결 확인 필요");
                    }
                    return (false, isEn ? "Session changed" : "세션이 변경되었어요");
                }
                if (fetchedProfile != null
                    && (string.IsNullOrWhiteSpace(fetchedProfile.UserId)
                        || string.Equals(fetchedProfile.UserId.Trim(), userId, StringComparison.OrdinalIgnoreCase)))
                {
                    remoteProfile = fetchedProfile;
                }

                var (linkedDevices, devicesStatus, _) = await _api.FetchLinkedDevicesWithStatusAsync(ct).ConfigureAwait(false);
                if (devicesStatus == HttpStatusCode.Unauthorized)
                {
                    if (TryMarkDeviceRevokedForSession(userId, effectiveDeviceId))
                    {
                        return (false, isEn ? "Device reconnection needed" : "기기 다시 연결 확인 필요");
                    }
                    return (false, isEn ? "Session changed" : "세션이 변경되었어요");
                }
                if (devicesStatus == HttpStatusCode.OK
                    && linkedDevices.Count > 0
                    && IsSameActiveSession(userId, effectiveDeviceId))
                {
                    RecordConnectedDeviceCount(userId, linkedDevices.Count);
                }

                if (!IsSameActiveSession(userId, effectiveDeviceId))
                {
                    return (false, isEn ? "Session changed" : "세션이 변경되었어요");
                }

                var remainingCount = _db.GetPendingOutbox().Count;
                var allEditsSynced = !hadPushFailure && remainingCount == 0;
                var hasValidServerTime = pullRes.HasServerTime
                                         && SyncIdNormalizer.IsValidServerTimestamp(pullRes.ServerCursor);
                var inFullPullRecovery = persistedForceFullPull || isReconnectPendingSync || wasEmptyDbAtSyncStart;
                var nowIso = DateTimeOffset.UtcNow.ToString("O", CultureInfo.InvariantCulture);

                if (inFullPullRecovery)
                {
                    var recoveryCompleted = requireFullPull && allEditsSynced && hasValidServerTime;
                    if (recoveryCompleted)
                    {
                        _db.SetAppSetting(forceFullPullKey, null);
                        _db.SetAppSetting(reconnectSyncKey, null);
                    }
                    else
                    {
                        // Keep full-pull requirement active until ALL pending/rejected edits are accepted
                        // AND a subsequent since=null full pull returns a valid ISO-8601 serverTime.
                        _db.SetAppSetting(forceFullPullKey, "1");
                        if (isReconnectPendingSync)
                        {
                            _db.SetAppSetting(reconnectSyncKey, "1");
                        }
                    }

                    var normalizedProfileCode = RecoveryCodeValidator.NormalizeUsableCode(remoteProfile?.RecoveryCode);
                    lock (_settingsLock)
                    {
                        if (!IsSameActiveSession(userId, effectiveDeviceId))
                        {
                            return (false, isEn ? "Session changed" : "세션이 변경되었어요");
                        }
                        var syncedSettings = UpdateSettings(s => s with
                        {
                            LastSyncCursor = recoveryCompleted ? pullRes.ServerCursor : s.LastSyncCursor,
                            LastSyncedAt = recoveryCompleted ? nowIso : s.LastSyncedAt,
                            DisplayName = ProfileDisplayName.NormalizeCustomName(remoteProfile?.DisplayName)
                                ?? ProfileDisplayName.NormalizeForStorage(s.DisplayName),
                            AvatarPreset = remoteProfile != null && !string.IsNullOrWhiteSpace(remoteProfile.AvatarPreset)
                                ? remoteProfile.AvatarPreset
                                : s.AvatarPreset,
                            RecoveryCode = normalizedProfileCode ?? s.RecoveryCode
                        });
                        PersistVaultFromSettings(syncedSettings);
                    }

                    if (!recoveryCompleted)
                    {
                        if (!allEditsSynced)
                        {
                            return (false, isEn
                                ? $"Some records are waiting to retry ({remainingCount} pending)"
                                : $"일부 기록 재시도 대기 중 (대기 {remainingCount}건)");
                        }
                        return (false, isEn ? "Waiting to confirm sync timestamp" : "동기화 기준 시각 확인 대기 중");
                    }

                    var recoveryKey = SyncPushV2RecoveryKey(userId);
                    if (string.IsNullOrWhiteSpace(_db.GetAppSetting(recoveryKey)))
                    {
                        _db.SetAppSetting(recoveryKey, nowIso);
                    }
                    var totalApplied = pushedCount + pullRes.UpsertedLogs.Count;
                    return (true, isEn
                        ? $"Synced ({totalApplied} updated)"
                        : $"동기화 완료 (반영 {totalApplied}건)");
                }

                if (hasValidServerTime && stalePendingPullPairs.Count > 0)
                {
                    _db.SetAppSetting(forceFullPullKey, null);
                }

                var incrementalProfileCode = RecoveryCodeValidator.NormalizeUsableCode(remoteProfile?.RecoveryCode);
                lock (_settingsLock)
                {
                    if (!IsSameActiveSession(userId, effectiveDeviceId))
                    {
                        return (false, isEn ? "Session changed" : "세션이 변경되었어요");
                    }
                    var incrementalSettings = UpdateSettings(s => s with
                    {
                        LastSyncCursor = hasValidServerTime ? pullRes.ServerCursor : s.LastSyncCursor,
                        LastSyncedAt = hasValidServerTime ? nowIso : s.LastSyncedAt,
                        DisplayName = ProfileDisplayName.NormalizeCustomName(remoteProfile?.DisplayName)
                            ?? ProfileDisplayName.NormalizeForStorage(s.DisplayName),
                        AvatarPreset = remoteProfile != null && !string.IsNullOrWhiteSpace(remoteProfile.AvatarPreset)
                            ? remoteProfile.AvatarPreset
                            : s.AvatarPreset,
                        RecoveryCode = incrementalProfileCode ?? s.RecoveryCode
                    });
                    PersistVaultFromSettings(incrementalSettings);
                }

                if (!hasValidServerTime)
                {
                    return (false, isEn ? "Waiting to confirm sync timestamp" : "동기화 기준 시각 확인 대기 중");
                }

                if (!hadPushFailure)
                {
                    var recoveryKey = SyncPushV2RecoveryKey(userId);
                    if (string.IsNullOrWhiteSpace(_db.GetAppSetting(recoveryKey)))
                    {
                        _db.SetAppSetting(recoveryKey, nowIso);
                    }
                    var totalApplied = pushedCount + pullRes.UpsertedLogs.Count;
                    return (true, isEn
                        ? $"Synced ({totalApplied} updated)"
                        : $"동기화 완료 (반영 {totalApplied}건)");
                }

                return (false, isEn
                    ? $"Some records are waiting to retry ({remainingCount} pending)"
                    : $"일부 기록 재시도 대기 중 (대기 {remainingCount}건)");
            }
            catch (OttlineUnauthorizedException)
            {
                if (TryMarkDeviceRevokedForSession(userId, effectiveDeviceId))
                {
                    return (false, isEn ? "Device reconnection needed" : "기기 다시 연결 확인 필요");
                }
                return (false, isEn ? "Session changed" : "세션이 변경되었어요");
            }
            catch
            {
                if (stalePendingPullPairs.Count > 0 || persistedForceFullPull || isReconnectPendingSync)
                {
                    var pendingNow = _db.GetPendingOutbox().Count;
                    return (false, isEn
                        ? $"Waiting to retry conflicted records ({pendingNow} pending)"
                        : $"충돌 해소 재시도 대기 중 (대기 {pendingNow}건)");
                }
                if (pushedCount > 0 && !hadPushFailure)
                {
                    return (true, isEn
                        ? $"Uploaded ({pushedCount})"
                        : $"업로드 완료 ({pushedCount}건)");
                }
                return (false, isEn ? "Kept on this device (offline)" : "이 기기에 보관 중 (오프라인)");
            }
        }
        finally
        {
            _syncLock.Release();
        }
    }

    public async Task<(bool Success, string Message)> ImportBrowserHandoffAsync(
        ParsedShareIntent handoff,
        CancellationToken ct = default)
    {
        if (!string.IsNullOrWhiteSpace(handoff.HandoffBaseUrl))
        {
            UpdateSettings(s => s with { BaseUrl = handoff.HandoffBaseUrl!.Trim() });
        }

        var currentSettings = GetSettings();
        var isEn = string.Equals(currentSettings.Locale, "en", StringComparison.OrdinalIgnoreCase);

        if (string.Equals(handoff.HandoffStatus, "empty", StringComparison.OrdinalIgnoreCase))
        {
            return (false, isEn
                ? "No previous records were found in that browser. Try your other browser or enter your 8-character connection code."
                : "열린 브라우저에 이전 기록이 없어요. 다른 브라우저로 시도하거나 8자리 연결 코드를 입력해 보세요.");
        }

        if (!string.IsNullOrWhiteSpace(handoff.HandoffUserId) && !string.IsNullOrWhiteSpace(handoff.HandoffDeviceId))
        {
            var cleanUserId = handoff.HandoffUserId!.Trim();
            var cleanDeviceId = handoff.HandoffDeviceId!.Trim();
            var cleanCode = string.IsNullOrWhiteSpace(handoff.HandoffRecoveryCode) ? null : handoff.HandoffRecoveryCode.Trim();
            var cleanNick = string.IsNullOrWhiteSpace(handoff.HandoffNickname) ? null : handoff.HandoffNickname.Trim();
            var cleanPersona = string.IsNullOrWhiteSpace(handoff.HandoffPersonaKey) ? null : handoff.HandoffPersonaKey.Trim();
            var localLogs = _db.GetAllLogs();

            if (!string.IsNullOrWhiteSpace(currentSettings.UserId)
                && !string.Equals(currentSettings.UserId, cleanUserId, StringComparison.OrdinalIgnoreCase)
                && localLogs.Count > 0
                && !string.IsNullOrWhiteSpace(cleanCode))
            {
                try
                {
                    await EnsureRegisteredAsync(ct).ConfigureAwait(false);
                    await SyncAllAsync(ct).ConfigureAwait(false);
                    var merged = await _api.CommitPairAsync(cleanCode!, ct).ConfigureAwait(false);
                    if (merged != null)
                    {
                        ClearRevokedReconnectState();
                        _db.SetAppSetting(LocalResetSuppressedKey, null);
                        var mergedSettings = UpdateSettings(s => s with
                        {
                            UserId = string.IsNullOrWhiteSpace(merged.UserId) ? s.UserId : merged.UserId,
                            DeviceId = string.IsNullOrWhiteSpace(merged.SessionToken) ? s.DeviceId : merged.SessionToken,
                            AuthToken = null,
                            RecoveryCode = !string.IsNullOrWhiteSpace(merged.RecoveryCode) ? merged.RecoveryCode : cleanCode,
                            DisplayName = ProfileDisplayName.NormalizeCustomName(cleanNick) ?? ProfileDisplayName.NormalizeForStorage(s.DisplayName),
                            AvatarPreset = cleanPersona ?? s.AvatarPreset,
                            LastSyncCursor = null,
                            HasCompletedBrowserHandoff = true,
                            HasDismissedMigrationBanner = true
                        });
                        if (Guid.TryParse(mergedSettings.UserId, out _))
                        {
                            _db.SetAppSetting(SyncForceFullPullKey(mergedSettings.UserId!), "1");
                        }
                        PersistVaultFromSettings(mergedSettings);

                        var (mergedSyncOk, mergedSyncMsg) = await SyncAllAsync(ct).ConfigureAwait(false);
                        await _api.TrackAnalyticsEventAsync("windows_store_pwa_handoff_completed", new Dictionary<string, object?>
                        {
                            ["method"] = "native_handoff_merge",
                            ["hasCode"] = true,
                            ["syncSuccess"] = mergedSyncOk
                        }, ct).ConfigureAwait(false);

                        return (true, mergedSyncOk
                            ? (isEn ? "Connected and merged your previous records." : "기존 기록과 현재 기기 기록을 연결했어요.")
                            : (isEn ? $"Connection saved ({mergedSyncMsg})" : $"연결 정보를 저장했어요 ({mergedSyncMsg})"));
                    }
                }
                catch
                {
                    // Fall through to direct session replacement if merge fails
                }
            }

            if (!string.IsNullOrWhiteSpace(currentSettings.UserId)
                && !string.Equals(currentSettings.UserId, cleanUserId, StringComparison.OrdinalIgnoreCase)
                && localLogs.Count == 0)
            {
                _db.ResetLocalData(preserveSettings: true);
            }

            ClearRevokedReconnectState();
            _db.SetAppSetting(LocalResetSuppressedKey, null);
            var handoffSettings = UpdateSettings(s => s with
            {
                UserId = cleanUserId,
                DeviceId = cleanDeviceId,
                AuthToken = null,
                RecoveryCode = cleanCode ?? s.RecoveryCode,
                DisplayName = ProfileDisplayName.NormalizeCustomName(cleanNick) ?? ProfileDisplayName.NormalizeForStorage(s.DisplayName),
                AvatarPreset = cleanPersona ?? s.AvatarPreset,
                LastSyncCursor = null,
                HasCompletedBrowserHandoff = true,
                HasDismissedMigrationBanner = true
            });
            if (Guid.TryParse(handoffSettings.UserId, out _))
            {
                _db.SetAppSetting(SyncForceFullPullKey(handoffSettings.UserId!), "1");
            }
            PersistVaultFromSettings(handoffSettings);

            var (directSyncOk, directSyncMsg) = await SyncAllAsync(ct).ConfigureAwait(false);
            await _api.TrackAnalyticsEventAsync("windows_store_pwa_handoff_completed", new Dictionary<string, object?>
            {
                ["method"] = "native_handoff",
                ["hasCode"] = !string.IsNullOrWhiteSpace(cleanCode),
                ["syncSuccess"] = directSyncOk
            }, ct).ConfigureAwait(false);

            return (true, directSyncOk
                ? (isEn ? "Connected your previous records to Windows." : "기존 기록이 Windows 앱으로 자동 연결되었어요.")
                : (isEn ? $"Account connected ({directSyncMsg})" : $"기존 계정을 연결했어요 ({directSyncMsg})"));
        }

        if (!string.IsNullOrWhiteSpace(handoff.HandoffToken))
        {
            UpdateSettings(s => s with
            {
                AuthToken = handoff.HandoffToken!.Trim(),
                HasCompletedBrowserHandoff = true,
                HasDismissedMigrationBanner = true
            });
        }

        if (!string.IsNullOrWhiteSpace(handoff.HandoffRecoveryCode))
        {
            try
            {
                if (_db.GetAllLogs().Count > 0)
                {
                    await EnsureRegisteredAsync(ct).ConfigureAwait(false);
                    await SyncAllAsync(ct).ConfigureAwait(false);
                }
                var commit = await _api.CommitPairAsync(handoff.HandoffRecoveryCode!, ct).ConfigureAwait(false);
                if (commit != null)
                {
                    ClearRevokedReconnectState();
                    _db.SetAppSetting(LocalResetSuppressedKey, null);
                    var legacyPaired = UpdateSettings(s => s with
                    {
                        UserId = string.IsNullOrWhiteSpace(commit.UserId) ? s.UserId : commit.UserId,
                        DeviceId = string.IsNullOrWhiteSpace(commit.SessionToken) ? s.DeviceId : commit.SessionToken,
                        AuthToken = null,
                        RecoveryCode = commit.RecoveryCode,
                        LastSyncCursor = null,
                        HasCompletedBrowserHandoff = true,
                        HasDismissedMigrationBanner = true
                    });
                    if (Guid.TryParse(legacyPaired.UserId, out _))
                    {
                        _db.SetAppSetting(SyncForceFullPullKey(legacyPaired.UserId!), "1");
                    }
                    PersistVaultFromSettings(legacyPaired);
                }
            }
            catch
            {
                // Keep code saved so user can retry when online
                UpdateSettings(s => s with { RecoveryCode = handoff.HandoffRecoveryCode });
            }
        }

        var (syncOk, syncMsg) = await SyncAllAsync(ct).ConfigureAwait(false);
        await _api.TrackAnalyticsEventAsync("windows_store_pwa_handoff_completed", new Dictionary<string, object?>
        {
            ["method"] = "legacy_token_or_code",
            ["hasToken"] = !string.IsNullOrWhiteSpace(handoff.HandoffToken),
            ["hasCode"] = !string.IsNullOrWhiteSpace(handoff.HandoffRecoveryCode),
            ["syncSuccess"] = syncOk
        }, ct).ConfigureAwait(false);

        return (true, syncOk
            ? (isEn ? "Connected your existing web/PWA account to Windows." : "기존 웹/PWA 계정을 Windows 앱에 연결했어요.")
            : (isEn ? $"Connection saved ({syncMsg})" : $"연결 정보를 저장했어요 ({syncMsg})"));
    }

    public int ImportNetflixCsv(string csvContent)
    {
        var items = NetflixHistoryImporter.ParseCsv(csvContent);
        var locale = GetSettings().Locale;
        var strings = OttlineStrings.ForLocale(locale);
        var importedCount = 0;
        foreach (var item in items)
        {
            var type = item.SeasonNumber.HasValue ? TitleType.series : TitleType.movie;
            var title = TitleFallback.BuildManualVideoMetadata(item.SeriesOrMovieTitle, type);
            SaveLogLocalFirst(
                title: title,
                status: LogStatus.DONE,
                feeling: null,
                watchedOnDate: item.WatchedOnDate,
                ott: "Netflix",
                place: "HOME",
                occasion: null,
                seasonNumber: item.SeasonNumber,
                episodeNumber: null,
                note: item.RawTitle != item.SeriesOrMovieTitle ? strings.FormatNetflixImportNote(item.RawTitle) : null,
                feelingUpdateMode: FeelingUpdateMode.PreserveExisting
            );
            importedCount++;
        }
        return importedCount;
    }

    public static IReadOnlyList<TitleSummary> GetCuratedFallbackCatalog() => new List<TitleSummary>
    {
        new("tmdb:movie:666277", "tmdb", "666277", TitleType.movie, "패스트 라이브즈", "Past Lives", 2023,
            "https://image.tmdb.org/t/p/w780/5igEts2tRTgUd2gz0uuldAx0tcD.jpg",
            "어린 시절 헤어진 두 사람이 24년 만에 뉴욕에서 다시 마주하는 인연의 이야기", new[] { "드라마", "로맨스" }, 106),
        new("tmdb:series:136315", "tmdb", "136315", TitleType.series, "더 베어", "The Bear", 2022,
            "https://image.tmdb.org/t/p/w780/t23nESlKRH1qQYWIoUQCOWkS2dl.jpg",
            "시카고 샌드위치 가게를 물려받은 셰프 카미의 치열하고 뜨거운 주방 분투기", new[] { "드라마" }, 30, SeasonCount: 3, EpisodeCount: 28),
        new("tmdb:series:246141", "tmdb", "246141", TitleType.series, "폭싹 속았수다", "When Life Gives You Tangerines", 2025,
            "https://image.tmdb.org/t/p/w780/koMkV9qm0PEZHDmX5dRpBpMH1FY.jpg",
            "제주에서 피어난 애순과 관식의 사계절 일생을 담은 이야기", new[] { "드라마", "시대극" }, 60, SeasonCount: 1, EpisodeCount: 16),
        new("tmdb:movie:496243", "tmdb", "496243", TitleType.movie, "기생충", "Parasite", 2019,
            "https://image.tmdb.org/t/p/w780/jjHccoFjbqlfr4VGLVLT7yek0Xn.jpg",
            "전원백수로 살 길 막막하지만 사이는 좋은 기택 가족의 예측불허 가족희비극", new[] { "드라마", "스릴러" }, 132),
        new("gbooks:소년이온다", "google_books", "boyeoni-onda", TitleType.book, "소년이 온다", "Human Acts", 2014,
            "https://search1.kakaocdn.net/thumb/R480x700.q95/?fname=http%3A%2F%2Ft1.daumcdn.net%2Flbook%2Fimage%2F532683%3Ftimestamp%3D20261107110839",
            "1980년 5월 광주, 잊을 수 없는 오월의 소년 동호와 남겨진 사람들의 이야기", new[] { "한국소설", "문학" },
            Authors: new[] { "한강" }, Publisher: "창비", Isbn13: "9788936434120", PageCount: 216, KdcCode: "813"),
        new("gbooks:모순", "google_books", "mosun-yang", TitleType.book, "모순", "Contradictions", 1998,
            "https://search1.kakaocdn.net/thumb/R480x700.q95/?fname=http%3A%2F%2Ft1.daumcdn.net%2Flbook%2Fimage%2F1500252%3Ftimestamp%3D20260624111141",
            "인생은 탐구하면서 살아가는 것이 아니라, 살아가면서 탐구하는 것이다.", new[] { "한국소설", "문학" },
            Authors: new[] { "양귀자" }, Publisher: "쓰다", Isbn13: "9788998441012", PageCount: 308, KdcCode: "813"),
        new("gbooks:물고기는존재하지않는다", "google_books", "why-fish-dont-exist", TitleType.book, "물고기는 존재하지 않는다", "Why Fish Don't Exist", 2021,
            "https://search1.kakaocdn.net/thumb/R480x700.q95/?fname=http%3A%2F%2Ft1.daumcdn.net%2Flbook%2Fimage%2F5912160%3Ftimestamp%3D20261110120139",
            "상실과 집착, 그리고 질서 너머의 세계를 탐사하는 과학 에세이", new[] { "과학", "에세이" },
            Authors: new[] { "룰루 밀러" }, Publisher: "곰출판", Isbn13: "9791189327156", PageCount: 300, KdcCode: "404")
    };

    public void Dispose()
    {
        _syncLock.Dispose();
        _db.Dispose();
        _api.Dispose();
    }
}
