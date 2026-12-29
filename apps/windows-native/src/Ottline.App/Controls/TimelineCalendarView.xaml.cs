using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using Ottline.App.ViewModels;
using Ottline.Core.Domain;
using Ottline.Core.Models;

namespace Ottline.App.Controls;

public partial class TimelineCalendarView : System.Windows.Controls.UserControl
{
    private string? _lastFocusedDayKey;
    private string? _pendingFocusDayKey;
    private string? _lastOpenedRecordId;
    private double? _lastOpenedScrollOffset;
    private string? _rebuildRestoreDayKey;
    private string? _rebuildRestoreRecordId;

    public TimelineCalendarView()
    {
        InitializeComponent();
        DataContextChanged += OnDataContextChanged;
        Loaded += (_, _) =>
        {
            ApplyResponsiveLayout();
            EvaluateVisibilityImpressions(FindParentScrollViewer());
        };
    }

    private MainViewModel? Vm => DataContext as MainViewModel;

    private void OnDataContextChanged(object sender, DependencyPropertyChangedEventArgs e)
    {
        if (e.OldValue is MainViewModel oldVm)
        {
            oldVm.PropertyChanged -= OnViewModelPropertyChanged;
            oldVm.BeforeCalendarDisplayRebuild -= OnBeforeCalendarDisplayRebuild;
            oldVm.CalendarDisplayRebuilt -= OnCalendarDisplayRebuilt;
        }
        if (e.NewValue is MainViewModel newVm)
        {
            newVm.PropertyChanged += OnViewModelPropertyChanged;
            newVm.BeforeCalendarDisplayRebuild += OnBeforeCalendarDisplayRebuild;
            newVm.CalendarDisplayRebuilt += OnCalendarDisplayRebuilt;
            ApplyResponsiveLayout();
        }
    }

    private void OnBeforeCalendarDisplayRebuild()
    {
        if (CalendarGridHost.IsKeyboardFocusWithin)
        {
            _rebuildRestoreDayKey = (Keyboard.FocusedElement as FrameworkElement)?.Tag as string
                                    ?? _pendingFocusDayKey
                                    ?? _lastFocusedDayKey;
        }
        else if (!string.IsNullOrWhiteSpace(_pendingFocusDayKey))
        {
            _rebuildRestoreDayKey = _pendingFocusDayKey;
        }
        else
        {
            _rebuildRestoreDayKey = null;
        }

        if (SelectedDayRecordsItemsControl.IsKeyboardFocusWithin)
        {
            _rebuildRestoreRecordId = ((Keyboard.FocusedElement as FrameworkElement)?.Tag as WatchLog)?.Id;
        }
        else
        {
            _rebuildRestoreRecordId = null;
        }
    }

    private void OnCalendarDisplayRebuilt()
    {
        if (!string.IsNullOrWhiteSpace(_rebuildRestoreDayKey))
        {
            var targetDay = _rebuildRestoreDayKey;
            _rebuildRestoreDayKey = null;
            Dispatcher.BeginInvoke(System.Windows.Threading.DispatcherPriority.Loaded, () =>
            {
                var btn = FindDayButton(targetDay);
                if (btn != null)
                {
                    btn.Focus();
                    Keyboard.Focus(btn);
                    if (string.Equals(_pendingFocusDayKey, targetDay, StringComparison.Ordinal))
                    {
                        _pendingFocusDayKey = null;
                    }
                }
            });
        }
        else if (!string.IsNullOrWhiteSpace(_rebuildRestoreRecordId))
        {
            var targetRecId = _rebuildRestoreRecordId;
            _rebuildRestoreRecordId = null;
            Dispatcher.BeginInvoke(System.Windows.Threading.DispatcherPriority.Loaded, () =>
            {
                var btn = FindSelectedDayRecordButton(targetRecId);
                if (btn != null)
                {
                    btn.Focus();
                    Keyboard.Focus(btn);
                }
            });
        }
    }

    private void OnViewModelPropertyChanged(object? sender, System.ComponentModel.PropertyChangedEventArgs e)
    {
        if (e.PropertyName is nameof(MainViewModel.IsCalendarTwoPane))
        {
            ApplyResponsiveLayout();
        }
        else if (e.PropertyName is nameof(MainViewModel.ShowRecallCard) or nameof(MainViewModel.IsTimelineCalendarView))
        {
            Dispatcher.BeginInvoke(() => EvaluateVisibilityImpressions(FindParentScrollViewer()));
        }
    }

