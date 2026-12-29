using System.Globalization;
using System.Text.Json;
using Ottline.Core.Data;
using Ottline.Core.Models;
using Ottline.Core.Remote;

namespace Ottline.Core.Domain;

public sealed class TimelineCalendarCoordinator : IDisposable
{
    public const double TwoPaneMinWidth = 980.0;
    private const int MaxCheckedMonthsCache = 24;
    private static readonly TimeSpan MaxAnalyticsAge = TimeSpan.FromDays(35);

    private sealed record CheckedMonthSnapshot(IReadOnlySet<string> Ids, string AsOf);
    private sealed record SessionSnapshot(string? UserId, string? DeviceId, long Generation, string ClientId);
    private sealed record PendingRecallDetail(string LogId, string ScopeKey, string EvaluationId);

    private readonly OttlineRepository _repo;
    private readonly SemaphoreSlim _analyticsFlushLock = new(1, 1);
    private readonly Dictionary<string, CheckedMonthSnapshot> _checkedMonths = new(StringComparer.Ordinal);
    private readonly LinkedList<string> _checkedMonthsOrder = new();
    private readonly HashSet<string> _seenAnalyticsKeys = new(StringComparer.Ordinal);
    private readonly object _stateLock = new();

    private CancellationTokenSource? _monthLoadCts;
    private CancellationTokenSource? _recallLoadCts;
    private CancellationTokenSource? _loadingDelayCts;
    private long _monthLoadSeq;
    private long _recallLoadSeq;
    private long _localChangeVersion;

    private string? _lastRecallKey;
    private long _lastRecallRevision = -1;
    private RecallEvaluationResponse? _lastRecallResult;
    private string? _lastUnknownKey;
    private string? _lastUnknownEvalId;
    private string? _dismissedInViewKey;
    private PendingRecallDetail? _pendingRecallDetail;

    public Func<TimeZoneInfo> TimeZoneProvider { get; set; } = () => TimeZoneInfo.Local;
    public Func<DateTimeOffset> UtcNowProvider { get; set; } = () => DateTimeOffset.UtcNow;
    public Func<bool> IsOnlineProvider { get; set; } = () => true;
    public Func<bool> IsLocalDataReadyProvider { get; set; } = () => true;
    public TimeSpan LoadingBannerDelay { get; set; } = TimeSpan.FromMilliseconds(300);

    /// <summary>
    /// Disabled by default until HQ enables #344 native calendar analytics in production.
    /// While false, NO calendar/recall events or dedup keys are recorded.
    /// </summary>
    public bool IsNativeCalendarAnalyticsEnabled { get; set; }
    public bool IsTestAnalyticsMode { get; set; }

    public TimelineViewMode ViewMode { get; private set; } = TimelineViewMode.List;
    public string ActiveMonth { get; private set; }
    public string? SelectedDay { get; private set; }
    public ContentFilter MediaFilter { get; private set; } = ContentFilter.ALL;
    public bool IncludeWishlist { get; private set; }
    public double ViewportWidth { get; private set; } = 1360.0;
    public bool IsTwoPane => ViewportWidth >= TwoPaneMinWidth;
    public double SavedScrollOffset { get; private set; }

    public CalendarLoadState LoadState { get; private set; } = CalendarLoadState.Loading;
    public bool IsReloading { get; private set; }
    public bool ShowLoadingBanner { get; private set; }
    public string? LastCheckedAsOf { get; private set; }
    public IReadOnlyList<WatchLog> MonthRecords { get; private set; } = Array.Empty<WatchLog>();
    public IReadOnlyDictionary<string, IReadOnlyList<WatchLog>> RecordsByDay { get; private set; } =
        new Dictionary<string, IReadOnlyList<WatchLog>>(StringComparer.Ordinal);
    public string LoadedCacheKey { get; private set; } = string.Empty;

    public RecallEvaluationResponse? ActiveRecallEvaluation { get; private set; }
    public RecallEligibilityKind RecallState { get; private set; } = RecallEligibilityKind.Unknown;
    public bool ShouldShowRecallCard =>
        ViewMode == TimelineViewMode.Calendar &&
        IsOnlineProvider() &&
        RecallState == RecallEligibilityKind.Eligible &&
        ActiveRecallEvaluation?.Candidate != null &&
        !IsActiveRecallDismissed();

