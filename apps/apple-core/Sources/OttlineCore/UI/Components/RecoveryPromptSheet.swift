import SwiftUI

// MARK: - Reinstall / Device-Change Recovery Sheet (#237)
// Copy: docs/changes/native-reinstall-and-device-recovery-2026-12-05.md §3-4 (해요체 · sentence case).

public struct RecoveryPromptSheet: View {
    public let state: RecoveryPromptState
    public var onConfirm: () -> Void
    public var onStartFresh: () -> Void
    public var onOpenManualLink: () -> Void

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale

    public init(
        state: RecoveryPromptState,
        onConfirm: @escaping () -> Void,
        onStartFresh: @escaping () -> Void,
        onOpenManualLink: @escaping () -> Void
    ) {
        self.state = state
        self.onConfirm = onConfirm
        self.onStartFresh = onStartFresh
        self.onOpenManualLink = onOpenManualLink
    }

    private var isRevoked: Bool { state.source == .authRevoked }
    private var needsManualCode: Bool {
        (!state.hasPairingCode && !state.canResolveCodeOnline) || state.errorKind == .invalidCode
    }

    private var titleText: String {
        isRevoked
            ? OttlineStrings.tr("이 기기의 연결이 해제됐어요", "This device was disconnected", locale: locale)
            : OttlineStrings.tr("이전에 남긴 타임라인을 찾았어요", "Found your previous timeline", locale: locale)
    }

    private var bodyText: String {
        isRevoked
            ? OttlineStrings.tr(
                "이 기기에 남은 기록과 아직 보내지 않은 기록은 그대로 보관하고 있어요. 다시 연결하면 이어서 동기화해요.",
                "Your records on this device, including ones not sent yet, are kept safe. Reconnect to keep syncing.",
                locale: locale
            )
            : OttlineStrings.tr(
                "이 계정에 보관된 연결 정보로 예전에 기록한 영화·시리즈·책을 이 기기에서 바로 이어서 볼 수 있어요.",
                "Continue with the movies, series, and books you recorded earlier on this device.",
                locale: locale
            )
    }

    private var errorText: String? {
        switch state.errorKind {
        case .network:
            return OttlineStrings.tr(
                "지금은 서버에 연결할 수 없어요. 네트워크를 확인한 뒤 다시 눌러 주세요.",
                "Can’t reach the server right now. Check your connection and try again.",
                locale: locale
            )
        case .invalidCode:
            return OttlineStrings.tr(
                "보관된 연결 정보로 기록을 찾지 못했어요. 다른 기기의 내 공간에서 기록 연결 코드를 확인해 직접 연결해 주세요. 이 기기의 기록은 그대로 있어요.",
                "We couldn’t find your records with the saved connection info. Check the record connection code in My space on another device and connect it here. Records on this device are safe.",
                locale: locale
            )
        case .none:
            return nil
        }
    }

    private var primaryLabel: String {
        if needsManualCode {
            return OttlineStrings.tr("기록 연결 코드로 연결하기", "Connect with a code", locale: locale)
        }
        return isRevoked
            ? OttlineStrings.tr("다시 연결하기", "Reconnect this device", locale: locale)
            : OttlineStrings.tr("이전 기록 이어보기", "Continue my timeline", locale: locale)
    }

    private var secondaryLabel: String {
        isRevoked
            ? OttlineStrings.tr("나중에 할게요", "Not now", locale: locale)
            : OttlineStrings.tr("새로 시작하기", "Start fresh on this device", locale: locale)
    }

    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack(alignment: .center, spacing: 10) {
                    OttlineBrandMark(size: 30)
                    Text(titleText)
                        .font(OttlineFont.bold(20))
                        .foregroundStyle(palette.ink)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityAddTraits(.isHeader)
                }

