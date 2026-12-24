import AppKit
import CoreText
import OpenCodeGoDomain
import SwiftUI

/// Draws the three usage windows as compact progress rings for the menu bar.
enum MenuBarRingsRenderer {
    private static let windowOrder = ["fiveHour", "week", "month"]
    private static let imageSize = NSSize(width: 62, height: 18)
    private static let ringDiameter: CGFloat = 18
    private static let ringGap: CGFloat = 4
    private static let strokeWidth: CGFloat = 2.2

    static func render(windows: [UsageWindow], dark: Bool) -> NSImage {
        let ordered = windowOrder.compactMap { id in windows.first { $0.id == id } }
        return NSImage(size: imageSize, flipped: false) { rect in
            guard let context = NSGraphicsContext.current?.cgContext else { return false }
            let trackColor = dark
                ? NSColor(srgbRed: 1, green: 1, blue: 1, alpha: 0.22)
                : NSColor(srgbRed: 0, green: 0, blue: 0, alpha: 0.16)
            let radius = ringDiameter / 2 - strokeWidth / 2
            let centerY = rect.midY
            let step = ringDiameter + ringGap
            let totalWidth = ringDiameter * CGFloat(ordered.count)
                + ringGap * CGFloat(max(0, ordered.count - 1))
            let startX = rect.midX - totalWidth / 2 + ringDiameter / 2

            for (index, window) in ordered.enumerated() {
                let center = NSPoint(x: startX + CGFloat(index) * step, y: centerY)
                let accent = color(for: window.level, dark: dark)

                let track = NSBezierPath(
                    ovalIn: NSRect(
                        x: center.x - radius,
                        y: center.y - radius,
                        width: radius * 2,
                        height: radius * 2
                    )
                )
                track.lineWidth = strokeWidth
                trackColor.setStroke()
                track.stroke()

                let progress = CGFloat(window.progress)
                if progress > 0 {
                    let arc = NSBezierPath()
                    arc.appendArc(
                        withCenter: center,
                        radius: radius,
                        startAngle: 90,
                        endAngle: 90 - 360 * progress,
                        clockwise: true
                    )
                    arc.lineWidth = strokeWidth
                    arc.lineCapStyle = .round
                    accent.setStroke()
                    arc.stroke()
                }

                let digits = "\(window.percent)"
                let fontSize: CGFloat = digits.count >= 3 ? 6.8 : (digits.count == 2 ? 8.4 : 9.4)
                let font = NSFont.monospacedDigitSystemFont(ofSize: fontSize, weight: .semibold)
                let attributes: [NSAttributedString.Key: Any] = [
                    NSAttributedString.Key(rawValue: kCTFontAttributeName as String): font,
                    NSAttributedString.Key(rawValue: kCTForegroundColorAttributeName as String): accent.cgColor,
                ]
                let line = CTLineCreateWithAttributedString(
                    NSAttributedString(string: digits, attributes: attributes)
                )
                let bounds = CTLineGetBoundsWithOptions(line, .useGlyphPathBounds)
                context.textPosition = CGPoint(
                    x: center.x - bounds.midX,
                    y: center.y - bounds.midY
                )
                CTLineDraw(line, context)
            }
            return true
        }
    }

    private static func color(for level: UsageLevel, dark: Bool) -> NSColor {
        switch level {
        case .NORMAL:
            return dark
                ? NSColor(srgbRed: 0.455, green: 0.776, blue: 0.604, alpha: 1)
                : NSColor(srgbRed: 0.184, green: 0.420, blue: 0.310, alpha: 1)
        case .WARNING:
            return dark
                ? NSColor(srgbRed: 0.831, green: 0.659, blue: 0.341, alpha: 1)
                : NSColor(srgbRed: 0.604, green: 0.420, blue: 0.141, alpha: 1)
        case .CRITICAL:
            return dark
                ? NSColor(srgbRed: 0.878, green: 0.471, blue: 0.471, alpha: 1)
                : NSColor(srgbRed: 0.690, green: 0.282, blue: 0.282, alpha: 1)
        }
    }
}

struct MenuBarLabelView: View {
    @ObservedObject var model: StatusModel
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        if model.menuBarFormat == .rings {
            if model.windows.isEmpty {
                Text("OC").monospacedDigit()
            } else {
                Image(nsImage: MenuBarRingsRenderer.render(windows: model.windows, dark: colorScheme == .dark))
                    .renderingMode(.original)
            }
        } else {
            Text(model.menuLabel).monospacedDigit()
        }
    }
}