    public bool ShowEmptyMonth =>
        IsLocalDataReadyProvider() &&
        !IsReloading &&
        LoadState == CalendarLoadState.Complete &&
        string.Equals(LoadedCacheKey, BuildMonthCacheKey(), StringComparison.Ordinal) &&
        MonthRecords.Count == 0;

    public event Action? StateChanged;
    public event Action? ScrollResetRequested;
    public event Action? LogsMerged;

    public TimelineCalendarCoordinator(OttlineRepository repo)
    {
        _repo = repo;
        ActiveMonth = CalendarTimeZoneHelper.FormatCurrentMonth(TimeZoneProvider(), UtcNowProvider());
    }

    private SessionSnapshot CaptureSession()
    {
        var s = _repo.GetSettings();
        var effectiveDeviceId = Guid.TryParse(s.DeviceId, out _)
            ? s.DeviceId.Trim()
            : (Guid.TryParse(s.AuthToken, out _) ? s.AuthToken!.Trim() : null);
        var clientId = Guid.TryParse(s.ClientId, out var cid)
            ? cid.ToString("D")
            : (!string.IsNullOrWhiteSpace(effectiveDeviceId) ? effectiveDeviceId! : _repo.Api.SessionId);
        return new SessionSnapshot(
            UserId: Guid.TryParse(s.UserId, out _) ? s.UserId!.Trim() : null,
            DeviceId: effectiveDeviceId,
            Generation: _repo.SessionGeneration,
            ClientId: clientId
        );
    }

    private static string BuildScopeKey(SessionSnapshot snap) =>
        $"{snap.UserId ?? "anon"}:{snap.DeviceId ?? "none"}:{snap.Generation}";

    private bool IsCurrentSession(SessionSnapshot snap)
    {
        var now = CaptureSession();
        return string.Equals(now.UserId, snap.UserId, StringComparison.OrdinalIgnoreCase) &&
               string.Equals(now.DeviceId, snap.DeviceId, StringComparison.OrdinalIgnoreCase) &&
               now.Generation == snap.Generation;
    }

    private string BuildMonthCacheKey(SessionSnapshot? snap = null)
    {
        var s = snap ?? CaptureSession();
        var tz = CalendarTimeZoneHelper.ResolveIanaTimeZoneId(TimeZoneProvider());
        return $"{BuildScopeKey(s)}|{ActiveMonth}|{tz}|{MediaFilter}|{IncludeWishlist}";
    }

    public void UpdateViewportWidth(double width)
    {
        if (width <= 0) return;
        var wasTwoPane = IsTwoPane;
        ViewportWidth = width;
        if (wasTwoPane != IsTwoPane)
        {
            StateChanged?.Invoke();
        }
    }

    public void UpdateSavedScrollOffset(double offset)
    {
        SavedScrollOffset = offset < 0 ? 0 : offset;
    }

    public void ResetScrollToTop()
    {
        SavedScrollOffset = 0;
        ScrollResetRequested?.Invoke();
    }

    public void SetViewMode(TimelineViewMode mode)
    {
        if (ViewMode == mode) return;
        ViewMode = mode;
        if (mode == TimelineViewMode.Calendar)
        {
            QueueAnalyticsEvent("calendar_open", "{}", onceKey: null);
            _ = RefreshActiveCalendarAsync();
        }
        else
        {
            CancelPendingLoads();
        }
        StateChanged?.Invoke();
    }

    public void SetMediaFilter(ContentFilter filter)
    {
        if (MediaFilter == filter) return;
        MediaFilter = filter;
        if (ViewMode == TimelineViewMode.Calendar)
        {
            _ = LoadMonthAsync();
        }
        StateChanged?.Invoke();
    }

    public void SetIncludeWishlist(bool include)
    {
        if (IncludeWishlist == include) return;
        IncludeWishlist = include;
        if (ViewMode == TimelineViewMode.Calendar)
        {
            _ = LoadMonthAsync();
        }
        StateChanged?.Invoke();
    }

    public void ShiftMonth(int deltaMonths)
    {
        var next = CalendarTimeZoneHelper.ShiftCalendarMonth(ActiveMonth, deltaMonths);
        if (string.Equals(next, ActiveMonth, StringComparison.Ordinal)) return;
        ActiveMonth = next;
        SelectedDay = null;
        ResetScrollToTop();
        QueueAnalyticsEvent("calendar_month_change", "{}", onceKey: null);
        if (ViewMode == TimelineViewMode.Calendar)
        {
            _ = LoadMonthAsync();
        }
        StateChanged?.Invoke();
    }

