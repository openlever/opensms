<div align="center">

# OpenSMS

[简体中文](README.md) · **English**

**Native Android Single-SIM SMS Archive & Serverless Feishu / Lark Bot Bridge**

Archive incoming SMS from a specific SIM card directly on your trusted Android device—with zero cloud server required—<br/>
and deliver role-controlled notifications, on-demand queries, or outbound replies via a Feishu / Lark App Bot long connection.

<p>
  <a href="https://github.com/openlever/opensms/stargazers"><img src="https://img.shields.io/github/stars/openlever/opensms?style=for-the-badge&logo=github&color=0F766E" alt="GitHub Stars" /></a>
  <a href="https://github.com/openlever/opensms/network/members"><img src="https://img.shields.io/github/forks/openlever/opensms?style=for-the-badge&logo=github&color=115E59" alt="GitHub Forks" /></a>
  <a href="https://github.com/openlever/opensms/issues"><img src="https://img.shields.io/github/issues/openlever/opensms?style=for-the-badge&logo=github&color=0D9488" alt="GitHub Issues" /></a>
  <a href="https://github.com/openlever/opensms/releases"><img src="https://img.shields.io/github/v/release/openlever/opensms?style=for-the-badge&include_prereleases&color=0284C7" alt="Latest Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-475569?style=for-the-badge" alt="MIT License" /></a>
</p>

<p>
  <img src="https://img.shields.io/badge/Android-API%2029--36-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android API 29-36" />
  <img src="https://img.shields.io/badge/Kotlin-2.1-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.1" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3" />
  <a href="https://github.com/openlever/opensms/actions/workflows/android.yml"><img src="https://img.shields.io/github/actions/workflow/status/openlever/opensms/android.yml?style=for-the-badge&logo=githubactions&logoColor=white&label=Android%20CI" alt="Android CI" /></a>
</p>

<p>
  <a href="#features">✨ Features</a> ·
  <a href="#ui-preview">📱 UI Preview</a> ·
  <a href="#architecture">🧭 Architecture</a> ·
  <a href="#quickstart">🚀 Quick Start</a> ·
  <a href="#commands">💬 Bot Commands</a> ·
  <a href="#security">🛡️ Security</a> ·
  <a href="#build">🛠️ Build Guide</a> ·
  <a href="#star-history">⭐ Star History</a>
</p>

<p><strong>⭐ If OpenSMS saves you from running a dedicated forwarding server, consider giving it a <a href="https://github.com/openlever/opensms">Star</a> to support ongoing development!</strong></p>

</div>

---

> [!NOTE]
> **Current Version `v1.7.0` (`versionCode 9`)** · Package ID `io.github.openlever.opensms` · Android 10+ (API 29), `compileSdk 36.1` / `targetSdk 36` · Built for trusted device owners via sideload / ADB for personal use or small internal teams. No shared secrets are bundled; all credentials stay strictly on-device.

<a id="features"></a>

## ✨ Key Features

