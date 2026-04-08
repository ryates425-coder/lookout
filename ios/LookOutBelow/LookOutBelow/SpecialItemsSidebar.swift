import SwiftUI

/// Item stack along the playfield’s right margin (single-player).
struct SpecialItemsSidebarView: View {
    let state: GameViewState
    let enabled: Bool
    let onUse: (Int) -> Void

    private let sidebarBg = Color(red: 0.95, green: 0.956, blue: 0.969)
    private let sidebarBorder = Color(red: 0.867, green: 0.882, blue: 0.906)

    /// Countdown as minutes + seconds (hours when needed); [seconds] is wall-time remaining.
    private func formatRegenCountdown(seconds: TimeInterval) -> String {
        let s = max(0, Int(ceil(seconds)))
        if s <= 0 { return "0s" }
        let sec = s % 60
        let m = (s % 3600) / 60
        let h = s / 3600
        if h > 0 { return "\(h)h \(m)m \(sec)s" }
        if m > 0 { return "\(m)m \(sec)s" }
        return "\(sec)s"
    }

    var body: some View {
        VStack(spacing: 0) {
            if state.antiGravEffectActive {
                VStack(spacing: 3) {
                    Text("Active")
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(.secondary)
                    Text(formatRegenCountdown(seconds: state.antiGravEffectRemaining))
                        .font(.system(size: 14, weight: .bold, design: .rounded))
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                        .minimumScaleFactor(0.65)
                        .foregroundStyle(.white)
                        .monospacedDigit()
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(
                            Color(red: 0.008, green: 0.467, blue: 0.741),
                            in: RoundedRectangle(cornerRadius: 10)
                        )
                }
                .padding(.top, 6)
            }
            VStack(spacing: 8) {
                Spacer(minLength: 0)
                // Fill (3), row×1 (6), row band (7), −4 (5), −1 (4), Undo (2), 75% (1), 33% (0).
                ForEach([3, 6, 7, 5, 4, 2, 1, 0], id: \.self) { slotIndex in
                    let slot = state.specialItemSlots[slotIndex]
                    let onCooldown = slot.cooldownRemaining > 0
                    let floodPicking = state.floodFillPickingActive
                    let floodSlot = slot.kind == .floodFill
                    let singleRowArmed = state.rowRemovePickSingleArmed
                    let bandRowArmed = state.rowRemovePickBandArmed
                    let singlePickSlot = slot.kind == .rowRemovePickSingle
                    let bandPickSlot = slot.kind == .rowRemovePickBand
                    let antiGravBlocked =
                        state.antiGravEffectActive
                        && (slot.kind == .antiGravityLight || slot.kind == .antiGravityHeavy)
                    let undoBlocked = slot.kind == .undoLastLock && !state.undoLastLockAvailable
                    let canTap =
                        enabled && !state.isGameOver && !state.celebrationActive
                        && (
                            (floodPicking && floodSlot)
                                || (singleRowArmed && singlePickSlot)
                                || (bandRowArmed && bandPickSlot)
                                || (
                                    !floodPicking && !singleRowArmed && !bandRowArmed
                                        && !(floodSlot && onCooldown)
                                        && !(singlePickSlot && onCooldown)
                                        && !(bandPickSlot && onCooldown)
                                        && !antiGravBlocked
                                        && !undoBlocked
                                        && !onCooldown
                                )
                        )
                    Button {
                        onUse(slotIndex)
                    } label: {
                        ZStack {
                            SpecialItemSlotIcon(kind: slot.kind)
                                .frame(width: 52, height: 52)
                            if onCooldown {
                                RoundedRectangle(cornerRadius: 12)
                                    .fill(Color.black.opacity(0.42))
                                Text(formatRegenCountdown(seconds: slot.cooldownRemaining))
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .multilineTextAlignment(.center)
                                    .lineLimit(2)
                                    .minimumScaleFactor(0.55)
                            }
                        }
                        .frame(width: 52, height: 52)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    }
                    .buttonStyle(.plain)
                    .disabled(!canTap)
                    .opacity(canTap ? 1 : (onCooldown ? 1 : 0.45))
                }
            }
            .frame(maxHeight: .infinity)
        }
        .frame(width: 88)
        .padding(.horizontal, 6)
        .padding(.vertical, 8)
        .background(sidebarBg)
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .overlay(
            RoundedRectangle(cornerRadius: 10)
                .stroke(sidebarBorder, lineWidth: 1)
        )
        .padding(.leading, 6)
    }
}