    public void GoToThisMonth()
    {
        var today = CalendarTimeZoneHelper.FormatLocalToday(TimeZoneProvider(), UtcNowProvider());
        var thisMonth = today[..7];
        var changedMonth = !string.Equals(ActiveMonth, thisMonth, StringComparison.Ordinal);
        ActiveMonth = thisMonth;
        SelectedDay = today;
        if (changedMonth)
        {
            ResetScrollToTop();
            QueueAnalyticsEvent("calendar_month_change", "{}", onceKey: null);
        }
        QueueAnalyticsEvent("calendar_day_select", "{}", onceKey: null);
        if (ViewMode == TimelineViewMode.Calendar && changedMonth)
        {
            _ = LoadMonthAsync();
        }
        StateChanged?.Invoke();
    }

    public void SelectDay(string? dayKey)
    {
        if (string.IsNullOrWhiteSpace(dayKey))
        {
            SelectedDay = null;
            StateChanged?.Invoke();
            return;
        }
        if (!CalendarTimeZoneHelper.IsValidDayKey(dayKey)) return;
        var monthOfDay = dayKey[..7];
        var monthChanged = !string.Equals(monthOfDay, ActiveMonth, StringComparison.Ordinal);
        ActiveMonth = monthOfDay;
        SelectedDay = dayKey;
        if (monthChanged)
        {
            ResetScrollToTop();
            QueueAnalyticsEvent("calendar_month_change", "{}", onceKey: null);
            if (ViewMode == TimelineViewMode.Calendar)
            {
                _ = LoadMonthAsync();
            }
        }
        QueueAnalyticsEvent("calendar_day_select", "{}", onceKey: null);
        StateChanged?.Invoke();
    }

    public void CloseDayPanel()
    {
        if (SelectedDay == null) return;
        SelectedDay = null;
        StateChanged?.Invoke();
    }

    public IReadOnlyList<WatchLog> GetRecordsForSelectedDay()
    {
        if (SelectedDay == null) return Array.Empty<WatchLog>();
        return RecordsByDay.TryGetValue(SelectedDay, out var list) ? list : Array.Empty<WatchLog>();
    }

    public void NotifyCalendarEntryVisible()
    {
        var snap = CaptureSession();
        var scope = snap.UserId ?? snap.ClientId;
        QueueAnalyticsEvent("calendar_entry_impression", "{}", onceKey: $"{scope}:{snap.Generation}");
    }

    public void NotifyRecallCardVisible()
    {
        if (!ShouldShowRecallCard || ActiveRecallEvaluation == null) return;
        var eval = ActiveRecallEvaluation;
        var props = BuildRecallActionProps(eval.EvaluationId, eval.PolicyVersion);
        QueueAnalyticsEvent("recall_impression", props, onceKey: eval.EvaluationId);
    }

    public void RememberRecallDetailNavigation(string logId)
    {
        if (!ShouldShowRecallCard || ActiveRecallEvaluation?.Candidate == null) return;
        var eval = ActiveRecallEvaluation;
        if (!string.Equals(eval.Candidate.Record.Id, logId, StringComparison.OrdinalIgnoreCase)) return;
        _pendingRecallDetail = new PendingRecallDetail(logId, BuildScopeKey(CaptureSession()), eval.EvaluationId);
    }

    public void TrackRecallDetailOpened(string logId)
    {
        var pending = _pendingRecallDetail;
        if (pending == null) return;
        if (!string.Equals(pending.LogId, logId, StringComparison.OrdinalIgnoreCase) ||
            !string.Equals(pending.ScopeKey, BuildScopeKey(CaptureSession()), StringComparison.Ordinal))
        {
            return;
        }
        _pendingRecallDetail = null;
        var props = BuildRecallActionProps(pending.EvaluationId, "v1");
        QueueAnalyticsEvent("recall_detail_open", props, onceKey: pending.EvaluationId);
    }

    public void DismissActiveRecallCard()
    {
        var eval = ActiveRecallEvaluation;
        if (eval?.Candidate == null) return;
        var snap = CaptureSession();
        if (string.IsNullOrWhiteSpace(snap.UserId)) return;
        var recordId = eval.Candidate.Record.Id;
        _dismissedInViewKey = $"{BuildScopeKey(snap)}:{eval.WeekStart}:{recordId}";
        _repo.AddDismissedRecallId(snap.UserId!, eval.WeekStart, recordId);
        StateChanged?.Invoke();
    }