| Module | Highlights |
| --- | --- |
| 📶 **Single-SIM Precision Capture** | Monitors one enabled physical SIM or eSIM by Android Subscription ID, ignoring other slots and unattributed broadcasts. Automatically merges multipart SMS, deduplicates by sender/body/timestamp/subscription, and archives locally in Room (search shows the latest 500 matches; manual inbox import caps at 1,000 messages and archives silently without pushing). |
| ⚡ **Serverless Feishu / Lark Long Connection** | Native OkHttp WebSocket client connects straight from Android to either **Feishu CN** (`open.feishu.cn`) or **Lark Global** (`open.larksuite.com`) with region-locked WebSocket host validation, heartbeats, Protobuf frame reassembly, and auto-reconnect—zero public server, domain, or callback URL needed. |
| 🔐 **3-Tier RBAC + RE2 Regex Filtering** | Built-in **Admin / Regular / Restricted** access control (unregistered users denied by default). Restricted users match via linear-time [RE2/J](https://github.com/google/re2j) regex against the first line (subject) or full body. Supports in-memory paginated org directory picker (pinned to `open_id`) or manual entry; permissions are re-verified on every query and retry. |
| 🔔 **Admin Push & Daily Heartbeat** | Long-connection mode pushes incoming SMS to all enabled Admins via direct chat and sends a daily local-time heartbeat (default `09:00`, configurable or toggleable in *Access*, deduplicated by local date, never includes SMS text). All messages use Feishu **Card 2.0** plain-text blocks and mask standalone 4–8 digit numbers by default (originals stay on-device). |
| 📤 **Opt-in Admin `/send` Relay** | Disabled by default. Once explicitly enabled by the device owner with `SEND_SMS` granted, Admins can send SMS directly via `/send <number> <text>` on the system default SMS SIM and track multipart carrier receipts with `/sendstatus <taskId>`. Idempotent by command ID; never auto-resends on ambiguous failure. |
| 🪝 **Group Webhook Fallback Mode** | Preserves one-way Feishu / Lark Group Custom Bot Webhook delivery with official HTTPS host validation, HMAC signing, keyword prefixes, device tags, sender/body include filters, up to 8 persistent backoff retries, and manual resend. Runs **mutually exclusively** with Long Connection while keeping both credential sets stored independently. |
| 🌐 **Bilingual UI & Bot Replies (EN / 简体中文)** | Ships complete English (default) and Simplified Chinese app UI with one-tap switching (**Follow System / 中文 / English**) and Android 13+ per-app language support, plus a dedicated **Bot Reply & Card Language** toggle (`中文` / `English`) in *Settings → Rules* covering DM replies, Admin alerts, heartbeats, and group cards. |
| 🎨 **On-Device Encryption, M3 UI & Adaptive Icon** | Encrypts App Secret, Webhook secrets, and role allowlists locally via Android Keystore (AES-GCM) with cloud backup and device transfer disabled. Pure Jetpack Compose Material 3 (no WebView), five compact single-screen ops tabs, **Material You adaptive & monochrome themed launcher icon**, dark theme, Android 12+ dynamic color, font scaling (`1.3x`), and landscape `NavigationRail`. |
| 🚀 **Hardened CI & Automated GitHub Releases** | Anti-abuse CI gate ([`.github/workflows/android.yml`](.github/workflows/android.yml)) paired with a tag-triggered release pipeline ([`.github/workflows/release.yml`](.github/workflows/release.yml)) that runs tests, Lint, APK builds, and publishes verifiable `SHA256SUMS.txt` releases. |

---

<a id="ui-preview"></a>

## 📱 UI Preview

Designed for high-frequency on-device administration using contextual top app bars, segmented mode switches, and `ModalBottomSheet` progressive disclosure so critical status and controls stay within reach (captured on an Android 16 emulator with simulated test data):

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/images/en/overview-light.png" alt="Overview (Light)" width="240" /><br/>
      <sub><b>Overview (Light)</b> · Hero status, metrics & readiness checklist</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/en/overview-dark.png" alt="Overview (Dark)" width="240" /><br/>
      <sub><b>Overview (Dark)</b> · Native Material 3 dark theme</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/en/messages-detail.png" alt="SMS Archive & Detail Sheet" width="240" /><br/>
      <sub><b>SMS Archive</b> · Filterable log & bottom detail sheet</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/images/en/connections.png" alt="Feishu / Lark Connections" width="240" /><br/>
      <sub><b>Bot Connections</b> · Segmented mode switch & encrypted secrets</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/en/access.png" alt="Access & Notifications" width="240" /><br/>
      <sub><b>Access & Alerts</b> · Role allowlist, heartbeat & remote /send</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/images/en/settings.png" alt="System Settings" width="240" /><br/>
      <sub><b>Settings</b> · Permissions, in-app language switcher & local data</sub>
    </td>
  </tr>
</table>

---

<a id="architecture"></a>

## 🧭 Architecture & Channels

### Data Flow & Mutually Exclusive Channels

```mermaid
flowchart LR
    SIM["Selected SIM (Physical SIM / eSIM)"] --> RX["SmsReceiver (Subscription ID Filter / Multipart Merge)"]
    RX --> DB[("Room Local Archive (Fingerprint Dedup)")]
    DB --> WM["WorkManager Serial Queue (Persistent Retries)"]

    subgraph CH["Dual Feishu / Lark Channels (Mutually Exclusive / Separate Encrypted Secrets)"]
        direction TB
        LC["App Bot Long Connection (Default / WebSocket + OpenAPI)"]
        WH["Group Custom Bot Webhook (Fallback / HTTPS)"]
    end

    WM --> LC
    WM --> WH

    LC <--> ADMIN["Admin Direct Chat (Incoming Push / Daily Heartbeat / Full Archive / Opt-in /send)"]
    LC <--> USERS["Regular & Restricted Direct Chat (Last 15 min Top 5 / RE2 Regex)"]
    WH --> GROUP["Target Feishu or Lark Group (One-Way Card 2.0 Report)"]
```

### Connection Mode Comparison

Switch modes explicitly on the **Bot** screen; both modes run **mutually exclusively**. Switching waits for any in-flight group request to settle (without blocking local SMS archiving), archives stale pending deliveries, pauses auto-forwarding and the previous link, and turns off remote `/send`, while keeping both credential sets and role lists intact.

| Dimension | App Bot Long Connection (Default) | Group Custom Bot Webhook (Fallback) |
| --- | --- | --- |
| **Best For** | Personal / small-team role-controlled queries, Admin alerts & remote `/send` | One-way group reporting (visible to every member in the group) |
| **Credentials** | Enterprise Custom App `App ID`, `App Secret`, bound `tenant_key` | Group Custom Bot `Webhook URL` (optional signing secret & keyword prefix) |
| **Payload Format** | Feishu Card 2.0 (plain-text blocks + digit masking) | Feishu Card 2.0 (plain-text blocks + digit masking + content filters) |
| **Identity & RBAC** | Verified per `open_id` with 3 roles, 15-minute window & RE2 regex | No user identity verification or role isolation |
| **Push & Heartbeat** | Auto-pushes new SMS to enabled Admins + daily local-time heartbeat | One-way filtered group delivery only; no personal heartbeat |
| **Slash Commands & `/send`** | Full private chat command suite + optional Admin `/send` | Not supported |
| **Server Requirement** | Zero server—device connects straight to Feishu WebSocket | Zero server—device posts directly to official Feishu / Lark HTTPS Webhook |

### Role-Based Permission Matrix

Role restrictions apply strictly to the Feishu / Lark App Bot private chat channel. The on-device Android UI acts as the trusted owner's console with no preconfigured accounts.

| Capability / Command | Admin | Regular User | Restricted User | Unregistered |
| --- | :---: | :---: | :---: | :---: |
| `/sms` query messages | Full archive (search / pagination) | Latest 5 within last 15 min | Regex-matched latest 5 within last 15 min | Denied |
| `/history [page]` | Paginated full archive | Denied | Denied | Denied |
| `/detail <id> [page]` | Any archived message | Within current visible 5 | Within current regex-visible 5 | Denied |
| `/retry [id]` | Own query / any message | Own query / currently visible | Own query / currently regex-visible | Denied |
| `/test` connectivity check | Allowed | Allowed | Allowed | Denied |
| `/status` overview | Aggregate stats & monitor state | Own role & visible count | Own role & visible count | Denied |
| Incoming SMS push / daily heartbeat | Enabled Admins receive automatically | Not pushed | Not pushed | Not pushed |
| `/send` · `/sendstatus` | Allowed when owner-enabled & granted | Denied | Denied | Denied |
| `/delete` · `/monitor on\|off` | Delete local copy / toggle monitor | Denied | Denied | Denied |
| `/whoami` · `/help` | Allowed | Allowed | Allowed | Allowed |

> [!TIP]
> **15-Minute Window & RE2 Regex Rules**: Evaluated strictly by message receive timestamp (inclusive of the 15-minute boundary, excluding future timestamps). Regular users search within their latest 5 visible messages; Restricted users first filter by Admin-configured title (first line) or body RE2 regexes (either match allows; both empty denies; backtracking references and lookarounds are unsupported by RE2) before capping to the latest 5. Revoking access takes effect immediately for future queries, details, and retries; messages already delivered to Feishu / Lark cannot be retroactively recalled.

---

<a id="quickstart"></a>

## 🚀 Quick Start

Deploy **OpenSMS** in three steps:

1. **Install the APK**: Download a release from [GitHub Releases](https://github.com/openlever/opensms/releases) and verify `SHA256SUMS.txt`, or build a Debug / Release APK locally, then install via ADB on your target Android phone.
2. **Configure Your Feishu / Lark Channel**: On the **Bot** tab, choose **App Bot Long Connection (Default)** or **Group Custom Bot Webhook (Fallback)** and save your credentials.
3. **Select a SIM & Enable Monitoring**: Open **Settings → Monitored SIM**, grant phone-state permission, select your target SIM slot (and optionally switch app language), then enable SMS monitoring and background/notification settings.

Expand the guides below as needed:

<details>
<summary><strong>📌 Option 1: App Bot Long Connection Setup (Recommended — RBAC & Admin Alerts)</strong></summary>

#### 1. Minimal Feishu Open Platform Permissions

Create an **Enterprise Custom App** in the Feishu / Lark Open Platform, enable **Bot capability**, add target members to the **App Availability Scope**, and request these app-level permissions:

| Permission / Event | Identifier | Required | Purpose |
| --- | --- | :---: | --- |
| Read P2P messages | `im:message.p2p_msg:readonly` | Required | Receive slash commands sent in direct chat with the bot |
| Send messages as bot | `im:message:send_as_bot` | Required | Reply with Card 2.0 results, Admin alerts, and heartbeats |
| Message receive event | `im.message.receive_v1` | Required | Deliver `sender_id.open_id`, `message_id`, and `tenant_key` over WebSocket |
| Basic Contacts scope | `contact:contact.base:readonly`<br/>`contact:user.base:readonly`<br/>`contact:department.base:readonly` | Optional | Enables the on-device paginated **Org Directory Picker** |
| Employee ID field | `contact:user.employee_id:readonly` | Conditional | Needed only if your tenant restricts `user_ids` on the scope API (OpenSMS still pins `open_id`) |

> To use the Org Directory Picker, also approve **Contacts Data Scope** (App Availability Scope alone is not sufficient). Directory pages load in memory only and never auto-grant permissions; zero Android Contacts permissions are requested. Without Contacts scopes, register users manually with `/whoami`.

#### 2. Six-Step Device Setup

1. Open the **Bot** tab, select **App Long Connection** and your matching region (**Feishu CN** or **Lark Global**), enter your `App ID` and `App Secret` (leave `tenant_key` blank initially), save, and tap **Start Direct Connection**.
2. In the Feishu Open Platform under **Events & Callbacks**, select **Receive events through persistent connection**, subscribe to `im.message.receive_v1`, and publish an app version. (If the console reports no active client yet, keep the phone connection running and retry saving.)
3. Message the bot `/whoami` in Feishu / Lark direct chat, then copy the returned `tenant_key` back into OpenSMS and save. (Binding or switching tenants automatically clears previous user grants.)
4. Open the **Access** tab, add members via the **Org Directory Picker** or by pasting their `open_id` from `/whoami`, assign roles (plus RE2 regex patterns for Restricted users), save, and resume the connection.
5. Open **Settings → Monitored SIM**, grant SIM list permission, choose one active physical SIM or eSIM, then enable SMS monitoring and grant `RECEIVE_SMS`.
6. Open **Access → Notifications & Outbound SMS** to adjust Admin push alerts and daily heartbeat time. To allow Admin `/send`, explicitly enable the toggle as the device owner and grant `SEND_SMS` (uses the system default SMS SIM).

</details>

<details>
<summary><strong>🪝 Option 2: Group Custom Bot Webhook Setup (One-Way Group Reporting Fallback)</strong></summary>

> Group Custom Bots broadcast one-way updates to everyone in the target group and do not provide per-user RBAC or private chat commands.

1. Add a **Custom Bot** to your target Feishu / Lark group and copy its Webhook URL (plus the signing secret if signature verification is enabled).
2. On the **Bot** tab, switch to **Group Webhook** (confirming group-wide visibility; auto-sending pauses safely), paste the URL and optional signing secret, save, and tap **Test Connection**.
3. If your custom bot enforces keyword filtering, add that keyword as the prefix. Keep automatic network time enabled on Android so HMAC timestamps stay accurate.
4. In **Settings → Monitoring & Rules**, select the monitored SIM, configure digit masking and sender/body include filters, enable **Group Webhook Auto-Forward**, and turn on SMS monitoring.
5. Allow auto-start and unrestricted background battery usage in your OEM settings, then send a test SMS and verify delivery status on the **Messages** tab.

> Manual inbox import requests `READ_SMS` separately and **never auto-forwards** imported messages. Manually forwarding a single archived, filtered, or failed SMS triggers an explicit group-visibility confirmation dialog, keeps active masking rules, and bypasses filter rules.

</details>

<details>
<summary><strong>📲 ADB Sideloading & Restricted SMS Permissions</strong></summary>

`RECEIVE_SMS` and `READ_SMS` are Android *hard restricted* permissions—many stock package installers block sideloaded APKs from holding them by default. On your own device, install via ADB so the restricted-permission allowlist is applied cleanly:

```sh
# When installing from GitHub Releases, verify SHA-256 checksums first
sha256sum -c SHA256SUMS.txt

adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- Standard Android runtime permission prompts still apply inside the app after installation.
- **Do not** pass `--restrict-permissions` to `adb install`, as it blocks restricted-permission allowlisting.
- If a device enforces enterprise MDM or OS-level SMS blocks, OpenSMS does not—and will not—attempt to bypass them.

</details>

<details>
<summary><strong>⬆️ Upgrade Notes (Package Rename & v1.6.0)</strong></summary>

- **Package ID Migration (`io.github.openlever.opensms`)**: OpenSMS uses its dedicated application ID and cannot be installed directly over older builds that used a legacy package ID. Perform a clean install, re-enter your Feishu credentials and SIM selection, verify operation, and then uninstall any older build.
- **Upgrading to v1.6.0**: Monitoring pauses automatically on first launch after upgrade—open **Settings**, select your single monitored SIM, and re-enable monitoring. All existing SMS records, queues, bot credentials, and role grants are preserved.
- **Swapping SIMs or eSIM Profiles**: Single-SIM monitoring binds to Android's Subscription ID for incoming messages only. If swapping a card or reprovisioning an eSIM assigns a new Subscription ID, re-select the card in **Settings**.
- **Upgrading from v1.5.0**: Room migration v5 clears unconfirmed legacy `/send`, `/confirm`, and `/cancel` drafts to prevent unintended sends after upgrade; simply send a fresh `/send` command when needed.
- **Upgrading from v1.1**: Enter your own on-device `App Secret` and manually enable the direct connection.

</details>

---

<a id="commands"></a>

## 💬 Bot Command Reference

In Long Connection mode, send slash commands directly to your Feishu / Lark bot. All replies use **Card 2.0**, enforce rate limits (**12 commands/min per user, 1,000/5 min globally**), expire after 5 minutes, and retry failed replies up to 8 times with live permission re-checks before each attempt.

<details>
<summary><strong>📋 Expand Full Private-Chat Command Reference</strong></summary>

| Command | Allowed Roles | Description |
| --- | --- | --- |
| `/whoami` | Anyone (including unregistered) | Returns your app-scoped `open_id` and active `tenant_key` |
| `/help` | Anyone (including unregistered) | Displays available commands for your current role |
| `/test` | Admin / Regular / Restricted | Verifies end-to-end device connection and bot reply path |
| `/status` | Admin / Regular / Restricted | Admins see aggregate counts & monitor state; Regular/Restricted see own role & visible count |
| `/sms [keyword]` | Admin / Regular / Restricted | Admins query full archive (search/pagination); Regular limited to last 15 min top 5; Restricted limited to regex-matched last 15 min top 5 |
| `/history [page]` | Admin only | Browse the full local SMS archive with pagination |
| `/detail <id> [page]` | Admin / Regular / Restricted | View full message details (paginated for long texts); Regular/Restricted restricted to currently visible messages |
| `/retry [id]` | Admin / Regular / Restricted | Re-run your query or redeliver a specific currently authorized message |
| `/send <number> <text>` | Admin only (owner opt-in) | Sends an SMS immediately via the system default SMS SIM and returns a task ID; never auto-resends on failure or uncertain outcome |
| `/sendstatus <taskId>` | Admin only (owner opt-in) | Checks submission status and per-segment carrier delivery receipts for an outbound SMS task |
| `/delete <id>` | Admin only | Deletes the local copy from OpenSMS's Room database (does not touch the system SMS inbox) |
| `/monitor on\|off` | Admin only | Remotely toggle incoming SMS monitoring (prompts to pick a SIM on-device if none is selected) |

</details>

---

<a id="security"></a>

## 🛡️ Security Boundaries, System Limits & Verification Status

### Core Security Model

- **Zero Shared Secrets & Keystore Encryption**: No shared credentials ship with the APK. `App Secret`, Webhook secrets, and role allowlists are encrypted locally via Android Keystore (AES-GCM), with cloud backup and device-to-device transfer explicitly disabled.
- **Explicit Sandbox Boundary**: Local SMS copies live in an app-private Room SQLite database protected by the Android application sandbox; **full-database encryption is not implemented**. Deleting a message removes only OpenSMS's local copy and never alters the system inbox.
- **Explicit Confirmation for High-Risk Actions**: Enabling monitoring, switching channels, manual inbox import, manual group forwarding, deleting local copies, and revoking user grants all require owner confirmation; auto-forwarding and `/send` fail closed on mode switches.
- **Credential Placement Disclosure**: Feishu officially classifies `App Secret` as a server-side credential. OpenSMS treats the owner's self-managed Android phone as a trusted execution host and is intended solely for trusted personal or controlled internal use. See [SECURITY.md](SECURITY.md) for details.

<details>
<summary><strong>⚠️ Expand Runtime Boundaries & Android Platform Limitations</strong></summary>

- **Background Delivery & OEM Power Management**: Long-term capture relies on the manifest `SMS_RECEIVED` broadcast and persistent WorkManager queues. A foreground service provides visible status, but Android does **not** guarantee a process can never be killed; offline periods, Doze mode, and aggressive OEM battery killers can introduce delays.
- **Reboot, Direct Boot & Force-Stop**: Monitoring state and queued items persist across reboots; after Android 14+ foreground-service restrictions, reopen the app to restore the persistent notification if needed. Messages are not processed before first unlock, and force-stopping the app requires manual relaunch.
- **Android 17 OTP Broadcast Delays**: Android 17 (API 37) introduces up to a 3-hour delay on broadcasts and queries for certain OTP messages, and earlier versions apply special handling to SMS Retriever hash messages. **Real-time delivery of all OTP SMS cannot be guaranteed.**
- **At-Least-Once Delivery & Rate Limits**: Network timeouts can happen after Feishu accepts a request, making retries *at-least-once* (messages include unique IDs to identify duplicates). OpenSMS throttles serially per device instance, though sharing one bot across multiple devices can still hit Feishu rate limits.
- **Single-SIM & Import Deduplication Edge Cases**: Some OEM ROMs omit `date_sent` or Subscription IDs in the system SMS provider, so manually importing an inbox message that was already captured live may produce two copies. MMS and RCS are not supported.
- **Outbound `/send` Caveats**: Invokes Android `SmsManager` and may incur standard carrier SMS charges. The outbox table does not persist message bodies and retains metadata for at most 30 days.
- **App Store Policy Compliance**: Running via sideload or ADB does not imply eligibility under Google Play's SMS permission or foreground-service policies. OpenSMS is not submitted to Google Play.

</details>

### Verification Status & Unverified Hardware Scope

| Status | Coverage |
| --- | --- |
| ✅ **Verified Automatically & on Emulator** | Debug and R8-minified Release APK builds pass; JVM unit tests pass (covering HMAC signing, URL validation, digit masking, UTF-8/JSON size caps, error classification, single-SIM filtering, RBAC, notifications, heartbeats, Card 2.0 payloads, and direct `/send` policy); Android Lint reports 0 errors; instrumented AndroidTest sources compile cleanly; Android 16 emulator verified light/dark themes, `1.3x` font scaling, and landscape layouts. |
| ⏳ **Not Yet Verified on Physical Hardware (Unclaimed)** | Long-running physical dual-SIM capture and SIM-swap tests, live organization contacts pagination against a production tenant, real carrier-billed `/send` regression, OEM battery-killer matrix across API 29–37, and production signing / Google Play review. |

---

<a id="build"></a>

## 🛠️ Build Guide & Project Structure

### Tech Stack & Automation

- **Stack**: Kotlin `2.1.20` · Jetpack Compose BOM `2025.06.01` (Material 3) · Room `2.7.2` · WorkManager `2.10.1` · OkHttp `4.12.0` · RE2/J `1.8` · Gradle Wrapper `8.13` (SHA-256 verified)
- **CI & Automated Releases**:
  - [`.github/workflows/android.yml`](.github/workflows/android.yml): Runs Gradle Wrapper validation, forbidden binary/secret checks, unit tests, Android Lint, Debug & Release R8 builds, and AndroidTest compilation on `push` / `pull_request`.
  - [`.github/workflows/release.yml`](.github/workflows/release.yml): Triggered by `v*` git tags or manual `workflow_dispatch`; runs tests, Lint, builds Debug & Release APKs, generates `SHA256SUMS.txt`, and publishes a GitHub Release automatically.

```text
opensms/
├── app/src/main/java/io/github/openlever/opensms/
│   ├── core/       # Signing, URL validation, filtering, masking, dedup & backoff
│   ├── data/       # Room DB (v5), repositories & Keystore AES-GCM settings store
│   ├── network/    # Feishu HTTPS client, Card 2.0 builder & error taxonomy
│   ├── notify/     # Admin push notifications, daily heartbeat & pre-send re-checks
│   ├── sms/        # Single-SIM receiver, boot recovery, FGS & opt-in SmsManager
│   ├── work/       # WorkManager unique serial queue, wakeups & periodic recovery
│   ├── access/     # Native WebSocket client, event ACKs, RBAC & command handlers
│   └── ui/         # Material 3 5-tab UI (Overview / Messages / Bot / Access / Settings)
├── app/src/main/res/
│   ├── values/     # Default English strings, themes & configs
│   ├── values-zh/  # Simplified Chinese localization strings
│   └── mipmap*/    # Material You adaptive & monochrome themed launcher icons
├── app/schemas/    # Exported Room database schemas (v1–v5)
├── scripts/        # Feishu Protobuf test-vector generator
└── docs/images/    # README preview screenshots
```

<details>
<summary><strong>🔧 Expand Local Build, Release Signing & Automated Tag Release Instructions</strong></summary>

#### Prerequisites

- JDK 17+
- Android SDK Platform `36.1` and Build Tools `36.1.0`
- Network access to Google Maven and Maven Central

#### Build Debug APK (with Unit Tests & Lint)

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
sdkmanager "platforms;android-36.1" "build-tools;36.1.0"

./gradlew testDebugUnitTest lintDebug assembleDebug
```

On Windows, run `gradlew.bat`. The Debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

#### Build Signed Release APK Locally

By default, `./gradlew assembleRelease` produces an unsigned APK. To produce a signed release build, use Android Studio's *Generate Signed Bundle / APK* or supply signing environment variables in a secure local shell (**never commit keystores or passwords**):

```sh
export OPENSMS_STORE_FILE=/absolute/path/release.jks
export OPENSMS_KEY_ALIAS=your-key-alias
# Set OPENSMS_STORE_PASSWORD and OPENSMS_KEY_PASSWORD securely in your environment
./gradlew assembleRelease
```

#### Automated GitHub Releases

Push a semantic version tag (e.g., `git tag v1.7.0 && git push origin v1.7.0`) or manually dispatch the `Release` workflow in GitHub Actions to run tests, Lint, build APKs, compute `SHA256SUMS.txt`, and publish a GitHub Release. To enable signed Release APKs in CI, configure all four repository secrets (when unset, the workflow cleanly falls back to attaching the unsigned Release APK + Debug APK):

- `OPENSMS_STORE_BASE64` (Base64-encoded `.jks` keystore)
- `OPENSMS_STORE_PASSWORD`
- `OPENSMS_KEY_ALIAS`
- `OPENSMS_KEY_PASSWORD`

</details>

---

<a id="contributing"></a>

## 🤝 Contributing & Documentation

- Chinese Documentation: [README.md](README.md)
- Release History: [CHANGELOG.md](CHANGELOG.md)
- Contributing Guide: [CONTRIBUTING.md](CONTRIBUTING.md)
- Code of Conduct: [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)
- Security Policy & Private Reporting: [SECURITY.md](SECURITY.md)
- Feedback, device compatibility notes, and feature ideas are welcome via [GitHub Issues](https://github.com/openlever/opensms/issues) (always redact secrets, webhooks, and real SMS text).

---

<a id="star-history"></a>

## ⭐ Star History

If OpenSMS helps you run a clean, serverless Feishu / Lark SMS bridge, please **Star** the repo ⭐ so more developers can discover it!

<div align="center">

<a href="https://star-history.com/#openlever/opensms&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=openlever/opensms&type=Date&theme=dark" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=openlever/opensms&type=Date" />
    <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=openlever/opensms&type=Date" />
  </picture>
</a>

</div>

---

<a id="license"></a>

## 📄 License

OpenSMS is open-source software licensed under the [MIT License](LICENSE).
