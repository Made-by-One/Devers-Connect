# Devers Connect API v1

The ecosystem development branch adds optional fields to v1.
Keep using the opaque game id for every action. Never use catalog_game_id
as a URL identifier. On supported PCs /info advertises catalog.identity
and mods.read. Older clients may ignore all additions. Example game fields:

```json
{"catalog_game_id":"mbo-demo","game_version":"0.1.0","mods":{"enabled_count":1,"profile":"Demo"}}
```

The desktop keeps all mod paths and credentials private. No matching profile
is represented as an empty string. Missing mods means no linked snapshot.
Use the operation_id returned by launch to correlate extraction and session
events. The event id is independently usable for notification deduplication.

## Transport and trust
HTTPS only. Each desktop installation has its own persistent TLS key and certificate. Pairing QR contains the HTTPS origin, SHA-256 certificate fingerprint and a random single-use 128-bit pairing secret (expires after 120 seconds). The client verifies the fingerprint before transmitting any secret; no trust-all TLS mode. Manual pairing requires independently comparing the fingerprint on both screens. The desktop user explicitly approves the pending device. Store only hashes of random 256-bit bearer tokens on the server, and store client tokens using Android Keystore-backed encryption. Revocation invalidates all subsequent requests and event connections. Never log secrets. The HTTPS listener binds only to the selected private LAN IPv4 interface on stable TCP port 52100; no automatic port forwarding. The launcher can restart the listener on application startup when saved paired devices exist and automatic startup is enabled. Fully exiting the launcher stops the listener; closing to the system tray keeps the launcher process and listener alive. Certificate identity and approved-device token hashes persist across restarts. Discovery via _devers-connect._tcp.local is untrusted metadata only.

## Contract
JSON UTF-8; base /api/v1. All routes except info and pairing require Authorization: Bearer <token>. Info exposes only product, api_version, instance_id and capabilities. Pairing is rate limited; pending approval returns 202 and an opaque polling secret. Polling exchanges that secret once for a token after approval. Errors use {"error":{"code":"...","message":"..."}}. IDs are opaque, never filesystem paths. No arbitrary commands, arguments or paths accepted. Desktop UI owns game launch and cancellation; network threads must dispatch to the Qt main thread and revalidate state there.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | /info | Product and capability discovery |
| POST | /pair | Request pairing: secret, device_name |
| POST | /pair/status | Poll using polling_secret |
| POST | /devices/self/revoke | Revoke the current paired device token |
| GET | /games | Registered game summaries |
| GET | /games/{id} | Game details |
| GET | /games/{id}/cover | Bounded image response |
| POST | /games/{id}/favorite | Set the game's favorite status |
| POST | /games/{id}/launch | Request launch; 202 with operation_id |
| POST | /games/{id}/stop | Request stop of a running game |
| GET | /operations | Current operations |
| POST | /operations/{id}/cancel | Request cancellation |
| GET | /events | Recent lifecycle events as a JSON snapshot |

Game summary: id, title, favorite, playtime_seconds, state, cover_available. Operation: id, game_id, state, bytes_done, bytes_total, error_code (nullable). States: queued, extracting, launching, running, cancelling, cancelled, completed, failed. Events are returned as a bounded JSON snapshot with event objects containing id, title, state and timestamp; clients poll this endpoint rather than opening a WebSocket. Deduplicate notifications by event id and refresh snapshots after reconnecting. Mutations use Idempotency-Key and reject conflicting requests with 409. Unknown IDs return 404. Device listing and revocation of other devices are desktop-local administrative actions. A paired client may revoke only its own token with POST /devices/self/revoke.

## Release gates
Contract tests, expired/replayed pairing, revocation, TLS pin mismatch, duplicate launch, Qt thread dispatch, cancellation, firewall and LAN isolation, real Android-to-PC smoke test. Android APK signed with a persistent release key; no debug APK presented as stable. Launcher Windows/Linux/macOS packages must pass tests and packaged smoke checks. No release until gates pass. Version API independently of product versions.