    private bool IsActiveRecallDismissed()
    {
        var eval = ActiveRecallEvaluation;
        if (eval?.Candidate == null) return true;
        var snap = CaptureSession();
        if (string.IsNullOrWhiteSpace(snap.UserId)) return true;
        var key = $"{BuildScopeKey(snap)}:{eval.WeekStart}:{eval.Candidate.Record.Id}";
        if (string.Equals(_dismissedInViewKey, key, StringComparison.Ordinal)) return true;
        var persisted = _repo.GetDismissedRecallIds(snap.UserId!, eval.WeekStart);
        return persisted.Contains(eval.Candidate.Record.Id, StringComparer.OrdinalIgnoreCase);
    }

    public async Task RefreshActiveCalendarAsync(CancellationToken externalCt = default)
    {
        if (ViewMode != TimelineViewMode.Calendar) return;
        var monthTask = LoadMonthAsync(externalCt);
        var recallTask = EvaluateRecallAsync(externalCt);
        await Task.WhenAll(monthTask, recallTask).ConfigureAwait(false);
    }

    public void NotifyLocalRecordsChanged()
    {
        Interlocked.Increment(ref _localChangeVersion);
        if (ViewMode != TimelineViewMode.Calendar) return;
        var snap = CaptureSession();
        var cacheKey = BuildMonthCacheKey(snap);
        if (IsLocalDataReadyProvider())
        {
            _checkedMonths.TryGetValue(cacheKey, out var checkedSnap);
            var localLogs = ReadLocalFilteredMonth(ActiveMonth, MediaFilter, IncludeWishlist, checkedSnap);
            ApplyMonthLogs(cacheKey, localLogs);
            StateChanged?.Invoke();
        }
        _ = EvaluateRecallAsync();
    }

    public void HandleSessionChanged()
    {
        CancelPendingLoads();
        _pendingRecallDetail = null;
        _dismissedInViewKey = null;
        _lastRecallKey = null;
        _lastRecallResult = null;
        _lastRecallRevision = -1;
        _lastUnknownKey = null;
        _lastUnknownEvalId = null;
        ActiveRecallEvaluation = null;
        RecallState = RecallEligibilityKind.Unknown;
        LoadedCacheKey = string.Empty;
        MonthRecords = Array.Empty<WatchLog>();
        RecordsByDay = new Dictionary<string, IReadOnlyList<WatchLog>>(StringComparer.Ordinal);
        LastCheckedAsOf = null;
        ShowLoadingBanner = false;
        IsReloading = false;
        if (ViewMode == TimelineViewMode.Calendar)
        {
            _ = RefreshActiveCalendarAsync();
        }
        StateChanged?.Invoke();
    }

