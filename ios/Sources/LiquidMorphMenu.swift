import SwiftUI

/// One row in a `LiquidMorphMenu`.
struct LiquidMenuItem: Identifiable {
    let id = UUID()
    let title: String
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
/// Place it with a bottom-trailing alignment so the panel grows up and to the
/// left from the button, for example:
///
///     content.overlay(alignment: .bottomTrailing) {
///         LiquidMorphMenu(systemImage: "ellipsis", items: items).padding()
///     }
struct LiquidMorphMenu: View {
    let systemImage: String
    let items: [LiquidMenuItem]
    var tint: Color? = nil
    var cornerRadius: CGFloat = 28
    var panelWidth: CGFloat = 240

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
            ZStack(alignment: .bottomTrailing) {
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
        ZStack(alignment: .bottomTrailing) {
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
            : .opacity.combined(with: .scale(scale: 0.6, anchor: .bottomTrailing))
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
        VStack(alignment: .leading, spacing: 2) {
            ForEach(items) { item in
                Button {
                    toggle()
                    item.action()
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: item.systemImage)
                            .frame(width: 24)
                        Text(item.title)
                        Spacer(minLength: 0)
                    }
                    .font(.body.weight(.medium))
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .foregroundColor(item.role == .destructive ? .red : .primary)
            }

            // The close button sits exactly where the trigger was, so the
            // morph reads as the button growing into the panel.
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
        }
        .padding(.top, 8)
        .padding(.horizontal, 6)
        .frame(width: panelWidth)
        .transition(contentTransition)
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
        .overlay(alignment: .bottomTrailing) {
            LiquidMorphMenu(systemImage: "ellipsis", items: [
                LiquidMenuItem(title: "Play Next", systemImage: "text.line.first.and.arrowtriangle.forward") {},
                LiquidMenuItem(title: "Add to Queue", systemImage: "text.line.last.and.arrowtriangle.forward") {},
                LiquidMenuItem(title: "Share", systemImage: "square.and.arrow.up") {},
                LiquidMenuItem(title: "Remove", systemImage: "trash", role: .destructive) {},
            ])
            .padding(24)
        }
    }
}
#endif
