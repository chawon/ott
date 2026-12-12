import Foundation
import OttlineCore
#if canImport(UIKit)
import UIKit
import LinkPresentation
import Photos
import UniformTypeIdentifiers
#endif

public enum ShareCardRatio: String, CaseIterable, Sendable {
    case story9x16 = "9:16"
    case feed4x5 = "4:5"

    public var width: Int { 1080 }
    public var height: Int { self == .story9x16 ? 1920 : 1350 }
}

public enum RecapCardKind: String, CaseIterable, Sendable {
    case weekly = "WEEKLY"
    case monthly = "MONTHLY"
    case halfYear = "HALF_YEAR"
}

#if canImport(UIKit)
public enum CardExporter {

    private static func pretendardFont(name: String, size: CGFloat, weight: UIFont.Weight) -> UIFont {
        UIFont(name: name, size: size) ?? UIFont.systemFont(ofSize: size, weight: weight)
    }

    // MARK: - 1. Log Share Card (`1080x1920` or `1080x1350`)

    public static func renderShareCardImage(
        log: WatchLog,
        ratio: ShareCardRatio,
        showRatingLabel: Bool = true,
        includeNote: Bool = true,
        includeSignature: Bool = false,
        nickname: String? = nil,
        personaKey: PersonaKey? = nil,
        locale: String = "ko"
    ) async -> UIImage {
        let w = CGFloat(ratio.width)
        let h = CGFloat(ratio.height)
        let scale: CGFloat = ratio == .feed4x5 ? 0.8 : 1.0
        func s(_ val: CGFloat) -> CGFloat { (val * scale).rounded() }

        let isBook = log.title.type == .book
        let posterUrl = (log.seasonPosterUrl?.isEmpty == false ? log.seasonPosterUrl : log.title.posterUrl)
        let candidateUrls = sharePosterCandidateUrls(posterUrl: posterUrl, isBook: isBook)
        let posterImage = await OttlinePosterImageCache.shared.loadFirstAvailable(urls: candidateUrls)

        return await Task.detached(priority: .userInitiated) {
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1.0
            format.opaque = true
            let renderer = UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: format)
            let (topColor, contentBgColor) = extractAdaptiveDarkColors(from: posterImage)

            return renderer.image { ctx in
                let cg = ctx.cgContext
                let topHeight = h * 0.70

                topColor.setFill()
                cg.fill(CGRect(x: 0, y: 0, width: w, height: topHeight))
                contentBgColor.setFill()
                cg.fill(CGRect(x: 0, y: topHeight, width: w, height: h - topHeight))

                if let posterImage {
                    drawAspectFill(
                        image: posterImage,
                        in: CGRect(x: 0, y: 0, width: w, height: topHeight),
                        verticalAnchor: isBook ? 0.0 : 0.12
                    )
                } else {
                    let fallbackFont = pretendardFont(name: "Pretendard-Bold", size: s(52), weight: .bold)
                    let attrs: [NSAttributedString.Key: Any] = [
                        .font: fallbackFont,
                        .foregroundColor: UIColor.white.withAlphaComponent(0.35)
                    ]
                    (log.title.name as NSString).draw(
                        in: CGRect(x: s(88), y: topHeight * 0.4, width: w - s(176), height: s(200)),
                        withAttributes: attrs
                    )
                }

                // Gradient fade at bottom 36% of poster area
                let gradTop = topHeight * 0.64
                let colors = [contentBgColor.withAlphaComponent(0.0).cgColor, contentBgColor.cgColor] as CFArray
                if let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: [0.0, 1.0]) {
                    cg.saveGState()
                    cg.addRect(CGRect(x: 0, y: gradTop, width: w, height: topHeight - gradTop + 2))
                    cg.clip()
                    cg.drawLinearGradient(
                        gradient,
                        start: CGPoint(x: 0, y: gradTop),
                        end: CGPoint(x: 0, y: topHeight + 2),
                        options: []
                    )
                    cg.restoreGState()
                }

                // Content Stack
                let contentLeft = s(88)
                let maxWidth = w - s(176)
                var cursorY = topHeight + s(64)

                let titleFont = pretendardFont(name: "Pretendard-Bold", size: s(isBook ? 64 : 84), weight: .bold)
                let titleText = String(log.title.name.prefix(60))
                let titleRect = drawWrappedText(
                    titleText,
                    font: titleFont,
                    color: .white,
                    x: contentLeft,
                    y: cursorY,
                    maxWidth: maxWidth,
                    maxHeight: s(190)
                )
                cursorY += titleRect.height + s(18)

                if includeNote, let note = log.note?.trimmingCharacters(in: .whitespacesAndNewlines), !note.isEmpty {
                    let clamped = "“\(String(note.replacingOccurrences(of: "\n", with: " ").prefix(isBook ? 120 : 80)))”"
                    let noteFont = pretendardFont(name: "Pretendard-Medium", size: s(isBook ? 40 : 38), weight: .medium)
                    let noteColor = UIColor(red: 0.859, green: 0.894, blue: 1.0, alpha: 1.0) // #DBE4FF
                    let noteRect = drawWrappedText(
                        clamped,
                        font: noteFont,
                        color: noteColor,
                        x: contentLeft,
                        y: cursorY,
                        maxWidth: maxWidth,
                        maxHeight: s(130)
                    )
                    cursorY += noteRect.height + s(18)
                }

                // Capsule pills (`ShareBottomSheet` parity)
                let statusLabel = OttlineStrings.statusLabel(log.status, type: log.title.type, locale: locale)
                let feelingLabel = showRatingLabel ? RecordFeelings.resolveFeeling(rating: log.rating, isBook: isBook, locale: locale)?.label : nil
                let dateStr = RecordDate.formatDotDate(log.watchedAt.isEmpty ? log.createdAt : log.watchedAt)

                var pills = [statusLabel]
                if let feelingLabel { pills.append(feelingLabel) }
                pills.append(dateStr)

                let pillFont = pretendardFont(name: "Pretendard-SemiBold", size: s(isBook ? 26 : 28), weight: .semibold)
                let pillTextColor = UIColor(red: 0.796, green: 0.835, blue: 0.961, alpha: 1.0)
                var pillX = contentLeft
                let pillH = s(48)

                for pill in pills {
                    let textSize = (pill as NSString).size(withAttributes: [.font: pillFont])
                    let pillW = textSize.width + s(32)
                    let rect = CGRect(x: pillX, y: cursorY, width: pillW, height: pillH)
                    let path = UIBezierPath(roundedRect: rect, cornerRadius: pillH / 2)
                    UIColor.white.withAlphaComponent(0.08).setFill()
                    path.fill()
                    (pill as NSString).draw(
                        at: CGPoint(x: pillX + s(16), y: cursorY + (pillH - textSize.height) / 2),
                        withAttributes: [.font: pillFont, .foregroundColor: pillTextColor]
                    )
                    pillX += pillW + s(12)
                }

                // Footer signature with real persona avatar asset when available
                let footerY = h - s(92)
                let wmFont = pretendardFont(name: "Pretendard-Medium", size: s(26), weight: .medium)
                var textX = contentLeft
                let trimmedNick = nickname?.trimmingCharacters(in: .whitespacesAndNewlines)
                let showSig = includeSignature && (trimmedNick?.isEmpty == false)
                if showSig,
                   let pKey = personaKey,
                   let preset = OttlineStrings.personaPresets.first(where: { $0.key == pKey }),
                   let avatarImg = UIImage(named: preset.assetName) {
                    let avatarSize = s(40)
                    let avatarRect = CGRect(x: contentLeft, y: footerY - s(6), width: avatarSize, height: avatarSize)
                    cg.saveGState()
                    UIBezierPath(roundedRect: avatarRect, cornerRadius: s(12)).addClip()
                    avatarImg.draw(in: avatarRect)
                    cg.restoreGState()
                    textX += avatarSize + s(16)
                }
                let footerText: String = {
                    if showSig, let nick = trimmedNick {
                        return "\(nick) · by ottline.app"
                    }
                    return "ottline.app"
                }()
                (footerText as NSString).draw(
                    at: CGPoint(x: textX, y: footerY),
                    withAttributes: [.font: wmFont, .foregroundColor: UIColor.white.withAlphaComponent(0.75)]
                )
            }
        }.value
    }

    // MARK: - 2. 9:16 Story Recap Card (`1080x1920`)

    public static func renderRecapCardImage(
        kind: RecapCardKind,
        report: PersonalReport,
        monthPosters: [SeasonalRecapPoster] = [],
        nickname: String? = nil,
        locale: String = "ko"
    ) async -> UIImage {
        let w: CGFloat = 1080
        let h: CGFloat = 1920
        let heroHeight: CGFloat = 1040
        let isEn = locale == "en"
        let rawTopGenre = (report.monthlyTopGenre ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let topGenre = rawTopGenre.isEmpty ? "-" : rawTopGenre

        let (badge, headline, subtitle, metrics, posters): (String, String, String, [(String, String)], [SeasonalRecapPoster]) = {
            switch kind {
            case .weekly:
                return (
                    "WEEKLY",
                    isEn ? "Weekly record recap" : "지난주 기록 회고",
                    isEn
                        ? "\(report.previousWeekLogs) records from last week, gathered into one card."
                        : "지난주 남긴 \(report.previousWeekLogs)개의 기록을 한 장에 모았어요.",
                    [
                        (isEn ? "Last week" : "지난주 기록", "\(report.previousWeekLogs)"),
                        (isEn ? "Total records" : "총 기록", "\(report.totalLogs)"),
                        (isEn ? "Streak" : "연속 기록", "\(report.streakDays)")
                    ],
                    Array((report.previousWeekPosters ?? []).prefix(6))
                )
            case .monthly:
                return (
                    "MONTHLY",
                    isEn ? "Monthly genre recap" : "이번 달 장르 회고",
                    topGenre != "-"
                        ? (isEn
                            ? "Your most logged genre this month is \(topGenre) (\(report.monthlyTopGenreCount))."
                            : "이번 달 가장 많이 남긴 장르는 \(topGenre)예요. 총 \(report.monthlyTopGenreCount)번 기록했어요.")
                        : (isEn
                            ? "Log more this month to enrich your genre card."
                            : "이번 달 기록을 더 남기면 장르 회고 카드가 풍성해져요."),
                    [
                        (isEn ? "This month" : "이번 달 기록", "\(report.thisMonthLogs)"),
                        (isEn ? "Top genre" : "이번 달 최다 장르", topGenre),
                        (isEn ? "With note" : "메모 비율", "\(report.noteFillPct)%")
                    ],
                    Array((monthPosters.isEmpty ? (report.previousWeekPosters ?? []) : monthPosters).prefix(6))
                )
            case .halfYear:
                let h1Count = report.seasonalRecap?.totalLogs ?? report.totalLogs
                return (
                    isEn ? "Jan 1 - Jun 30, 2026" : "2026.01.01 - 2026.06.30",
                    isEn ? "2026 first-half recap" : "2026년 상반기 돌아보기",
                    isEn
                        ? "A poster recap of your \(h1Count) records from H1 2026."
                        : "상반기에 남긴 \(h1Count)개의 기록을 포스터 카드로 모았어요.",
                    [
                        (isEn ? "H1 records" : "상반기 기록", "\(h1Count)"),
                        (isEn ? "Top type" : "최다 종류", (report.seasonalRecap?.topType ?? report.topType) ?? "-"),
                        (isEn ? "With note" : "메모 비율", "\(Int((report.seasonalRecap?.noteFillPct ?? report.noteFillPct).rounded()))%")
                    ],
                    Array((report.seasonalRecap?.posters ?? monthPosters).prefix(6))
                )
            }
        }()

        let posterImages: [UIImage?] = await withTaskGroup(of: (Int, UIImage?).self) { group in
            for (idx, p) in posters.enumerated() {
                group.addTask {
                    let candidates = sharePosterCandidateUrls(posterUrl: p.posterUrl, isBook: false)
                    let img = await OttlinePosterImageCache.shared.loadFirstAvailable(urls: candidates)
                    return (idx, img)
                }
            }
            var ordered = Array<UIImage?>(repeating: nil, count: posters.count)
            for await (idx, img) in group {
                if idx < ordered.count { ordered[idx] = img }
            }
            return ordered
        }

        let format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: format)

        return renderer.image { ctx in
            let cg = ctx.cgContext
            let cream = UIColor(red: 0.973, green: 0.965, blue: 0.949, alpha: 1.0) // #F8F6F2
            cream.setFill()
            cg.fill(CGRect(x: 0, y: 0, width: w, height: h))

            // Hero Mosaic
            let slots = mosaicSlots(count: posters.count, heroHeight: heroHeight)
            for (idx, slot) in slots.enumerated() {
                let fallbackFill = idx % 2 == 0
                    ? UIColor(red: 0.129, green: 0.122, blue: 0.110, alpha: 1.0)
                    : UIColor(red: 0.227, green: 0.200, blue: 0.169, alpha: 1.0)
                fallbackFill.setFill()
                cg.fill(slot)

                if idx < posterImages.count, let img = posterImages[idx] {
                    drawAspectFill(image: img, in: slot, verticalAnchor: 0.25)
                } else if idx < posters.count {
                    let tFont = pretendardFont(name: "Pretendard-Bold", size: 30, weight: .bold)
                    (posters[idx].title as NSString).draw(
                        in: slot.insetBy(dx: 24, dy: 24),
                        withAttributes: [.font: tFont, .foregroundColor: UIColor.white]
                    )
                }
                cream.setStroke()
                cg.setLineWidth(6)
                cg.stroke(slot)
            }

            // Bottom Content
            let left: CGFloat = 72
            let contentW: CGFloat = w - 144
            var y: CGFloat = heroHeight + 62

            let orange = UIColor(red: 1.0, green: 0.6, blue: 0.2, alpha: 1.0) // #FF9933
            let ink = UIColor(red: 0.059, green: 0.059, blue: 0.059, alpha: 1.0) // #0F0F0F
            let muted = UIColor(red: 0.29, green: 0.29, blue: 0.29, alpha: 1.0) // #4A4A4A
            let border = UIColor(red: 0.925, green: 0.922, blue: 0.914, alpha: 1.0) // #ECEBE9

            let badgeFont = pretendardFont(name: "Pretendard-Bold", size: 26, weight: .bold)
            let badgeSize = (badge as NSString).size(withAttributes: [.font: badgeFont])
            let badgeRect = CGRect(x: left, y: y, width: badgeSize.width + 32, height: 50)
            UIColor.white.setFill()
            UIBezierPath(roundedRect: badgeRect, cornerRadius: 8).fill()
            border.setStroke()
            UIBezierPath(roundedRect: badgeRect, cornerRadius: 8).stroke()
            (badge as NSString).draw(at: CGPoint(x: left + 16, y: y + 10), withAttributes: [.font: badgeFont, .foregroundColor: orange])
            y += 72

            let headFont = pretendardFont(name: "Pretendard-Bold", size: 70, weight: .bold)
            let headRect = drawWrappedText(headline, font: headFont, color: ink, x: left, y: y, maxWidth: contentW, maxHeight: 160)
            y += headRect.height + 18

            let subFont = pretendardFont(name: "Pretendard-Regular", size: 34, weight: .regular)
            let subRect = drawWrappedText(subtitle, font: subFont, color: muted, x: left, y: y, maxWidth: contentW, maxHeight: 110)
            y += subRect.height + 28

            let gap: CGFloat = 14
            let boxW = (contentW - gap * 2) / 3.0
            let boxH: CGFloat = 148
            for (idx, metric) in metrics.prefix(3).enumerated() {
                let bx = left + CGFloat(idx) * (boxW + gap)
                let box = CGRect(x: bx, y: y, width: boxW, height: boxH)
                UIColor.white.setFill()
                UIBezierPath(roundedRect: box, cornerRadius: 8).fill()
                border.setStroke()
                UIBezierPath(roundedRect: box, cornerRadius: 8).stroke()

                let lFont = pretendardFont(name: "Pretendard-Regular", size: 22, weight: .regular)
                let vFont = pretendardFont(name: "Pretendard-Bold", size: metric.1.count > 7 ? 32 : 40, weight: .bold)
                (metric.0 as NSString).draw(at: CGPoint(x: bx + 20, y: y + 20), withAttributes: [.font: lFont, .foregroundColor: muted])
                (metric.1 as NSString).draw(at: CGPoint(x: bx + 20, y: y + boxH - 64), withAttributes: [.font: vFont, .foregroundColor: ink])
            }

            let footerTop = h - 134
            border.setFill()
            cg.fill(CGRect(x: left, y: footerTop, width: contentW, height: 2))

            let wmFont = pretendardFont(name: "Pretendard-Bold", size: 27, weight: .bold)
            ("ottline.app" as NSString).draw(
                at: CGPoint(x: left, y: footerTop + 28),
                withAttributes: [.font: wmFont, .foregroundColor: orange]
            )
        }
    }

    // MARK: - 3. Private Connection Code Recovery Card (`1080x1350`)

    public static func renderRecoveryCardImage(
        pairingCode: String,
        nickname: String?,
        locale: String
    ) -> UIImage {
        let w: CGFloat = 1080
        let h: CGFloat = 1350
        let isEn = locale == "en"

        let format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: format)

        return renderer.image { ctx in
            let cg = ctx.cgContext
            let cream = UIColor(red: 0.973, green: 0.965, blue: 0.949, alpha: 1.0) // #F8F6F2
            cream.setFill()
            cg.fill(CGRect(x: 0, y: 0, width: w, height: h))

            let cardRect = CGRect(x: 64, y: 72, width: w - 128, height: h - 144)
            UIColor.white.setFill()
            UIBezierPath(roundedRect: cardRect, cornerRadius: 24).fill()
            UIColor(red: 0.898, green: 0.882, blue: 0.855, alpha: 1.0).setStroke()
            let borderPath = UIBezierPath(roundedRect: cardRect, cornerRadius: 24)
            borderPath.lineWidth = 3
            borderPath.stroke()

            let navy = UIColor(red: 0.118, green: 0.302, blue: 0.549, alpha: 1.0) // #1E4D8C
            let orange = UIColor(red: 1.0, green: 0.6, blue: 0.2, alpha: 1.0) // #FF9933
            let ink = UIColor(red: 0.059, green: 0.059, blue: 0.059, alpha: 1.0)
            let muted = UIColor(red: 0.29, green: 0.29, blue: 0.29, alpha: 1.0)

            let brandFont = pretendardFont(name: "Pretendard-ExtraBold", size: 46, weight: .heavy)
            ("ottline" as NSString).draw(at: CGPoint(x: 128, y: 120), withAttributes: [.font: brandFont, .foregroundColor: navy])
            let subBrandFont = pretendardFont(name: "Pretendard-Bold", size: 20, weight: .bold)
            ((isEn ? "ON THE TIMELINE · OTTLINE RECOVERY CARD" : "ON THE TIMELINE · ottline 복구 카드") as NSString).draw(
                at: CGPoint(x: 128, y: 180),
                withAttributes: [.font: subBrandFont, .foregroundColor: orange]
            )

            let who = (nickname?.isEmpty == false) ? "\(nickname!) · " : ""
            let headline = isEn ? "\(who)Keep this card somewhere private" : "\(who)새 기기에서 기록을 이어보는 열쇠예요"
            let headFont = pretendardFont(name: "Pretendard-Bold", size: 40, weight: .bold)
            _ = drawWrappedText(headline, font: headFont, color: ink, x: 128, y: 248, maxWidth: w - 256, maxHeight: 120)

            let codeBox = CGRect(x: 128, y: 390, width: w - 256, height: 210)
            UIColor(red: 0.996, green: 0.976, blue: 0.933, alpha: 1.0).setFill()
            UIBezierPath(roundedRect: codeBox, cornerRadius: 16).fill()
            navy.setStroke()
            let codeBorder = UIBezierPath(roundedRect: codeBox, cornerRadius: 16)
            codeBorder.lineWidth = 4
            codeBorder.stroke()

            let codeFont = UIFont.monospacedSystemFont(ofSize: 60, weight: .bold)
            let codeSize = (pairingCode as NSString).size(withAttributes: [.font: codeFont])
            (pairingCode as NSString).draw(
                at: CGPoint(x: (w - codeSize.width) / 2, y: codeBox.midY - codeSize.height / 2),
                withAttributes: [.font: codeFont, .foregroundColor: ink]
            )

            let guideText = isEn
                ? "1. Open ottline on your new device or browser.\n2. Open My space and enter this record connection code.\n3. Your saved timeline will continue right away."
                : "1. 새 기기나 웹에서 ottline을 열어요.\n2. 내 공간에서 기록 연결 코드를 입력해 주세요.\n3. 저장해 둔 타임라인이 그대로 이어져요."
            let guideFont = pretendardFont(name: "Pretendard-Regular", size: 30, weight: .regular)
            _ = drawWrappedText(guideText, font: guideFont, color: muted, x: 128, y: 660, maxWidth: w - 256, maxHeight: 240)

            let warnBox = CGRect(x: 128, y: 940, width: w - 256, height: 170)
            UIColor(red: 1.0, green: 0.949, blue: 0.941, alpha: 1.0).setFill()
            UIBezierPath(roundedRect: warnBox, cornerRadius: 14).fill()
            let warnFont = pretendardFont(name: "Pretendard-SemiBold", size: 26, weight: .semibold)
            let warnColor = UIColor(red: 0.788, green: 0.231, blue: 0.169, alpha: 1.0)
            let warnText = isEn
                ? "Anyone with this code can access your timeline. Never post this card publicly."
                : "이 코드는 비밀번호와 같아요. SNS나 공개된 곳에 올리지 말고 나만 볼 수 있는 곳에 보관해 주세요."
            _ = drawWrappedText(warnText, font: warnFont, color: warnColor, x: 160, y: 974, maxWidth: w - 320, maxHeight: 120)

            let footerFont = pretendardFont(name: "Pretendard-Regular", size: 24, weight: .regular)
            let footerStr = "\(RecordDate.formatDisplayDate(RecordDate.nowIso(), locale: locale)) · ottline.app"
            (footerStr as NSString).draw(at: CGPoint(x: 128, y: 1185), withAttributes: [.font: footerFont, .foregroundColor: muted])
        }
    }

    // MARK: - Save / Share Helpers

    public static func saveImageToPhotos(_ image: UIImage) {
        UIImageWriteToSavedPhotosAlbum(image, nil, nil, nil)
    }

    public static func saveImageToPhotos(_ image: UIImage, completion: @escaping @MainActor @Sendable (Bool) -> Void) {
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
            guard status == .authorized || status == .limited else {
                DispatchQueue.main.async { completion(false) }
                return
            }
            PHPhotoLibrary.shared().performChanges({
                PHAssetChangeRequest.creationRequestForAsset(from: image)
            }) { success, _ in
                DispatchQueue.main.async { completion(success) }
            }
        }
    }

    public static func writeTemporaryPng(_ image: UIImage, fileName: String) -> URL? {
        guard let data = image.pngData() else { return nil }
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let url = folder.appendingPathComponent(fileName)
        do {
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try data.write(to: url, options: .atomic)
            return url
        } catch {
            try? FileManager.default.removeItem(at: folder)
            return nil
        }
    }

    @MainActor
    public static func presentImageShareSheet(
        _ image: UIImage,
        title: String,
        fileName: String = "ottline-share-card.png",
        onCompleted: (() -> Void)? = nil
    ) {
        let pngUrl = writeTemporaryPng(image, fileName: fileName)
        let itemSource = ShareCardActivityItemSource(image: image, fileUrl: pngUrl, title: title)
        presentActivitySheet(items: [itemSource]) { completed in
            if let pngUrl {
                try? FileManager.default.removeItem(at: pngUrl.deletingLastPathComponent())
            }
            if completed {
                onCompleted?()
            }
        }
    }

    @MainActor
    public static func presentFileShareSheet(_ url: URL) {
        presentActivitySheet(items: [url])
    }

    @MainActor
    public static func presentTextShareSheet(_ text: String) {
        presentActivitySheet(items: [text])
    }

    @MainActor
    private static func presentActivitySheet(items: [Any], completion: ((Bool) -> Void)? = nil) {
        guard let scene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive })
                ?? UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first,
              let rootVC = scene.windows.first(where: { $0.isKeyWindow })?.rootViewController
                ?? scene.windows.first?.rootViewController else {
            completion?(false)
            return
        }
        var topVC = rootVC
        while let presented = topVC.presentedViewController {
            topVC = presented
        }
        let activityVC = UIActivityViewController(activityItems: items, applicationActivities: nil)
        if let completion {
            activityVC.completionWithItemsHandler = { _, completed, _, error in
                completion(completed && error == nil)
            }
        }
        if let popover = activityVC.popoverPresentationController {
            popover.sourceView = topVC.view
            popover.sourceRect = CGRect(
                x: topVC.view.bounds.midX,
                y: topVC.view.bounds.maxY - 40,
                width: 1,
                height: 1
            )
            popover.permittedArrowDirections = []
        }
        topVC.present(activityVC, animated: true)
    }

    // MARK: - Internal Drawing Helpers

    private static func sharePosterCandidateUrls(posterUrl: String?, isBook: Bool) -> [URL] {
        guard let raw = posterUrl?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return []
        }
        var out: [URL] = []
        func append(_ str: String?) {
            guard let str, let u = URL(string: str), !out.contains(u) else { return }
            out.append(u)
        }
        if isBook {
            append(PadLayoutMetrics.resolveFeaturedPosterUrl(raw, isBook: true))
            append(tmdbResizeUrl(raw, bucket: "w342"))
        } else {
            append(tmdbResizeUrl(raw, bucket: "w780"))
            append(tmdbResizeUrl(raw, bucket: "w500"))
            append(tmdbResizeUrl(raw, bucket: "w342"))
        }
        append(raw)
        return out
    }

    private static func extractAdaptiveDarkColors(from image: UIImage?) -> (top: UIColor, content: UIColor) {
        let fallbackTop = UIColor(red: 0.043, green: 0.047, blue: 0.063, alpha: 1.0) // #0B0C10
        let fallbackContent = UIColor(red: 0.043, green: 0.071, blue: 0.141, alpha: 1.0) // #0B1224
        guard let cg = image?.cgImage else { return (fallbackTop, fallbackContent) }

        var pixel = [UInt8](repeating: 0, count: 4)
        guard let ctx = CGContext(
            data: &pixel,
            width: 1,
            height: 1,
            bitsPerComponent: 8,
            bytesPerRow: 4,
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ) else {
            return (fallbackTop, fallbackContent)
        }
        ctx.interpolationQuality = .medium
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        let r = CGFloat(pixel[0]) / 255.0
        let g = CGFloat(pixel[1]) / 255.0
        let b = CGFloat(pixel[2]) / 255.0
        if r + g + b < 0.05 {
            return (fallbackTop, fallbackContent)
        }
        let top = UIColor(red: max(0.04, r * 0.20), green: max(0.04, g * 0.20), blue: max(0.06, b * 0.20), alpha: 1.0)
        let content = UIColor(red: max(0.04, r * 0.25), green: max(0.05, g * 0.25), blue: max(0.08, b * 0.25), alpha: 1.0)
        return (top, content)
    }

    private static func drawAspectFill(image: UIImage, in box: CGRect, verticalAnchor: CGFloat) {
        guard let cg = UIGraphicsGetCurrentContext() else { return }
        let imgSize = image.size
        guard imgSize.width > 0, imgSize.height > 0 else { return }
        let scale = max(box.width / imgSize.width, box.height / imgSize.height)
        let drawW = imgSize.width * scale
        let drawH = imgSize.height * scale
        let dx = box.minX + (box.width - drawW) * 0.5
        let dy = box.minY - max(0, drawH - box.height) * verticalAnchor
        cg.saveGState()
        cg.addRect(box)
        cg.clip()
        image.draw(in: CGRect(x: dx, y: dy, width: drawW, height: drawH))
        cg.restoreGState()
    }

    private static func drawWrappedText(
        _ text: String,
        font: UIFont,
        color: UIColor,
        x: CGFloat,
        y: CGFloat,
        maxWidth: CGFloat,
        maxHeight: CGFloat
    ) -> CGRect {
        let style = NSMutableParagraphStyle()
        style.lineBreakMode = .byWordWrapping
        style.lineSpacing = 6
        let attrs: [NSAttributedString.Key: Any] = [
            .font: font,
            .foregroundColor: color,
            .paragraphStyle: style
        ]
        let ns = text as NSString
        let bound = ns.boundingRect(
            with: CGSize(width: maxWidth, height: maxHeight),
            options: [.usesLineFragmentOrigin, .usesFontLeading],
            attributes: attrs,
            context: nil
        )
        let drawRect = CGRect(x: x, y: y, width: maxWidth, height: ceil(bound.height))
        ns.draw(in: drawRect, withAttributes: attrs)
        return drawRect
    }

    private static func mosaicSlots(count: Int, heroHeight: CGFloat) -> [CGRect] {
        switch count {
        case ...1:
            return [CGRect(x: 0, y: 0, width: 1080, height: heroHeight)]
        case 2:
            return [
                CGRect(x: 0, y: 0, width: 540, height: heroHeight),
                CGRect(x: 540, y: 0, width: 540, height: heroHeight)
            ]
        case 3:
            return [
                CGRect(x: 0, y: 0, width: 540, height: heroHeight),
                CGRect(x: 540, y: 0, width: 540, height: heroHeight * 0.5),
                CGRect(x: 540, y: heroHeight * 0.5, width: 540, height: heroHeight * 0.5)
            ]
        case 4:
            return [
                CGRect(x: 0, y: 0, width: 540, height: heroHeight * 0.5),
                CGRect(x: 540, y: 0, width: 540, height: heroHeight * 0.5),
                CGRect(x: 0, y: heroHeight * 0.5, width: 540, height: heroHeight * 0.5),
                CGRect(x: 540, y: heroHeight * 0.5, width: 540, height: heroHeight * 0.5)
            ]
        default:
            return [
                CGRect(x: 0, y: 0, width: 360, height: heroHeight * 0.5),
                CGRect(x: 360, y: 0, width: 360, height: heroHeight * 0.5),
                CGRect(x: 720, y: 0, width: 360, height: heroHeight * 0.5),
                CGRect(x: 0, y: heroHeight * 0.5, width: 360, height: heroHeight * 0.5),
                CGRect(x: 360, y: heroHeight * 0.5, width: 360, height: heroHeight * 0.5),
                CGRect(x: 720, y: heroHeight * 0.5, width: 360, height: heroHeight * 0.5)
            ]
        }
    }
}