    public async Task LoadMonthAsync(CancellationToken externalCt = default)
    {
        _monthLoadCts?.Cancel();
        _monthLoadCts?.Dispose();
        var cts = CancellationTokenSource.CreateLinkedTokenSource(externalCt);
        _monthLoadCts = cts;
        var seq = Interlocked.Increment(ref _monthLoadSeq);

        var snap = CaptureSession();
        var targetMonth = ActiveMonth;
        var targetMedia = MediaFilter;
        var targetWishlist = IncludeWishlist;
        var tz = TimeZoneProvider();
        var cacheKey = BuildMonthCacheKey(snap);

        bool IsStillCurrent() =>
            !cts.IsCancellationRequested &&
            Interlocked.Read(ref _monthLoadSeq) == seq &&
            IsCurrentSession(snap) &&
            string.Equals(ActiveMonth, targetMonth, StringComparison.Ordinal) &&
            MediaFilter == targetMedia &&
            IncludeWishlist == targetWishlist;

        _checkedMonths.TryGetValue(cacheKey, out var checkedSnap);
        var hasMatchingLoadedData = string.Equals(LoadedCacheKey, cacheKey, StringComparison.Ordinal);
        var wasSameKeyAndComplete = hasMatchingLoadedData && LoadState == CalendarLoadState.Complete;

        if (IsLocalDataReadyProvider())
        {
            var localLogs = ReadLocalFilteredMonth(targetMonth, targetMedia, targetWishlist, checkedSnap);
            ApplyMonthLogs(cacheKey, localLogs);
            hasMatchingLoadedData = true;
        }
        else if (!hasMatchingLoadedData)
        {
            MonthRecords = Array.Empty<WatchLog>();
            RecordsByDay = new Dictionary<string, IReadOnlyList<WatchLog>>(StringComparer.Ordinal);
        }

        LastCheckedAsOf = checkedSnap?.AsOf;
        var isConnected = !string.IsNullOrWhiteSpace(snap.UserId) && !string.IsNullOrWhiteSpace(snap.DeviceId);
        if (!IsOnlineProvider())
        {
            StopLoadingTimer();
            IsReloading = false;
            LoadState = CalendarLoadState.Offline;
            StateChanged?.Invoke();
            return;
        }

        if (!isConnected)
        {
            StopLoadingTimer();
            IsReloading = false;
            LoadState = CalendarLoadState.Unconnected;
            StateChanged?.Invoke();
            return;
        }

        IsReloading = hasMatchingLoadedData;
        if (!wasSameKeyAndComplete)
        {
            LoadState = CalendarLoadState.Loading;
        }
        StartLoadingTimer(seq, cts.Token);
        StateChanged?.Invoke();

        try
        {
            _repo.RefreshApi();
            var result = await _repo.Api.ReadCompleteCalendarMonthAsync(
                targetMonth, tz, targetMedia, targetWishlist, cts.Token).ConfigureAwait(false);
            if (!IsStillCurrent()) return;

            _repo.MergeCalendarPulledLogs(result.Items);
            if (!IsStillCurrent()) return;
            if (result.Items.Count > 0)
            {
                LogsMerged?.Invoke();
            }

            var newSnap = new CheckedMonthSnapshot(result.Ids, result.AsOf);
            StoreCheckedMonth(cacheKey, newSnap);

            if (IsLocalDataReadyProvider())
            {
                var mergedLocal = ReadLocalFilteredMonth(targetMonth, targetMedia, targetWishlist, newSnap);
                ApplyMonthLogs(cacheKey, mergedLocal);
            }
            else
            {
                ApplyMonthLogs(cacheKey, result.Items);
            }

            LastCheckedAsOf = result.AsOf;
            IsReloading = false;
            StopLoadingTimer();
            LoadState = IsOnlineProvider() ? CalendarLoadState.Complete : CalendarLoadState.Offline;
            StateChanged?.Invoke();
        }
        catch (OperationCanceledException) when (cts.IsCancellationRequested)
        {
            // Superseded by newer load or tab switch.
        }
        catch (OttlineUnauthorizedException)
        {
            if (!IsStillCurrent()) return;
            StopLoadingTimer();
            IsReloading = false;
            LoadState = CalendarLoadState.Error;
            StateChanged?.Invoke();
        }
        catch (IncompleteCalendarReadException)
        {
            if (!IsStillCurrent()) return;
            StopLoadingTimer();
            IsReloading = false;
            LoadState = IsOnlineProvider() ? CalendarLoadState.Partial : CalendarLoadState.Offline;
            StateChanged?.Invoke();
        }
        catch
        {
            if (!IsStillCurrent()) return;
            StopLoadingTimer();
            IsReloading = false;
            LoadState = IsOnlineProvider() ? CalendarLoadState.Error : CalendarLoadState.Offline;
            StateChanged?.Invoke();
        }
    }