// MARK: - Icons

private extension SpecialItemKind {
    var gravityReductionLabel: String {
        switch self {
        case .antiGravityLight: return "33%"
        case .antiGravityHeavy: return "75%"
        case .undoLastLock, .floodFill, .removeBottom1Row, .removeBottom4Rows, .rowRemovePickSingle,
            .rowRemovePickBand:
            return ""
        }
    }
}

private struct SpecialItemSlotIcon: View {
    let kind: SpecialItemKind

    var body: some View {
        switch kind {
        case .undoLastLock:
            UndoLastLockItemIcon()
        case .floodFill:
            FloodFillItemIcon()
        case .rowRemovePickSingle:
            RowRemovePickSingleItemIcon()
        case .rowRemovePickBand:
            RowRemovePickBandItemIcon()
        case .removeBottom1Row:
            BottomStripRowsIcon(rowCount: 1)
        case .removeBottom4Rows:
            BottomStripRowsIcon(rowCount: 4)
        case .antiGravityLight, .antiGravityHeavy:
            AntiGravItemIcon(kind: kind)
        }
    }
}

private struct BottomStripRowsIcon: View {
    let rowCount: Int

    var body: some View {
        let n = rowCount == 1 ? 1 : 4
        let label = rowCount == 1 ? "−1" : "−4"
        ZStack(alignment: .bottom) {
            Canvas { context, size in
                let w = size.width
                let h = size.height
                let pad = min(w, h) * 0.08
                let tile = Path(
                    roundedRect: CGRect(x: pad, y: pad, width: w - 2 * pad, height: h - 2 * pad),
                    cornerRadius: w * 0.18
                )
                context.fill(tile, with: .color(Color(red: 0.149, green: 0.196, blue: 0.22)))
                let rowH = (h - 2 * pad - pad * 0.5) / (CGFloat(n) + max(CGFloat(n - 1), 0) * 0.28 + 1)
                let gap = rowH * 0.28
                let left = pad + w * 0.1
                let barW = w - 2 * pad - w * 0.2
                let totalStack = CGFloat(n) * rowH + max(CGFloat(n - 1), 0) * gap
                var y = h - pad - totalStack + rowH * 0.15
                for i in 0 ..< n {
                    let rect = CGRect(x: left, y: y, width: barW, height: max(rowH, 4))
                    context.fill(
                        Path(roundedRect: rect, cornerRadius: rowH * 0.22),
                        with: .color(Color(red: 0.94, green: 0.33, blue: 0.31).opacity(1 - Double(i) * 0.07)))
                    y += rowH + gap
                }
            }
            Text(label)
                .font(.system(size: 9, weight: .bold))
                .foregroundStyle(.white)
                .padding(.horizontal, 5)
                .padding(.vertical, 1)
                .background(Color.black.opacity(0.78), in: RoundedRectangle(cornerRadius: 3))
                .padding(.bottom, 3)
        }
    }
}

private struct RowRemovePickSharedIcon: View {
    let stripeCount: Int
    let bottomLabel: String

