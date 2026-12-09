<p align="center">
  <img src="https://github.com/Made-by-One/Made-by-One.github.io/blob/main/data/Devers.png?raw=true" alt="Devers logo" width="112">
</p>

<h1 align="center">✦ Devers Connect</h1>
<p align="center">Your Devers ecosystem, connected.</p>
<p align="center">
  <img src="https://img.shields.io/badge/platform-Android-white" alt="Android">
  <a href="https://github.com/Made-by-One/Devers-Connect/actions/workflows/android.yml"><img src="https://github.com/Made-by-One/Devers-Connect/actions/workflows/android.yml/badge.svg?branch=main" alt="Android build"></a>
  <a href="https://github.com/Made-by-One/Devers-Connect/releases"><img src="https://img.shields.io/github/v/release/Made-by-One/Devers-Connect?color=white" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-lightgrey" alt="MIT"></a>
</p>

Devers Connect is the Android companion for [Devers Launcher](https://github.com/Made-by-One/Devers-Launcher). It pairs with a desktop launcher over a local network and lets you browse your game library, manage favorites, request game launches and follow supported operations from your phone.

> **Development preview.** The app and the Devers Connect API are still under active development. The API v1 document is a draft contract, not a released protocol. A successful CI build does not replace testing with a real Android device and desktop installation. Do not treat development APKs as stable releases.

## What it does

| Area | Capabilities |
| --- | --- |
| Pairing | Scan a desktop QR code or enter the HTTPS address, certificate fingerprint and pairing secret manually. Approve the phone on the desktop. |
| Secure connection | HTTPS with certificate fingerprint pinning. Pairing secrets are short-lived; desktop approval is required. |
| Home | Connection status and a quick route into the paired desktop's library. |
| Library | Browse and search games, filter favorites, refresh the library, open game details and manage favorite status. |
| Game controls | Request a game launch or stop a running game where the desktop API supports it. |
| Operations | View supported extraction/launch operation states and request cancellation. |
| Notifications | Optional notifications for supported game and operation events. Background monitoring requires the relevant Android permission and an active paired connection. |
| Settings | System/dark/light appearance, language selection, notification preferences and automatic/manual update checks. |
| Updates | Check GitHub Releases, download an available APK and hand it to Android's package installer. Android still requires the user to confirm installation. |

The interface follows Devers' restrained monochrome visual identity, with rounded surfaces and a four-section bottom navigation: Home, Library, Devices and Settings.

## Screenshots

Screenshots will be added here after the current interface has been captured and reviewed on a physical Android device. The repository does not yet contain verified release screenshots.

## Download and install

### Latest stable release

When a stable version is published, download the APK from [GitHub Releases](https://github.com/Made-by-One/Devers-Connect/releases).

No stable v1.0.0 release is claimed by this development branch yet. The release tag uses semantic versioning (`v1.0.0`) so the in-app updater can compare it correctly.

### Development build

1. Open [Android GitHub Actions](https://github.com/Made-by-One/Devers-Connect/actions/workflows/android.yml).
2. Select the latest successful run on `main`.
3. Download the `Devers-Connect-development-debug` artifact.
4. Extract the APK and install it on your Android device.

Development artifacts may expire and may not be signed with the permanent release key if the repository signing secret is not configured. APKs signed with different keys cannot update one another in place; Android may require uninstalling the previous app. Uninstalling can remove local app data.

For normal updates, install builds signed with the same persistent release key. Android displays its own installation confirmation; Devers Connect does not silently install APKs.

## Connect to Devers Launcher

1. Install and open Devers Launcher on your computer.
2. Open the launcher's **Devers Connect** page and start the local HTTPS server.
3. Keep the phone and computer on a network that permits devices to communicate with each other. Guest Wi-Fi and client isolation can block local connections.
4. In Devers Connect, choose **Scan QR code** and scan the QR code shown by the launcher.
5. Approve the pending phone in the desktop pairing window.
6. Once paired, open **Library** to browse the games available from that computer.

If QR scanning is unavailable, use manual setup. Enter the HTTPS address, SHA-256 certificate fingerprint and pairing secret shown by the desktop. Compare the fingerprint with the value displayed on the computer before pairing.

### Recovering a saved pairing

The app keeps the paired desktop's HTTPS origin, certificate fingerprint and token across app restarts. A temporary server stop or LAN interruption should leave the saved pairing intact; the app retries the saved endpoint when it becomes reachable again. If the desktop's LAN address or certificate changes, open **Settings → Saved computer → Forget computer and pair again**, then scan a fresh QR code from the launcher. This local reset is available even when the desktop is offline and does not require the old server to respond. If you choose **Revoke** while online, the desktop also invalidates the device token.

### Troubleshooting

- **Connection timeout:** confirm that both devices are on the same reachable LAN, the address uses the computer's active Wi-Fi/Ethernet IPv4 interface, the HTTPS server is running, and Windows Firewall allows the launcher on private networks.
- **Certificate fingerprint mismatch:** generate/show the current pairing QR again and scan it; do not bypass certificate verification or accept an unexpected fingerprint.
- **Approval pending:** approve the phone on the desktop before polling pairing status.
- **Device revoked:** the app clears its session when the desktop reports an unauthorized request. Pair the phone again.
- **Can't install an update:** Android may require permission for Devers Connect to install unknown apps. The new APK must also be signed with the same key as the installed app.

## Language and appearance

The app includes English, Russian, Ukrainian, German, French, Spanish, Portuguese and Chinese translations. **System language** is selected by default. If the device language is not supported, the interface falls back to English. Users can choose a supported language manually in Settings.

Appearance can follow the system setting or be set to dark or light mode.

## Security model

- HTTPS is required; cleartext traffic is disabled in the Android manifest.
- The app pins the desktop certificate fingerprint before sending pairing credentials.
- Pairing uses a short-lived secret and explicit desktop approval.
- The desktop stores hashes of bearer tokens; the Android app protects its session token using Android Keystore-backed encryption.
- Revoking a paired device invalidates subsequent authenticated requests and event connections.
- The desktop server is disabled by default and binds to a user-selected LAN interface. It does not configure router port forwarding.
- The API does not expose arbitrary shell commands or filesystem paths.

Only pair with computers you trust. A certificate fingerprint is a trust decision: compare it with the desktop display, and never disable verification to work around a connection problem.

**Network scope:** the current implementation is designed for local-network connections. Internet relay, TURN infrastructure and guaranteed cross-network P2P connectivity are not currently provided.

See [API v1 draft](docs/api-v1.md) for the transport, pairing flow, endpoints and security contract.

## Build from source

### Requirements

- Android Studio or a compatible Gradle environment.
- JDK 17.
- Android SDK 35.
- Gradle 8.9 (the workflow installs this version).

Clone the repository:

```bash
git clone --branch main https://github.com/Made-by-One/Devers-Connect.git
cd Devers-Connect
```

Build and test the development variant:

```bash
gradle --no-daemon :app:lintDebug :app:testDebugUnitTest :app:assembleDebug
```

The APK is written to:

```text
app/build/outputs/apk/debug/
```

## CI and release process

GitHub Actions runs the Android lint, unit-test and debug-APK tasks on pushes to `main` and pull requests. Successful push builds upload a `Devers-Connect-development-debug` artifact. When persistent signing is configured, a push also uploads `Devers-Connect-main-release` with version name `1.0.0-dev`; this is a signed development build, not a stable release. Manual candidate builds use `1.0.0-rc`, while the published release uses `1.0.0`, so the in-app updater can offer the stable release to development/candidate installs.

### Persistent Android signing

Release and update APKs must use the same persistent signing key. The workflow reads one repository Actions secret:

`DEVERS_SIGNING_CONFIG`

Its value is a JSON object with these fields:

```json
{
  "keystore_base64": "BASE64_ENCODED_KEYSTORE",
  "keystore_password": "KEYSTORE_PASSWORD",
  "key_alias": "KEY_ALIAS",
  "key_password": "KEY_PASSWORD"
}
```

Create and protect the keystore locally, Base64-encode it, and add the JSON as a repository secret under **Settings → Secrets and variables → Actions**. Never commit the keystore, JSON file or passwords. Keep a secure offline backup: losing the signing key can prevent existing installations from receiving updates.

Without this secret, development builds use temporary debug signing and are not suitable for reliable in-place updates. The v1.0 release workflow refuses to publish unless persistent signing is configured.

### Publish v1.0

A maintainer should first manually run the **Android development build** workflow with `build_1_0_candidate` enabled and `publish_1_0` disabled. This builds and uploads a signed `1.0.0` candidate APK without creating a public stable release. Install and test that exact APK on a physical Android device.

Only after all release gates in the API document are completed should a maintainer manually run the workflow from `main` with both `publish_1_0` and `confirm_device_testing` enabled. The second input explicitly confirms that physical Android-to-desktop tests have passed. Ordinary pushes never publish a stable release. The workflow builds the signed release variant and publishes a direct APK plus SHA-256 checksum as the `v1.0.0` GitHub Release. The tag is not overwritten if it already exists.

Do not publish v1.0.0 until real Android-to-desktop pairing, revocation, TLS pinning, network isolation and packaged-install/update checks have passed.

## Project structure

| Path | Purpose |
| --- | --- |
| `app/src/main` | Android application, resources and manifest |
| `app/src/test` | Android unit tests |
| `docs/api-v1.md` | Draft desktop/mobile API contract |
| `.github/workflows/android.yml` | Android CI, development artifacts and manual release workflow |

## Related projects

- [Devers Launcher](https://github.com/Made-by-One/Devers-Launcher) — desktop game library and local API host.
- [Devers Packer](https://github.com/Made-by-One/Devers-Packer) — package games as DVP files.

## License

[MIT](LICENSE).

<p align="center">Made with ✦ by <strong>Made by One Studio</strong></p>