    public async Task EvaluateRecallAsync(CancellationToken externalCt = default)
    {
        _recallLoadCts?.Cancel();
        _recallLoadCts?.Dispose();
        var cts = CancellationTokenSource.CreateLinkedTokenSource(externalCt);
        _recallLoadCts = cts;
        var seq = Interlocked.Increment(ref _recallLoadSeq);

        var snap = CaptureSession();
        var tz = TimeZoneProvider();
        var tzIana = CalendarTimeZoneHelper.ResolveIanaTimeZoneId(tz);
        var localToday = CalendarTimeZoneHelper.FormatLocalToday(tz, UtcNowProvider());
        var recallKey = $"{BuildScopeKey(snap)}|{tzIana}|{localToday}";

        bool IsStillCurrent() =>
            !cts.IsCancellationRequested &&
            Interlocked.Read(ref _recallLoadSeq) == seq &&
            IsCurrentSession(snap);

        void MarkUnknown()
        {
            if (!IsStillCurrent()) return;
            if (string.Equals(_lastRecallKey, recallKey, StringComparison.Ordinal))
            {
                _lastRecallKey = null;
                _lastRecallResult = null;
            }
            if (!string.Equals(_lastUnknownKey, recallKey, StringComparison.Ordinal))
            {
                _lastUnknownKey = recallKey;
                _lastUnknownEvalId = Guid.NewGuid().ToString("D").ToLowerInvariant();
            }
            RecallState = RecallEligibilityKind.Unknown;
            ActiveRecallEvaluation = null;
            var props = BuildRecallEligibilityProps(_lastUnknownEvalId!, "v1", "unknown", "unknown", complete: false);
            QueueAnalyticsEvent("recall_eligibility", props, onceKey: _lastUnknownEvalId);
            StateChanged?.Invoke();
        }

        if (string.IsNullOrWhiteSpace(snap.UserId) || string.IsNullOrWhiteSpace(snap.DeviceId))
        {
            RecallState = RecallEligibilityKind.Unknown;
            ActiveRecallEvaluation = null;
            StateChanged?.Invoke();
            return;
        }

        if (!IsOnlineProvider() || _repo.GetActiveLogOutboxIds().Count > 0)
        {
            MarkUnknown();
            return;
        }

        try
        {
            _repo.RefreshApi();
            var revision = Interlocked.Read(ref _localChangeVersion);
            var cached = string.Equals(_lastRecallKey, recallKey, StringComparison.Ordinal) &&
                         _lastRecallRevision == revision
                ? _lastRecallResult
                : null;
            var eval = cached ?? await _repo.Api.FetchCalendarRecallAsync(tzIana, localToday, cts.Token).ConfigureAwait(false);
            if (!IsStillCurrent()) return;
            if (eval == null)
            {
                MarkUnknown();
                return;
            }

            if (eval.Candidate != null)
            {
                var remoteRec = eval.Candidate.Record;
                _repo.MergeCalendarPulledLogs(new[] { remoteRec });
                LogsMerged?.Invoke();
                var local = _repo.Database.GetLog(remoteRec.Id);
                if (local == null ||
                    local.Status != LogStatus.DONE ||
                    !string.IsNullOrWhiteSpace(local.DeletedAt) ||
                    !string.Equals(local.SyncState, "synced", StringComparison.OrdinalIgnoreCase) ||
                    !TimestampsMatch(local.OccurredAt, remoteRec.OccurredAt) ||
                    !TimestampsMatch(local.UpdatedAt, remoteRec.UpdatedAt))
                {
                    MarkUnknown();
                    return;
                }
            }

            if (!IsStillCurrent() || !IsOnlineProvider() || _repo.GetActiveLogOutboxIds().Count > 0)
            {
                MarkUnknown();
                return;
            }

            _lastRecallKey = recallKey;
            _lastRecallRevision = revision;
            _lastRecallResult = eval;
            _lastUnknownKey = null;
            _lastUnknownEvalId = null;

            RecallState = eval.Eligibility;
            ActiveRecallEvaluation = eval;
            var eligWire = eval.Eligibility == RecallEligibilityKind.Eligible ? "eligible" : "ineligible";
            var props = BuildRecallEligibilityProps(eval.EvaluationId, eval.PolicyVersion, eligWire, "server", complete: true);
            QueueAnalyticsEvent("recall_eligibility", props, onceKey: eval.EvaluationId);
            StateChanged?.Invoke();
        }
        catch (OperationCanceledException) when (cts.IsCancellationRequested)
        {
            // Superseded.
        }
        catch
        {
            MarkUnknown();
        }
    }

    private static bool TimestampsMatch(string? a, string? b)
    {
        if (string.Equals(a, b, StringComparison.Ordinal)) return true;
        if (DateTimeOffset.TryParse(a, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out var dtoA) &&
            DateTimeOffset.TryParse(b, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out var dtoB))
        {
            return dtoA.ToUniversalTime() == dtoB.ToUniversalTime();
        }
        return false;
    }

