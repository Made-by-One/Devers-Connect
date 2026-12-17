# Devers Connect 1.0.2 — redesign work in progress

## First implementation
- Material 3 light/dark/system palettes, persisted accent presets and arbitrary six-digit HEX color, contrast-adjusted accent.
- Glass-style translucent cards over a decorative blurred background (Android 12+); radial-gradient fallback and an opaque-card toggle.
- Library: adaptive lazy grid/list, favorites and running filters, name/playtime/recent sorting, retained search, dedicated details screen, accessible favorite controls.
- Home: favorite and recent shelves (last_played if available), operation progress. Offline read-only behavior.
- Device status and confirmations for local reset, revoke and game stop.
- Localized new labels across all eight existing language resources. Network client, session vault, pinning and API remain unchanged.

## Before release
Run Android lint, unit tests and debug build in CI; verify actual Android-to-launcher behavior with 1.0.1 upgrade, small and large displays, both themes, all accent options, font scaling, offline cache, QR approval and failure, operation cancellation, actual launch result, signing continuity. Verify localization by native speakers. No release tag or stable publishing in this PR.

## Follow-up
Pinned game action bar, event history and Android shortcuts/widgets, more connection diagnostics, UI state/repository separation, multi-PC, Wake-on-LAN, Devers Live and internet control. Backend-dependent features require separate Launcher work and security review. Do not expose fictional capabilities.

## Theme and interaction polish
Explicit foreground roles for transparent Scaffold, navigation and custom Canvas icons; full neutral Material 3 surface palette; theme-aware black/white accents; status/navigation bar icon appearance. Press motion for cards/buttons/chips/switches; screen entrance, cover fade-in, manual pairing expansion and animated progress. Contrast unit tests. Verify physical-device rendering, keyboard, reduced animation settings, and touch behavior before stable release.
