# Devers Connect 1.0 / Launcher 1.9 release scope

Feature freeze: prioritize reliability and usability of existing local-network features. No new ecosystem modules before release.

## Required acceptance gates
- Pair via QR and PC approval; persist credentials securely; revoke access; reject wrong certificate.
- Reconnect after both apps restart and LAN address changes, without re-pairing.
- Library search, favorites, playtime, covers, offline cache; refresh changed covers; clear data on disconnect.
- Remote launch and extraction progress/cancellation with accurate outcomes.
- Opt-in Android notifications for extraction outcomes and updates; document background delivery limits and test permission denial.
- Eight languages, light/dark/system themes, clear loading/error/offline states.
- Manual/automatic update check and convenient Android package installation with OS confirmation.
- Stable signing key, increasing version codes, non-debug release APK; verify upgrade preserves data.
- CI lint/tests/build plus physical Android and desktop integration smoke tests. Verify Windows/Linux/macOS Launcher builds. No stable tag until gates pass.

## Deferred
Multi-PC, Wake-on-LAN, widgets, expanded notification history, hardware monitoring (Devers Live), cloud accounts/sync, internet remote control. Continuous background notification delivery is deferred unless a reliable battery-conscious implementation is validated before release.

Signing secrets are an external prerequisite; never commit them. Existing debug installs may require one final uninstall when switching signing identity.
