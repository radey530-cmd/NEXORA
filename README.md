# NEXORA — Next-Generation Messenger

NEXORA is an Android (Kotlin + Jetpack Compose + Material 3) end-to-end encrypted messenger engineered with real Supabase backend integration, Room offline outbox & Smart Sync, WebRTC STUN/TURN signaling, Nearby Connections / BLE / Wi-Fi Direct local transfers, DNS-over-HTTPS Net Guard (`OkHttp` + optional `VpnService`), and optional Shizuku delivery diagnostics.

---

## 1. Truth & Architecture Summary

- **Real Cloud Messaging & Accounts (Supabase):**
  - Authentication via Supabase Auth (`/auth/v1`), unique `NX-XXXX-XXXX` invite codes via Edge Function `invite-code`, friend workflows via `friend-actions`, PostgreSQL with strict Row Level Security (`supabase/policies.sql`), Realtime WebSocket (`PostgresChanges` + typing/ICE broadcast), and private E2EE media storage (`nexora-media` bucket).
- **End-to-End Encryption (Google Tink):**
  - Uses audited **Google Tink** primitives (`X25519` ECDH + `Ed25519` signatures + `HKDF-SHA256` + `AES-256-GCM` with message UUID AAD).
  - Includes 60-digit **Safety Numbers** verification and per-file random 256-bit AES-GCM media encryption with SHA-256 integrity verification.
- **Offline Hybrid Mode (`NEXORA AIR`):**
  - Connects **only to physically nearby devices** within radio range via Google Play Services Nearby Connections (`P2P_POINT_TO_POINT`) + Bluetooth/Wi-Fi Direct readiness + explicit user pairing PIN approval. Global communication requires internet.
- **WebRTC Calls:**
  - Pure-Kotlin RFC 5389 UDP STUN binding discovery (`StunClient`) + Supabase Edge Function `call-signaling` + Realtime ICE relay + `NexoraCallService` (`microphone|camera` FGS).
- **NEXORA Net Guard (Optional):**
  - `ConnectivityManager` + `NetworkCapabilities` live telemetry + OkHttp `DnsOverHttps` (Cloudflare / Quad9) + Room-persisted Before/After latency/throughput reports + opt-in local DNS-protection `VpnService` (protects DNS queries only; does not mask IP identity or encrypt third-party app traffic).
- **Shizuku Integration (Optional):**
  - Full Binder/AIDL `UserService` lifecycle (`pingBinder` → `checkSelfPermission` → `requestPermission` → `onResume` re-check → `bindUserService` → `probe("id")`) with Live Proof Console and Green/Red Self-Check. Strictly scoped to NEXORA's own background delivery whitelist & read-only `dumpsys connectivity/netstats`. Never required for messaging.

---

## 2. Backend Setup (Supabase + FCM)

### Step A: Provision Database, RLS & Transactional RPCs
Apply the ordered SQL migrations in `supabase/migrations/` (or run `supabase/schema.sql`, `supabase/indexes.sql`, `supabase/policies.sql`):
1. `supabase/migrations/0001_initial_schema.sql` (`auth.users` identity, `profiles`, unique `conversations.direct_key`, soft-delete & sync timestamps, `CHECK` constraints, private `nexora-media` bucket)
2. `supabase/migrations/0002_indexes_and_triggers.sql` (cursor pagination & sync indexes, one-active-invite partial unique index, pending request deduplication, `guard_message_update()` trigger)
3. `supabase/migrations/0003_rls_and_storage_policies.sql` (RLS on all 22 tables, separate `SELECT`/`INSERT`/`UPDATE`/`DELETE` policies, non-recursive `SECURITY DEFINER` helpers, Storage object path authorization)
4. `supabase/migrations/0004_transactional_rpcs_and_realtime.sql` (`consume_rate_limit`, `send_message_idempotent`, `get_messages_cursor`, `sync_messages_since`, `accept_friend_request_tx`, `create_group_or_channel_tx`, Realtime publication & `realtime.messages` channel authorization)

### Step B: Deploy Supabase Edge Functions
```bash
supabase functions deploy invite-code
supabase functions deploy friend-actions
supabase functions deploy call-signaling
supabase functions deploy send-push
```
Configure Edge Function secrets for `send-push` if using FCM v1 push dispatch:
- `FIREBASE_PROJECT_ID`
- `FIREBASE_ACCESS_TOKEN`

