import SwiftUI

/// One row in a `LiquidMorphMenu`.
struct LiquidMenuItem: Identifiable {
    let id = UUID()
    let title: String
    var subtitle: String? = nil
    let systemImage: String
    var role: ButtonRole? = nil
    let action: () -> Void
}

/// A round glass button that morphs into a glass menu panel and back.
///
/// On iOS 26 and later the two states share one Liquid Glass shape
/// (`GlassEffectContainer` + `glassEffectID`), so the circle visibly stretches
/// into the panel. On earlier systems it falls back to a material background
/// with `matchedGeometryEffect`.
///
/// `edge` says which corner the button sits in. Place the menu with the
/// matching alignment so the panel grows away from that corner, for example:
///
///     content.overlay(alignment: .topTrailing) {
///         LiquidMorphMenu(systemImage: "square.and.arrow.up", items: items).padding()
///     }
struct LiquidMorphMenu: View {
    let systemImage: String
    let items: [LiquidMenuItem]
    var edge: VerticalEdge = .top
    var tint: Color? = nil
    var cornerRadius: CGFloat = 32
    var panelWidth: CGFloat = 300

    @State private var expanded = false
    @Namespace private var namespace
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private let glassID = "liquid-morph-menu"
    private let buttonSize: CGFloat = 56

    var body: some View {
        if #available(iOS 26.0, *) {
            glassBody
        } else {
            materialBody
        }
    }

    // MARK: Liquid Glass (iOS 26+)

    @available(iOS 26.0, *)
    private var glass: Glass {
        if let tint { return Glass.regular.tint(tint).interactive() }
        return Glass.regular.interactive()
    }

    @available(iOS 26.0, *)
    private var glassBody: some View {
        GlassEffectContainer(spacing: 24) {
            ZStack(alignment: corner) {
                if expanded {
                    panel
                        .glassEffect(glass, in: .rect(cornerRadius: cornerRadius))
                        .glassEffectID(glassID, in: namespace)
                } else {
                    trigger
                        .glassEffect(glass, in: .circle)
                        .glassEffectID(glassID, in: namespace)
                }
            }
        }
    }

    // MARK: Material fallback (iOS 16–25)

    private var materialBody: some View {
        ZStack(alignment: corner) {
            if expanded {
                panel
                    .background {
                        RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                            .fill(.ultraThinMaterial)
                            .matchedGeometryEffect(id: glassID, in: namespace)
                    }
            } else {
                trigger
                    .background {
                        Circle()
                            .fill(.ultraThinMaterial)
                            .matchedGeometryEffect(id: glassID, in: namespace)
                    }
            }
        }
        .shadow(color: .black.opacity(0.15), radius: 12, y: 6)
    }

    // MARK: Shared pieces

    private var corner: Alignment { edge == .top ? .topTrailing : .bottomTrailing }
    private var unitCorner: UnitPoint { edge == .top ? .topTrailing : .bottomTrailing }

    private var animation: Animation {
        reduceMotion
            ? .easeInOut(duration: 0.2)
            : .spring(response: 0.45, dampingFraction: 0.72)
    }

    private func toggle() {
        withAnimation(animation) { expanded.toggle() }
    }

    private var contentTransition: AnyTransition {
        reduceMotion
            ? .opacity
            : .opacity.combined(with: .scale(scale: 0.6, anchor: unitCorner))
    }

    private var trigger: some View {
        Button(action: toggle) {
            Image(systemName: systemImage)
                .font(.title3.weight(.semibold))
                .frame(width: buttonSize, height: buttonSize)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .foregroundColor(.primary)
        .accessibilityLabel("Open menu")
        .transition(contentTransition)
    }

    private var panel: some View {
        VStack(alignment: .leading, spacing: 0) {
            if edge == .top { closeRow }
            VStack(alignment: .leading, spacing: 4) {
                ForEach(items) { item in row(item) }
            }
            .padding(.horizontal, 10)
            if edge == .bottom { closeRow }
        }
        .padding(.vertical, 6)
        .frame(width: panelWidth)
        .transition(contentTransition)
    }

    private func row(_ item: LiquidMenuItem) -> some View {
        Button {
            toggle()
            item.action()
        } label: {
            HStack(spacing: 14) {
                Image(systemName: item.systemImage)
                    .font(.title3.weight(.medium))
                    .frame(width: 48, height: 48)
                    .background(Circle().fill(Color.white))
                    .foregroundColor(item.role == .destructive ? .red : .black)
                VStack(alignment: .leading, spacing: 2) {
                    Text(item.title)
                        .font(.headline)
                        .foregroundColor(item.role == .destructive ? .red : .primary)
                    if let subtitle = item.subtitle {
                        Text(subtitle)
                            .font(.subheadline)
                            .foregroundColor(.secondary)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(.vertical, 8)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    // The close button sits exactly where the trigger was, so the morph reads
    // as the button growing into the panel.
    private var closeRow: some View {
        HStack {
            Spacer()
            Button(action: toggle) {
                Image(systemName: "xmark")
                    .font(.title3.weight(.semibold))
                    .frame(width: buttonSize, height: buttonSize)
                    .contentShape(Circle())
            }
            .buttonStyle(.plain)
            .foregroundColor(.primary)
            .accessibilityLabel("Close menu")
        }
        .padding(.horizontal, 0)
    }
}

#if DEBUG
struct LiquidMorphMenu_Previews: PreviewProvider {
    static var previews: some View {
        ZStack {
            LinearGradient(
                colors: [.purple, .pink, .orange],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            .ignoresSafeArea()

            ScrollView {
                VStack(spacing: 12) {
                    ForEach(0..<20) { i in
                        RoundedRectangle(cornerRadius: 16)
                            .fill(Color.white.opacity(0.25))
                            .frame(height: 64)
                            .overlay(Text("Song \(i + 1)").foregroundColor(.white))
                    }
                }
                .padding()
            }
        }
        .overlay(alignment: .topTrailing) {
            LiquidMorphMenu(systemImage: "square.and.arrow.up", items: [
                LiquidMenuItem(title: "Send", subtitle: "Share this song with a friend", systemImage: "paperplane.fill") {},
                LiquidMenuItem(title: "Play Next", subtitle: "Put it at the top of the queue", systemImage: "arrow.triangle.2.circlepath") {},
                LiquidMenuItem(title: "Download", subtitle: "Keep it for offline listening", systemImage: "arrow.down") {},
                LiquidMenuItem(title: "Remove", subtitle: "Delete it from your library", systemImage: "trash", role: .destructive) {},
            ])
            .padding(24)
        }
    }
}
#endif
