# Connect technical guide

## Build and tests

Use JDK 17, Android SDK 35 and Gradle 8.9 (the workflow configures its build environment). From the repository root:

```sh
gradle --no-daemon :app:lintDebug :app:testDebugUnitTest :app:assembleDebug
```

Debug artifacts are development builds. Use a published signed APK for in-place upgrades; reinstalling with a different signature may remove local application data.

## Pairing and operation

Open Connect in Launcher and start its local HTTPS server. Scan the displayed QR code or supply the HTTPS origin, certificate fingerprint and short-lived pairing secret manually. Approve access on the desktop. If connection fails, check LAN reachability, private-network firewall settings and whether the server is running. Do not bypass fingerprint checks. Forget and pair again when the saved endpoint or certificate changes. Revoke a device from Launcher to remove its access.

See [API v1](api-v1.md), [1.0.2 redesign](redesign-1.0.2.md) and the [ecosystem contracts](https://github.com/Made-by-One/Made-by-One.github.io/tree/main/spec). Android 1.0.2 supports the additional game identity/version and active mod profile fields provided by Launcher 2.0. Workmods configuration stays on the PC. No internet relay is included.

## Release process

The [Android workflow](../.github/workflows/android.yml) runs lint, tests and a build. Stable release APKs require the persistent signing key supplied through the repository secret `DEVERS_SIGNING_CONFIG`. It contains keystore_base64, keystore_password, key_alias and key_password. Never commit the keystore or credentials. Back up the signing key securely.

The current workflow builds version 1.0.2 with an increasing run-number version code, verifies the APK's signing certificate and manifest, and publishes the APK and SHA-256 checksums on an authorized main release commit. Review the current workflow before any future version change; do not overwrite existing release tags.

The updater uses GitHub's latest stable release and hands installation to Android for confirmation. Physical upgrade, pairing and remote-control acceptance testing for 1.0.2 remains separate from the automated CI checks.

The [previous README](reference/README.md) preserves the older setup and release instructions for historical reference.