    public void ApplyResponsiveLayout()
    {
        var isTwoPane = Vm?.IsCalendarTwoPane ?? true;
        if (isTwoPane)
        {
            CalendarSpacerColumn.Width = new GridLength(20);
            CalendarDetailColumn.Width = new GridLength(340);
            Grid.SetRow(SelectedDayPanelBorder, 0);
            Grid.SetColumn(SelectedDayPanelBorder, 2);
            SelectedDayPanelBorder.Margin = new Thickness(0);
        }
        else
        {
            CalendarSpacerColumn.Width = new GridLength(0);
            CalendarDetailColumn.Width = new GridLength(0);
            Grid.SetRow(SelectedDayPanelBorder, 1);
            Grid.SetColumn(SelectedDayPanelBorder, 0);
            SelectedDayPanelBorder.Margin = new Thickness(0, 20, 0, 0);
        }
    }

    public void EvaluateVisibilityImpressions(ScrollViewer? scrollViewer)
    {
        if (Vm == null || !IsVisible || scrollViewer == null) return;
        if (RecallCardContainer.Visibility == Visibility.Visible && IsAtLeastFractionVisible(RecallCardContainer, scrollViewer, 0.20))
        {
            Vm.Calendar.NotifyRecallCardVisible();
        }
    }

    public static bool IsAtLeastFractionVisible(FrameworkElement element, ScrollViewer viewport, double minVisibleFraction)
    {
        if (!element.IsVisible || element.ActualHeight <= 0 || element.ActualWidth <= 0 ||
            viewport.ViewportHeight <= 0 || viewport.ViewportWidth <= 0)
        {
            return false;
        }
        try
        {
            var transform = element.TransformToAncestor(viewport);
            var topLeft = transform.Transform(new System.Windows.Point(0, 0));
            var rect = new Rect(topLeft, new System.Windows.Size(element.ActualWidth, element.ActualHeight));
            var viewportRect = new Rect(0, 0, viewport.ViewportWidth, viewport.ViewportHeight);
            rect.Intersect(viewportRect);
            if (rect.IsEmpty) return false;
            var visibleArea = rect.Width * rect.Height;
            var totalArea = element.ActualWidth * element.ActualHeight;
            return totalArea > 0 && (visibleArea / totalArea) >= minVisibleFraction;
        }
        catch
        {
            return false;
        }
    }

    public void FocusDay(string? dayKey)
    {
        if (string.IsNullOrWhiteSpace(dayKey))
        {
            PrevMonthButton.Focus();
            Keyboard.Focus(PrevMonthButton);
            return;
        }
        _lastFocusedDayKey = dayKey;
        _pendingFocusDayKey = dayKey;
        Dispatcher.BeginInvoke(System.Windows.Threading.DispatcherPriority.Loaded, () =>
        {
            var btn = FindDayButton(dayKey);
            if (btn != null)
            {
                btn.BringIntoView();
                btn.Focus();
                Keyboard.Focus(btn);
                if (string.Equals(_pendingFocusDayKey, dayKey, StringComparison.Ordinal))
                {
                    _pendingFocusDayKey = null;
                }
            }
        });
    }

    public void RestoreFocusAfterDetailClose(bool fromRecallCard)
    {
        var savedOffset = _lastOpenedScrollOffset;
        var savedRecordId = _lastOpenedRecordId;
        var targetDay = Vm?.Calendar.SelectedDay ?? _lastFocusedDayKey;

        Dispatcher.BeginInvoke(System.Windows.Threading.DispatcherPriority.Loaded, () =>
        {
            var sv = FindParentScrollViewer();
            if (sv != null && savedOffset.HasValue)
            {
                sv.ScrollToVerticalOffset(savedOffset.Value);
                sv.UpdateLayout();
            }

            if (fromRecallCard && RecallCardContainer.Visibility == Visibility.Visible)
            {
                RecallCardOpenButton.BringIntoView();
                RecallCardOpenButton.Focus();
                Keyboard.Focus(RecallCardOpenButton);
                return;
            }

            if (!string.IsNullOrWhiteSpace(savedRecordId))
            {
                var recordBtn = FindSelectedDayRecordButton(savedRecordId);
                if (recordBtn != null)
                {
                    recordBtn.BringIntoView();
                    recordBtn.Focus();
                    Keyboard.Focus(recordBtn);
                    return;
                }
            }

            if (!string.IsNullOrWhiteSpace(targetDay))
            {
                var btn = FindDayButton(targetDay);
                if (btn != null)
                {
                    btn.BringIntoView();
                    btn.Focus();
                    Keyboard.Focus(btn);
                    return;
                }
            }
            PrevMonthButton.Focus();
            Keyboard.Focus(PrevMonthButton);
        });
    }