### Step C: Configure App Secrets (AI Studio Secrets Panel or `.env`)
Set the following in the **AI Studio Secrets panel** (never hardcode keys in source files; `service_role` keys are never bundled in Android):
- `SUPABASE_URL` — e.g. `https://your-project.supabase.co`
- `SUPABASE_ANON_KEY` — public anon key (protected by PostgreSQL RLS)
- `TURN_SERVER_URL` — optional TURN relay URL (e.g. `turn:relay.example.com:3478`)
- `TURN_USERNAME` — optional TURN username
- `TURN_CREDENTIAL` — optional TURN credential

For Firebase Cloud Messaging push notifications, place your Firebase `google-services.json` inside `app/` when building for production.

---

## 3. Free Tier Limits & Paid Services Breakdown

| Service | Free Tier Limits | When Paid Upgrade Is Required |
| :--- | :--- | :--- |
| **Supabase Free** | 500 MB PostgreSQL DB, 1 GB File Storage, 5 GB Egress, 50K MAU, 500K Edge Function invocations/month | Exceeding storage/egress, >500 MB database, or requiring dedicated compute / daily backups (Supabase Pro) |
| **WebRTC STUN / TURN** | Public STUN (`stun.l.google.com:19302`) is free for NAT discovery | Symmetric NATs / restrictive cellular networks require a **TURN relay server** (e.g. self-hosted `coturn` VPS or paid Metered/Twilio TURN metered per GB) |
| **Firebase Cloud Messaging (FCM)** | Free unlimited push notification delivery | No direct FCM fee; requires a Firebase project |
| **Google Play Distribution** | Standard Android app hosting | One-time $25 Google Play Console registration fee |

---

## 4. Verification & Test Checklist

### Automated Local JVM & Robolectric Tests (Verified)
Run:
```bash
./gradlew :app:testDebugUnitTest
```
Observed verification results:
- `compile_applet`: **Passed** (`Build succeeded - the applet is compiled`).
- `./gradlew :app:testDebugUnitTest`: **18/18 passed, 0 failed, 0 skipped**:
  - `ExampleUnitTest` (1/1 passed)
  - `ExampleRobolectricTest` (1/1 passed)
  - `NexoraArchitectureAndSyncTest` (6/6 passed: account creation/auth/unique invite codes/friend acceptance; 1:1 conversations, offline outbox exponential backoff, Realtime `PostgresChanges` delivery + event deduplication, reconnection missed-message recovery, monotonic `SENT -> DELIVERED -> READ` receipts, zero retry duplicates; encrypted media upload + signed URL download + SHA-256 verification; RLS/unauthorized access rejection; multi-device list/revoke; Room `v1 -> v2` non-destructive migration preserving conversations & messages)
  - `NexoraCryptoAndSyncTest` (5/5 passed: X25519 key agreement, AES-256-GCM UTF-8 Arabic/English + UUID AAD tamper rejection, symmetric 60-digit Safety Numbers, per-file encryption + SHA-256 verification, PBKDF2 + AES-GCM backup round-trip, ZXing QR generation)
  - `NexoraMainActivityNavigationTest` (1/1 passed: `MainActivity` Compose `NavHost` + `CallsScreen` `ActivityResultRegistryOwner` across localized context)
  - `NexoraRobolectricCujTest` (4/4 passed: Room `clientUuid` outbox idempotency, Net Guard diagnostics Room Flow persistence, Welcome/Auth screen rendering & mute chip interaction, `MainActivity` lifecycle)

Note: Live Supabase cloud end-to-end tests and two-device physical radio/call tests require a configured live Supabase project and physical Android devices / emulator with ADB (not present in this build container).

### Manual / Device Acceptance Checklist (Not Executed in Container — No Emulator/ADB)
- [ ] Configure `SUPABASE_URL` & `SUPABASE_ANON_KEY`, create 2 real accounts, and verify email/sign-in.
- [ ] Copy `NX-XXXX-XXXX` invite code on Device A, search & send friend request on Device B, accept on Device A.
- [ ] Send real-time E2EE text, reply, edit, pin, reaction, and media upload; verify delivery receipts & Transfer Manager progress/cancel.
- [ ] Toggle Airplane Mode / Offline, queue messages in Room outbox, reconnect and verify automatic Smart Sync without duplicates.
- [ ] Test `NEXORA AIR` between two physical devices with Bluetooth/Wi-Fi Direct permissions granted.
- [ ] Place a WebRTC voice/video call between two accounts and verify STUN reflexive IP + Call Foreground Service notification.
- [ ] Test `NEXORA Net Guard` DoH probe (Before/After) and local DNS `VpnService` consent flow.
- [ ] (Optional) Test Shizuku `Check & Bind` and verify `id` probe `exit=0` in Live Proof Console.