    var body: some View {
        ZStack(alignment: .bottom) {
            Canvas { context, size in
                let w = size.width
                let h = size.height
                let pad = min(w, h) * 0.08
                let tile = Path(
                    roundedRect: CGRect(x: pad, y: pad, width: w - 2 * pad, height: h - 2 * pad),
                    cornerRadius: w * 0.18
                )
                context.fill(tile, with: .color(Color(red: 0.149, green: 0.196, blue: 0.22)))
                let n = max(1, stripeCount)
                let x0 = pad + w * 0.14
                let bw = w - 2 * pad - w * 0.28
                let gap = h * 0.016
                let stackH = h * 0.4
                let rowH = max(3, (stackH - gap * CGFloat(max(0, n - 1))) / CGFloat(n))
                var y = h - pad - h * 0.11 - CGFloat(n) * rowH - CGFloat(max(0, n - 1)) * gap
                for i in 0 ..< n {
                    let rect = CGRect(x: x0, y: y, width: bw, height: rowH)
                    context.fill(
                        Path(roundedRect: rect, cornerRadius: rowH * 0.22),
                        with: .color(Color(red: 1, green: 0.72, blue: 0.31).opacity(1 - Double(i) * 0.07)))
                    y += rowH + gap
                }
                let cx = w * 0.5
                let cy = h * 0.26
                let rr = min(w, h) * 0.065
                let sight = Path(ellipseIn: CGRect(x: cx - rr, y: cy - rr, width: rr * 2, height: rr * 2))
                context.fill(sight, with: .color(Color(red: 0.51, green: 0.83, blue: 0.98)))
                context.stroke(sight, with: .color(Color.white.opacity(0.85)), lineWidth: max(2, w * 0.028))
            }
            Text(bottomLabel)
                .font(.system(size: 8, weight: .bold))
                .foregroundStyle(.white)
                .padding(.horizontal, 3)
                .padding(.vertical, 1)
                .background(Color.black.opacity(0.78), in: RoundedRectangle(cornerRadius: 3))
                .padding(.bottom, 3)
        }
    }
}

private struct RowRemovePickSingleItemIcon: View {
    var body: some View {
        RowRemovePickSharedIcon(stripeCount: 1, bottomLabel: "×1")
    }
}

private struct RowRemovePickBandItemIcon: View {
    var body: some View {
        RowRemovePickSharedIcon(stripeCount: 4, bottomLabel: "1+3")
    }
}

private struct FloodFillItemIcon: View {
    var body: some View {
        ZStack(alignment: .bottom) {
            Canvas { context, size in
                let w = size.width
                let h = size.height
                let pad = min(w, h) * 0.08
                let tile = Path(
                    roundedRect: CGRect(x: pad, y: pad, width: w - 2 * pad, height: h - 2 * pad),
                    cornerRadius: w * 0.18
                )
                context.fill(tile, with: .color(Color(red: 0.149, green: 0.196, blue: 0.22)))
                let fillCol = Color(red: 0.4, green: 0.733, blue: 0.415)
                var lip = Path()
                lip.move(to: CGPoint(x: w * 0.32, y: h * 0.38))
                lip.addLine(to: CGPoint(x: w * 0.72, y: h * 0.38))
                lip.addLine(to: CGPoint(x: w * 0.68, y: h * 0.62))
                lip.addLine(to: CGPoint(x: w * 0.36, y: h * 0.62))
                lip.closeSubpath()
                context.fill(lip, with: .color(fillCol))
                context.stroke(lip, with: .color(Color.white.opacity(0.35)), lineWidth: w * 0.04)
                var stem = Path()
                stem.move(to: CGPoint(x: w * 0.5, y: h * 0.28))
                stem.addLine(to: CGPoint(x: w * 0.5, y: h * 0.42))
                context.stroke(stem, with: .color(fillCol.opacity(0.9)), lineWidth: w * 0.055)
            }
            Text("Fill")
                .font(.system(size: 8, weight: .bold))
                .foregroundStyle(.white)
                .padding(.horizontal, 4)
                .padding(.vertical, 1)
                .background(Color.black.opacity(0.78), in: RoundedRectangle(cornerRadius: 3))
                .padding(.bottom, 3)
        }
    }
}

/// Shared anti-gravity artwork; [kind] only selects the reduction badge (33% vs 75%).
private struct AntiGravItemIcon: View {
    let kind: SpecialItemKind

    var body: some View {
        ZStack(alignment: .bottom) {
            Canvas { context, size in
                drawAntiGravShared(context: context, size: size)
            }
            Text(kind.gravityReductionLabel)
                .font(.system(size: 9, weight: .bold))
                .foregroundStyle(.white)
                .padding(.horizontal, 4)
                .padding(.vertical, 1)
                .background(Color(red: 0, green: 0, blue: 0).opacity(0.78), in: Capsule())
                .padding(.bottom, 3)
        }
    }