    public System.Windows.Controls.Button? FindSelectedDayRecordButton(string logId)
    {
        SelectedDayRecordsItemsControl.UpdateLayout();
        for (var i = 0; i < SelectedDayRecordsItemsControl.Items.Count; i++)
        {
            if (SelectedDayRecordsItemsControl.Items[i] is WatchLogDisplayItem item &&
                string.Equals(item.Log.Id, logId, StringComparison.Ordinal))
            {
                var container = SelectedDayRecordsItemsControl.ItemContainerGenerator.ContainerFromIndex(i);
                return FindVisualChild<System.Windows.Controls.Button>(container);
            }
        }
        return null;
    }

    public System.Windows.Controls.Button? FindDayButton(string dayKey)
    {
        CalendarDaysItemsControl.UpdateLayout();
        for (var i = 0; i < CalendarDaysItemsControl.Items.Count; i++)
        {
            if (CalendarDaysItemsControl.Items[i] is CalendarDayCellItem item &&
                string.Equals(item.DayKey, dayKey, StringComparison.Ordinal))
            {
                var container = CalendarDaysItemsControl.ItemContainerGenerator.ContainerFromIndex(i);
                return FindVisualChild<System.Windows.Controls.Button>(container);
            }
        }
        return null;
    }

    private ScrollViewer? FindParentScrollViewer()
    {
        DependencyObject? cur = this;
        while (cur != null)
        {
            if (cur is ScrollViewer sv) return sv;
            cur = VisualTreeHelper.GetParent(cur);
        }
        return null;
    }

    private static T? FindVisualChild<T>(DependencyObject? parent) where T : DependencyObject
    {
        if (parent == null) return null;
        var count = VisualTreeHelper.GetChildrenCount(parent);
        for (var i = 0; i < count; i++)
        {
            var child = VisualTreeHelper.GetChild(parent, i);
            if (child is T typed) return typed;
            var nested = FindVisualChild<T>(child);
            if (nested != null) return nested;
        }
        return null;
    }

    private void PrevMonth_Click(object sender, RoutedEventArgs e)
    {
        _lastOpenedRecordId = null;
        _lastOpenedScrollOffset = null;
        Vm?.ShiftCalendarMonth(-1);
    }

    private void NextMonth_Click(object sender, RoutedEventArgs e)
    {
        _lastOpenedRecordId = null;
        _lastOpenedScrollOffset = null;
        Vm?.ShiftCalendarMonth(1);
    }

    private void ThisMonth_Click(object sender, RoutedEventArgs e)
    {
        _lastOpenedRecordId = null;
        _lastOpenedScrollOffset = null;
        Vm?.GoToCalendarThisMonth();
    }

    private void RetryCalendar_Click(object sender, RoutedEventArgs e) => _ = Vm?.RetryCalendarAsync();
    private void LeaveRecord_Click(object sender, RoutedEventArgs e) => Vm?.OpenQuickRecordModal();

