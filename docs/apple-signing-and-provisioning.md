# Apple Signing, Provisioning, Entitlements & Hardware Guide

## 1. Required Hardware & Toolchain
- **Host OS:** macOS 14 (Sonoma) or newer on Apple Silicon or Intel Mac.
- **IDE & CLI:** Xcode 15.4+ (with iOS 16+ / iPadOS 16+ SDKs), `xcodegen` (`brew install xcodegen`) to generate `HelloMusic.xcodeproj` from [project.yml](file:///c:/PROJECTSS/hello%20music/artwork/project.yml).
- **Testing Hardware:** Physical iPhone (iOS 16+), iPad (iPadOS 16+), and CarPlay head unit or Xcode CarPlay Simulator.

## 2. Apple Developer Account & Certificates
1. Enroll in the **Apple Developer Program** (required for physical device distribution, TestFlight, App Store, and CarPlay entitlements).
2. In Xcode → **Settings → Accounts**, sign in and manage:
   - **Apple Development** certificate (for local device debugging).
   - **Apple Distribution** certificate (for TestFlight / App Store / macOS notarization).
3. Update `PRODUCT_BUNDLE_IDENTIFIER` in [project.yml](file:///c:/PROJECTSS/hello%20music/artwork/project.yml) to your registered App ID.

## 3. Entitlements & Capabilities ([HelloMusic.entitlements](file:///c:/PROJECTSS/hello%20music/artwork/HelloMusic.entitlements))
- **Background Modes (`UIBackgroundModes: audio`):** Configured in [Info.plist](file:///c:/PROJECTSS/hello%20music/artwork/Info.plist); enables background playback, Control Center (`MPNowPlayingInfoCenter`), and lock-screen scrubbing (`MPRemoteCommandCenter`).
- **CarPlay Audio (`com.apple.developer.carplay-audio`):** Requires explicit approval from Apple via the CarPlay Entitlement Request portal before provisioning profiles can include it. For simulator/local testing without CarPlay approval, temporarily remove the entitlement key from `HelloMusic.entitlements` and re-generate with `xcodegen generate`.

## 4. macOS Desktop Packaging (Tauri v2)
- Use [tauri.macos.conf.json](file:///c:/PROJECTSS/hello%20music/web/src-tauri/tauri.macos.conf.json) on macOS:
  ```bash
  cd web/src-tauri
  cargo tauri build --config tauri.macos.conf.json
  ```
- For public distribution outside the Mac App Store, sign with a **Developer ID Application** certificate and notarize via `xcrun notarytool`.

## 5. Verification Rule
An iOS, iPadOS, or macOS build is **never** marked verified unless `xcodebuild` / `cargo tauri build` has executed and succeeded on a macOS host.