    private func drawAntiGravShared(context: GraphicsContext, size: CGSize) {
        let w = size.width
        let h = size.height
        let pad = min(w, h) * 0.08
        let tile = Path(
            roundedRect: CGRect(x: pad, y: pad, width: w - 2 * pad, height: h - 2 * pad),
            cornerRadius: w * 0.18
        )
        context.fill(tile, with: .color(Color(red: 0.149, green: 0.196, blue: 0.22)))

        let blockCyan = Color(red: 0.15, green: 0.78, blue: 0.85)
        let blockHi = Color(red: 0.698, green: 0.922, blue: 0.949)
        let streakCol = Color(red: 0.5, green: 0.87, blue: 0.92).opacity(0.4)
        let cell = w * 0.095
        let gap = cell * 0.18
        let step = cell + gap
        let ox = w * 0.5 - step * 0.5
        let oy = h * 0.42
        let streakXs: [CGFloat] = [w * 0.28, w * 0.42, w * 0.58, w * 0.72]
        for sx in streakXs {
            var seg = Path()
            seg.move(to: CGPoint(x: sx, y: h * 0.2))
            seg.addLine(to: CGPoint(x: sx, y: oy - gap))
            context.stroke(seg, with: .color(streakCol), lineWidth: w * 0.028)
        }
        func miniMino(_ left: CGFloat, _ top: CGFloat) {
            let rr = cell * 0.22
            let r = CGRect(x: left, y: top, width: cell, height: cell)
            context.fill(
                Path(roundedRect: r, cornerRadius: rr),
                with: .color(blockCyan))
            let gloss = CGRect(x: left + cell * 0.08, y: top + cell * 0.08, width: cell * 0.35, height: cell * 0.28)
            context.fill(
                Path(roundedRect: gloss, cornerRadius: cell * 0.12),
                with: .color(blockHi.opacity(0.35)))
            context.stroke(
                Path(roundedRect: r, cornerRadius: rr),
                with: .color(Color.white.opacity(0.55)),
                lineWidth: w * 0.018)
        }
        for dr in 0 ..< 2 {
            for dc in 0 ..< 2 {
                miniMino(ox + CGFloat(dc) * step, oy + CGFloat(dr) * step)
            }
        }
        let gOff = step * 0.85
        for dr in 0 ..< 2 {
            for dc in 0 ..< 2 {
                let gl = ox + CGFloat(dc) * step
                let gt = oy + CGFloat(dr) * step - gOff
                let rr = cell * 0.22
                context.stroke(
                    Path(roundedRect: CGRect(x: gl, y: gt, width: cell, height: cell), cornerRadius: rr),
                    with: .color(blockCyan.opacity(0.22)),
                    lineWidth: w * 0.016)
            }
        }
    }
}

private struct UndoLastLockItemIcon: View {
    var body: some View {
        ZStack(alignment: .bottom) {
            Canvas { context, size in
                let w = size.width
                let h = size.height
                let pad = min(w, h) * 0.08
                let tile = Path(
                    roundedRect: CGRect(x: pad, y: pad, width: w - 2 * pad, height: h - 2 * pad),
                    cornerRadius: w * 0.18
                )
                context.fill(tile, with: .color(Color(red: 0.149, green: 0.196, blue: 0.22)))
                var arc = Path()
                arc.move(to: CGPoint(x: w * 0.72, y: h * 0.68))
                arc.addQuadCurve(to: CGPoint(x: w * 0.48, y: h * 0.28), control: CGPoint(x: w * 0.72, y: h * 0.38))
                arc.addQuadCurve(to: CGPoint(x: w * 0.22, y: h * 0.42), control: CGPoint(x: w * 0.28, y: h * 0.22))
                context.stroke(arc, with: .color(Color(red: 1, green: 0.72, blue: 0.31)), lineWidth: w * 0.065)
                var tip = Path()
                tip.move(to: CGPoint(x: w * 0.22, y: h * 0.42))
                tip.addLine(to: CGPoint(x: w * 0.16, y: h * 0.36))
                tip.addLine(to: CGPoint(x: w * 0.14, y: h * 0.48))
                tip.closeSubpath()
                context.fill(tip, with: .color(Color(red: 1, green: 0.72, blue: 0.31)))
            }
            Text("Undo")
                .font(.system(size: 8, weight: .bold))
                .foregroundStyle(.white)
                .padding(.horizontal, 3)
                .padding(.vertical, 1)
                .background(Color.black.opacity(0.78), in: RoundedRectangle(cornerRadius: 3))
                .padding(.bottom, 3)
        }
    }
}