    private void CalendarDay_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement fe && fe.Tag is string dayKey && !string.IsNullOrWhiteSpace(dayKey))
        {
            _lastFocusedDayKey = dayKey;
            _lastOpenedRecordId = null;
            _lastOpenedScrollOffset = null;
            Vm?.SelectCalendarDay(dayKey);
        }
    }

    private void CloseDayPanel_Click(object sender, RoutedEventArgs e)
    {
        var dayToFocus = Vm?.Calendar.SelectedDay ?? _lastFocusedDayKey;
        _lastOpenedRecordId = null;
        _lastOpenedScrollOffset = null;
        Vm?.CloseCalendarDayPanel();
        FocusDay(dayToFocus);
    }

    private void OpenCalendarRecordDetail_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement fe && fe.Tag is WatchLog log)
        {
            _lastFocusedDayKey = Vm?.Calendar.SelectedDay ?? _lastFocusedDayKey;
            _lastOpenedRecordId = log.Id;
            var sv = FindParentScrollViewer();
            _lastOpenedScrollOffset = sv?.VerticalOffset;
            if (sv != null)
            {
                Vm?.Calendar.UpdateSavedScrollOffset(sv.VerticalOffset);
            }
            Vm?.OpenTitleDetailFromCalendar(log, fromRecallCard: false);
        }
    }

    private void RecallCardOpen_Click(object sender, RoutedEventArgs e)
    {
        if (Vm?.RecallCardLog is WatchLog log)
        {
            _lastOpenedRecordId = null;
            var sv = FindParentScrollViewer();
            _lastOpenedScrollOffset = sv?.VerticalOffset;
            if (sv != null)
            {
                Vm.Calendar.UpdateSavedScrollOffset(sv.VerticalOffset);
            }
            Vm.OpenTitleDetailFromCalendar(log, fromRecallCard: true);
        }
    }

    private void RecallDismiss_Click(object sender, RoutedEventArgs e)
    {
        Vm?.DismissRecallCard();
        Dispatcher.BeginInvoke(() => PrevMonthButton.Focus());
    }

    private void PosterImage_ImageFailed(object sender, ExceptionRoutedEventArgs e)
    {
        if (sender is System.Windows.Controls.Image img)
        {
            img.Visibility = Visibility.Collapsed;
        }
    }

    private void CalendarGrid_PreviewKeyDown(object sender, System.Windows.Input.KeyEventArgs e)
    {
        if (Vm == null) return;
        var currentDay = (Keyboard.FocusedElement as FrameworkElement)?.Tag as string
                         ?? Vm.Calendar.SelectedDay
                         ?? $"{Vm.Calendar.ActiveMonth}-01";

        if (!CalendarTimeZoneHelper.IsValidDayKey(currentDay))
        {
            currentDay = $"{Vm.Calendar.ActiveMonth}-01";
        }

        switch (e.Key)
        {
            case Key.Left:
                MoveKeyboardFocusToDay(CalendarTimeZoneHelper.ShiftCalendarDay(currentDay, -1));
                e.Handled = true;
                break;
            case Key.Right:
                MoveKeyboardFocusToDay(CalendarTimeZoneHelper.ShiftCalendarDay(currentDay, 1));
                e.Handled = true;
                break;
            case Key.Up:
                MoveKeyboardFocusToDay(CalendarTimeZoneHelper.ShiftCalendarDay(currentDay, -7));
                e.Handled = true;
                break;
            case Key.Down:
                MoveKeyboardFocusToDay(CalendarTimeZoneHelper.ShiftCalendarDay(currentDay, 7));
                e.Handled = true;
                break;
            case Key.Home:
                MoveKeyboardFocusToDay($"{Vm.Calendar.ActiveMonth}-01");
                e.Handled = true;
                break;
            case Key.End:
                var parts = Vm.Calendar.ActiveMonth.Split('-');
                var lastDay = DateTime.DaysInMonth(int.Parse(parts[0]), int.Parse(parts[1]));
                MoveKeyboardFocusToDay($"{Vm.Calendar.ActiveMonth}-{lastDay:D2}");
                e.Handled = true;
                break;
            case Key.PageUp:
                Vm.ShiftCalendarMonth(-1);
                MoveKeyboardFocusToDay($"{Vm.Calendar.ActiveMonth}-01");
                e.Handled = true;
                break;
            case Key.PageDown:
                Vm.ShiftCalendarMonth(1);
                MoveKeyboardFocusToDay($"{Vm.Calendar.ActiveMonth}-01");
                e.Handled = true;
                break;
            case Key.Escape:
                if (Vm.HasSelectedCalendarDay)
                {
                    var prev = Vm.Calendar.SelectedDay ?? currentDay;
                    Vm.CloseCalendarDayPanel();
                    FocusDay(prev);
                    e.Handled = true;
                }
                break;
        }
    }

    private void MoveKeyboardFocusToDay(string targetDay)
    {
        if (Vm == null || !CalendarTimeZoneHelper.IsValidDayKey(targetDay)) return;
        _lastFocusedDayKey = targetDay;
        _pendingFocusDayKey = targetDay;
        if (!targetDay.StartsWith($"{Vm.Calendar.ActiveMonth}-", StringComparison.Ordinal))
        {
            _lastOpenedRecordId = null;
            _lastOpenedScrollOffset = null;
            var prev = $"{Vm.Calendar.ActiveMonth}-01";
            var delta = targetDay.CompareTo(prev) > 0 ? 1 : -1;
            Vm.ShiftCalendarMonth(delta);
        }
        FocusDay(targetDay);
    }
}