    private IReadOnlyList<WatchLog> ReadLocalFilteredMonth(
        string monthKey,
        ContentFilter media,
        bool includeWishlist,
        CheckedMonthSnapshot? checkedSnap)
    {
        var tz = TimeZoneProvider();
        var pendingIds = _repo.GetActiveLogOutboxIds();
        var all = _repo.GetAllLogs();
        var hasAsOf = checkedSnap != null &&
                      DateTimeOffset.TryParse(checkedSnap.AsOf, CultureInfo.InvariantCulture,
                          DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out _);
        DateTimeOffset asOfDto = default;
        if (hasAsOf)
        {
            DateTimeOffset.TryParse(checkedSnap!.AsOf, CultureInfo.InvariantCulture,
                DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out asOfDto);
            asOfDto = asOfDto.ToUniversalTime();
        }

        var prefix = $"{monthKey}-";
        var filtered = new List<WatchLog>();
        foreach (var log in all)
        {
            if (!CalendarTimeZoneHelper.MatchesCalendarFilter(log, media, includeWishlist)) continue;
            var localDay = CalendarTimeZoneHelper.ToLocalCalendarDate(log, tz);
            if (!localDay.StartsWith(prefix, StringComparison.Ordinal)) continue;

            if (checkedSnap != null &&
                !checkedSnap.Ids.Contains(log.Id) &&
                !pendingIds.Contains(log.Id) &&
                !string.Equals(log.SyncState, "pending", StringComparison.OrdinalIgnoreCase) &&
                !string.Equals(log.SyncState, "failed", StringComparison.OrdinalIgnoreCase))
            {
                if (hasAsOf &&
                    DateTimeOffset.TryParse(log.UpdatedAt, CultureInfo.InvariantCulture,
                        DateTimeStyles.AssumeUniversal | DateTimeStyles.RoundtripKind, out var updDto) &&
                    updDto.ToUniversalTime() <= asOfDto)
                {
                    continue;
                }
            }
            filtered.Add(log);
        }
        return filtered;
    }

    private void ApplyMonthLogs(string cacheKey, IReadOnlyList<WatchLog> logs)
    {
        LoadedCacheKey = cacheKey;
        MonthRecords = logs;
        RecordsByDay = CalendarTimeZoneHelper.GroupRecordsByLocalDay(logs, ActiveMonth, TimeZoneProvider());
    }

    private void StoreCheckedMonth(string cacheKey, CheckedMonthSnapshot snap)
    {
        if (_checkedMonths.ContainsKey(cacheKey))
        {
            _checkedMonthsOrder.Remove(cacheKey);
        }
        _checkedMonths[cacheKey] = snap;
        _checkedMonthsOrder.AddLast(cacheKey);
        while (_checkedMonthsOrder.Count > MaxCheckedMonthsCache)
        {
            var oldest = _checkedMonthsOrder.First!.Value;
            _checkedMonthsOrder.RemoveFirst();
            _checkedMonths.Remove(oldest);
        }
    }

    private void StartLoadingTimer(long seq, CancellationToken parentCt)
    {
        StopLoadingTimer();
        var delayCts = CancellationTokenSource.CreateLinkedTokenSource(parentCt);
        _loadingDelayCts = delayCts;
        var delay = LoadingBannerDelay;
        if (delay <= TimeSpan.Zero)
        {
            ShowLoadingBanner = true;
            return;
        }
        _ = Task.Run(async () =>
        {
            try
            {
                await Task.Delay(delay, delayCts.Token).ConfigureAwait(false);
                if (!delayCts.IsCancellationRequested && Interlocked.Read(ref _monthLoadSeq) == seq)
                {
                    ShowLoadingBanner = true;
                    StateChanged?.Invoke();
                }
            }
            catch (OperationCanceledException)
            {
                // Completed before threshold — no banner flicker.
            }
        });
    }

    private void StopLoadingTimer()
    {
        _loadingDelayCts?.Cancel();
        _loadingDelayCts?.Dispose();
        _loadingDelayCts = null;
        ShowLoadingBanner = false;
    }

    private void CancelPendingLoads()
    {
        _monthLoadCts?.Cancel();
        _monthLoadCts?.Dispose();
        _monthLoadCts = null;
        _recallLoadCts?.Cancel();
        _recallLoadCts?.Dispose();
        _recallLoadCts = null;
        StopLoadingTimer();
    }

    private string BuildRecallEligibilityProps(string evalId, string policyVersion, string eligibility, string source, bool complete)
    {
        var dict = new Dictionary<string, object?>
        {
            ["evaluationId"] = evalId,
            ["policyVersion"] = policyVersion,
            ["eligibility"] = eligibility,
            ["source"] = source,
            ["complete"] = complete
        };
        if (IsTestAnalyticsMode) dict["test"] = true;
        return JsonSerializer.Serialize(dict);
    }