                Text(bodyText)
                    .font(OttlineFont.regular(14.5))
                    .foregroundStyle(palette.mutedInk)
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)

                if !isRevoked {
                    Text(OttlineStrings.tr(
                        "서버에 저장된 기록을 불러와요. 이 기기는 새 기기로 따로 연결돼요.",
                        "Records saved on the server are brought back. This device is linked as a new device.",
                        locale: locale
                    ))
                    .font(OttlineFont.regular(12.5))
                    .foregroundStyle(palette.mutedInk)
                    .fixedSize(horizontal: false, vertical: true)
                }

                if let errorText {
                    Text(errorText)
                        .font(OttlineFont.medium(13))
                        .foregroundStyle(palette.danger)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.dangerSoft)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityAddTraits(.updatesFrequently)
                }

                VStack(spacing: 10) {
                    Button {
                        if needsManualCode {
                            onOpenManualLink()
                        } else {
                            onConfirm()
                        }
                    } label: {
                        HStack(spacing: 8) {
                            if state.isBusy {
                                ProgressView()
                                    .tint(palette.onBrandOrange)
                            }
                            Text(state.isBusy
                                ? OttlineStrings.tr("기록을 불러오는 중이에요…", "Bringing back your records…", locale: locale)
                                : primaryLabel)
                                .font(OttlineFont.semiBold(15))
                        }
                        .foregroundStyle(palette.onBrandOrange)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(palette.brandOrange)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(state.isBusy)
                    .keyboardShortcut(.defaultAction)

                    Button(action: onStartFresh) {
                        Text(secondaryLabel)
                            .font(OttlineFont.semiBold(14.5))
                            .foregroundStyle(palette.ink)
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .background(palette.card)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8)
                                    .stroke(palette.border, lineWidth: 1)
                            )
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(state.isBusy)

                    if !needsManualCode && state.errorKind == nil && !isRevoked {
                        Text(OttlineStrings.tr(
                            "새로 시작해도 다른 기기의 기록과 연결 정보는 그대로 있어요.",
                            "Starting fresh keeps your records and connection info on other devices.",
                            locale: locale
                        ))
                        .font(OttlineFont.regular(12))
                        .foregroundStyle(palette.mutedInk)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                        .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .padding(.top, 4)
            }
            .padding(24)
            .frame(maxWidth: 460)
            .frame(maxWidth: .infinity)
        }
        .background(palette.background.ignoresSafeArea())
    }
}

// MARK: - One-time recovery card reminder (single linked device only)

public struct SingleDeviceRecoveryCardBanner: View {
    public var onOpen: () -> Void
    public var onDismiss: () -> Void

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale

    public init(onOpen: @escaping () -> Void, onDismiss: @escaping () -> Void) {
        self.onOpen = onOpen
        self.onDismiss = onDismiss
    }

    public var body: some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text(OttlineStrings.tr("복구 카드를 한 번 보관해 두세요", "Keep a recovery card once", locale: locale))
                    .font(OttlineFont.semiBold(14.5))
                    .foregroundStyle(palette.ink)
                Text(OttlineStrings.tr(
                    "다른 OS나 새 PC에서도 이어볼 수 있게 기록 연결 코드를 저장해 두면 좋아요.",
                    "Save your record connection code so you can continue on another OS or computer.",
                    locale: locale
                ))
                .font(OttlineFont.regular(12.5))
                .foregroundStyle(palette.mutedInk)
                .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 8)
            Button(action: onOpen) {
                Text(OttlineStrings.tr("복구 카드 저장", "Save recovery card", locale: locale))
                    .font(OttlineFont.semiBold(13.5))
                    .foregroundStyle(palette.ink)
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
                    .background(palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
            Button(action: onDismiss) {
                OttlineLucideIcon(kind: .x, size: 16, color: palette.mutedInk)
                    .frame(width: 34, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(OttlineStrings.tr("복구 카드 안내 닫기", "Dismiss recovery card reminder", locale: locale))
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(palette.paperStrong)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
    }
}