private final class ShareCardActivityItemSource: NSObject, UIActivityItemSource {
    private let image: UIImage
    private let fileUrl: URL?
    private let title: String

    init(image: UIImage, fileUrl: URL?, title: String) {
        self.image = image
        self.fileUrl = fileUrl
        self.title = title
        super.init()
    }

    func activityViewControllerPlaceholderItem(_ activityViewController: UIActivityViewController) -> Any {
        fileUrl ?? image
    }

    func activityViewController(
        _ activityViewController: UIActivityViewController,
        itemForActivityType activityType: UIActivity.ActivityType?
    ) -> Any? {
        if activityType == .saveToCameraRoll
            || activityType == .copyToPasteboard
            || activityType == .assignToContact {
            return image
        }
        return fileUrl ?? image
    }

    func activityViewController(
        _ activityViewController: UIActivityViewController,
        dataTypeIdentifierForActivityType activityType: UIActivity.ActivityType?
    ) -> String {
        UTType.png.identifier
    }

    func activityViewController(
        _ activityViewController: UIActivityViewController,
        subjectForActivityType activityType: UIActivity.ActivityType?
    ) -> String {
        title
    }

    func activityViewControllerLinkMetadata(_ activityViewController: UIActivityViewController) -> LPLinkMetadata? {
        let metadata = LPLinkMetadata()
        metadata.title = title
        metadata.originalURL = fileUrl
        metadata.imageProvider = NSItemProvider(object: image)
        metadata.iconProvider = NSItemProvider(object: image)
        return metadata
    }
}
#endif