    private string BuildRecallActionProps(string evalId, string policyVersion)
    {
        var dict = new Dictionary<string, object?>
        {
            ["evaluationId"] = evalId,
            ["policyVersion"] = policyVersion
        };
        if (IsTestAnalyticsMode) dict["test"] = true;
        return JsonSerializer.Serialize(dict);
    }

    private void QueueAnalyticsEvent(string eventName, string propertiesJson, string? onceKey)
    {
        // Strictly ignore events AND dedup keys while feature flag is disabled.
        if (!IsNativeCalendarAnalyticsEnabled) return;

        var snap = CaptureSession();
        var actorScope = snap.UserId ?? snap.ClientId;
        if (!string.IsNullOrWhiteSpace(onceKey))
        {
            var dedupKey = $"{actorScope}|{eventName}|{onceKey}";
            lock (_stateLock)
            {
                if (!_seenAnalyticsKeys.Add(dedupKey)) return;
            }
        }

        var normalizedProps = propertiesJson;
        if (IsTestAnalyticsMode && string.Equals(normalizedProps, "{}", StringComparison.Ordinal))
        {
            normalizedProps = "{\"test\":true}";
        }

        var evt = new CalendarAnalyticsEventRecord(
            EventId: Guid.NewGuid().ToString("D").ToLowerInvariant(),
            EventName: eventName,
            OccurredAt: UtcNowProvider().ToUniversalTime().ToString("O", CultureInfo.InvariantCulture),
            SessionId: _repo.Api.SessionId,
            OwnerUserId: snap.UserId,
            ClientId: snap.ClientId,
            PropertiesJson: normalizedProps,
            RetryCount: 0
        );
        _repo.EnqueueCalendarAnalyticsEvent(evt);
        _ = FlushAnalyticsQueueAsync();
    }

    public async Task FlushAnalyticsQueueAsync(CancellationToken ct = default)
    {
        if (!IsNativeCalendarAnalyticsEnabled || !IsOnlineProvider()) return;
        if (!await _analyticsFlushLock.WaitAsync(0, ct).ConfigureAwait(false)) return;
        try
        {
            while (!ct.IsCancellationRequested && IsOnlineProvider())
            {
                _repo.PruneOldCalendarAnalyticsEvents(UtcNowProvider() - MaxAnalyticsAge);
                var snap = CaptureSession();
                var pending = _repo.GetPendingCalendarAnalyticsEvents();
                var processedCount = 0;

                foreach (var evt in pending)
                {
                    if (ct.IsCancellationRequested || !IsOnlineProvider() || !IsCurrentSession(snap)) return;
                    if (!string.Equals(evt.OwnerUserId, snap.UserId, StringComparison.OrdinalIgnoreCase) ||
                        !string.Equals(evt.ClientId, snap.ClientId, StringComparison.OrdinalIgnoreCase))
                    {
                        continue;
                    }

                    processedCount++;
                    var outcome = await _repo.Api.PostCalendarAnalyticsEventAsync(evt, ct).ConfigureAwait(false);
                    switch (outcome)
                    {
                        case CalendarAnalyticsPostOutcome.Accepted:
                        case CalendarAnalyticsPostOutcome.DuplicateAcceptedFalse:
                        case CalendarAnalyticsPostOutcome.BadRequest400:
                            // Accepted, duplicate-acknowledged, or non-retryable 400 -> remove from queue.
                            _repo.DeleteCalendarAnalyticsEvent(evt.EventId);
                            break;
                        case CalendarAnalyticsPostOutcome.TransientFailure:
                            _repo.IncrementCalendarAnalyticsRetry(evt.EventId);
                            return;
                    }
                }

                if (processedCount == 0 || !IsCurrentSession(snap)) break;
                var hasMoreForSession = _repo.GetPendingCalendarAnalyticsEvents().Any(e =>
                    string.Equals(e.OwnerUserId, snap.UserId, StringComparison.OrdinalIgnoreCase) &&
                    string.Equals(e.ClientId, snap.ClientId, StringComparison.OrdinalIgnoreCase));
                if (!hasMoreForSession) break;
            }
        }
        finally
        {
            _analyticsFlushLock.Release();
        }
    }

    public void Dispose()
    {
        CancelPendingLoads();
        _analyticsFlushLock.Dispose();
    }
}
