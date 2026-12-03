# MeshLink — Technical Specification

> Offline community mesh messaging for places with no internet.
> Kotlin Multiplatform · Compose Multiplatform · Android + Desktop (Windows/JVM)

---

## 1. Product overview

### 1.1 Problem
Billions of people live where mobile data is weak, expensive or absent, and networks often fail during emergencies. People in these places still need to share health notices, emergency warnings and market information, and to message each other.

### 1.2 Solution
MeshLink turns every phone (and laptop) into a relay. Messages hop **device → device** over Bluetooth and Wi-Fi Direct. If no one is in range, the device **stores the message and forwards it later** when it meets another device (store-and-forward). Messages travel with people.

### 1.3 Pitch for judges
"One Kotlin mesh engine, shared across Android phones, a Windows community hub, and a 50-node simulator. The engine doesn't know or care how bytes move; Nearby, Wi-Fi and simulation are interchangeable transports."

### 1.4 Contest constraints
| Item | Value |
|---|---|
| Contest | Kotlin Multiplatform Contest (KotlinConf 2027) |
| Deadline | **Dec 7, 2026, 23:59 CET** (= 23:59 Lagos). Target submission: midday Dec 7 |
| Judging | 40% creativity/novelty · 40% KMP use / shared-code share · 20% Kotlin coding conventions |
| Must | Kotlin, ≥2 platforms, not a template/Hello World/library, GitHub link, comprehensive README (launch on all targets + try key features), English, LICENSE (MIT) |

---

## 2. Scope

### 2.1 In scope
**Shared (both platforms)**
- Onboarding: choose a display name; a persistent node ID is generated once
- **Alerts feed:** broadcast messages with a category: `HEALTH`, `EMERGENCY`, `MARKET`, `GENERAL`
- **Direct messages:** to any node we have heard from
- **Network screen:** currently connected peers, plus the hop path of each message
- Local persistence of messages and identity

**Android**
- Nearby Connections transport (auto-discover, auto-connect, auto-accept)
- LAN client transport (connect to the desktop hub by IP)
- Foreground service so relaying continues in the background
- Runtime permissions flow

**Desktop (Windows / JVM)**
- The same shared screens (desktop is a full mesh member)
- **Hub:** Ktor WebSocket server; shows its LAN IP(s) and connected phones
- **Simulator:** 50 virtual nodes using the real `MeshEngine`

### 2.2 Out of scope (list as "Future work" in README)
End-to-end encryption and message signing · images/voice · iOS · user accounts · internet gateway/SMS bridge · delivery receipts beyond basic.

### 2.3 Priorities (if time runs short)
1. **Must:** shared engine + tests, simulator, Nearby phone↔phone, shared UI on both platforms
2. **Should:** foreground service, desktop hub over LAN
3. **Could:** persistence across restarts, polish/animations

Fallback rule: if LAN phone↔desktop is not working by end of Dec 5, drop it. Desktop still ships the shared UI + simulator.

---

## 3. Tech stack

| Layer | Choice | Notes |
|---|---|---|
| Language | Kotlin 2.x | Version from the KMP wizard |
| Multiplatform | Kotlin Multiplatform | Targets: `androidTarget()`, `jvm("desktop")` / `jvm()` |
| UI | Compose Multiplatform (Material 3) | All screens in `commonMain` |
| Concurrency | kotlinx-coroutines (`core`, `swing` for desktop, `android`) | `StateFlow` for UI state |
| Serialization | kotlinx-serialization-json | Wire protocol + persistence |
| Phone↔phone | `com.google.android.gms:play-services-nearby` | Android only. `Strategy.P2P_CLUSTER` |
| Desktop server | Ktor server: `ktor-server-core`, `ktor-server-cio`, `ktor-server-websockets` | `jvmMain` only |
| Phone→desktop client | Ktor client: `ktor-client-core`, `ktor-client-okhttp`, `ktor-client-websockets` | `androidMain` |
| IDs | `kotlin.uuid.Uuid` (opt-in `ExperimentalUuidApi`) or a simple random hex generator | Injected for tests |
| Time | Injected `clock: () -> Long` (epoch ms) | Implement with `kotlin.time.Clock` or kotlinx-datetime, whichever the Kotlin version supports |
| Testing | `kotlin-test` in `commonTest`, kotlinx-coroutines-test | Engine rules fully tested |
| IDE | Android Studio + Kotlin Multiplatform plugin | Windows |
| Packaging | Compose Desktop: `packageUberJarForCurrentOS`, `packageMsi`; Android debug APK | Attach to GitHub Release |

Add all dependencies through `gradle/libs.versions.toml`. Use current stable versions and don't hard-code guesses.

---

## 4. Architecture

```
┌──────────────────────── commonMain ──────────────────────────┐
│ model/      MeshMessage, AlertCategory, MessageType, Peer    │
│ protocol/   WireFrame (sealed), FrameCodec (JSON)            │
│ engine/     MeshEngine, MessageStore, EngineConfig           │
│ transport/  Transport, TransportEvent                        │
│ sim/        Simulator, SimNode, SimTransport, SimRadio       │
│ data/       IdentityRepository, Storage (expect)             │
│ ui/         App, screens (Onboarding, Alerts, Direct,        │
│             Network, Hub*, Simulator*), theme, ViewModels    │
└──────────────────────────────────────────────────────────────┘
      │ androidMain                     │ jvmMain (desktop)
      │ NearbyTransport                 │ LanServerTransport (Ktor)
      │ LanClientTransport (Ktor)       │ main(), window setup
      │ MeshService (foreground)        │ Storage actual (~/.meshlink)
      │ Permissions, Storage actual     │ NetworkInfo (local IPs)
```
\* The Hub and Simulator screens are shared Compose code, but are only reachable on desktop through a `PlatformCapabilities` flag.

**Dependency direction:** UI → ViewModel → `MeshEngine` → `Transport`. Transports never call the UI.

### 4.1 Suggested file tree
```
composeApp/src/
  commonMain/kotlin/app/meshlink/
    model/MeshMessage.kt
    model/Peer.kt
    protocol/WireFrame.kt
    protocol/FrameCodec.kt
    engine/EngineConfig.kt
    engine/MessageStore.kt
    engine/MeshEngine.kt
    transport/Transport.kt
    sim/SimRadio.kt
    sim/SimTransport.kt
    sim/Simulator.kt
    data/Storage.kt              // expect
    data/IdentityRepository.kt
    platform/PlatformCapabilities.kt  // expect
    ui/App.kt
    ui/theme/Theme.kt
    ui/MeshViewModel.kt
    ui/screens/OnboardingScreen.kt
    ui/screens/AlertsScreen.kt
    ui/screens/DirectScreen.kt
    ui/screens/NetworkScreen.kt
    ui/screens/HubScreen.kt
    ui/screens/SimulatorScreen.kt
  commonTest/kotlin/app/meshlink/
    engine/MeshEngineTest.kt
    protocol/FrameCodecTest.kt
    sim/SimulatorTest.kt
  androidMain/kotlin/app/meshlink/
    MainActivity.kt
    transport/NearbyTransport.kt
    transport/LanClientTransport.kt
    service/MeshService.kt
    permissions/MeshPermissions.kt
    data/Storage.android.kt
    platform/PlatformCapabilities.android.kt
  jvmMain/kotlin/app/meshlink/
    main.kt
    transport/LanServerTransport.kt
    net/NetworkInfo.kt
    data/Storage.jvm.kt
    platform/PlatformCapabilities.jvm.kt
```
Package name `app.meshlink` is a placeholder. Use the project's package if it differs.

---

## 5. Data model

```kotlin
@Serializable
enum class MessageType { ALERT, DIRECT }

@Serializable
enum class AlertCategory { HEALTH, EMERGENCY, MARKET, GENERAL }

@Serializable
data class MeshMessage(
    val id: String,                    // globally unique
    val type: MessageType,
    val category: AlertCategory? = null, // required when type == ALERT
    val senderId: String,
    val senderName: String,
    val recipientId: String? = null,   // null = broadcast; set for DIRECT
    val body: String,                  // max 500 chars
    val createdAt: Long,               // epoch ms, sender's clock
    val ttl: Int,                      // hops remaining
    val path: List<String> = emptyList(), // display names of relays, in order
)

data class Peer(
    val peerId: String,      // transport-level ID (e.g. Nearby endpointId)
    val nodeId: String?,     // MeshLink node ID once Hello is received
    val name: String,
    val transport: String,   // "nearby" | "lan" | "sim"
)
```

### 5.1 Engine config (defaults)
| Setting | Default | Meaning |
|---|---|---|
| `defaultTtl` | 10 | Hops a new message may travel |
| `maxAgeMs` | 24h | Messages older than this are dropped and not forwarded |
| `maxStoredMessages` | 500 | Oldest dropped first |
| `maxBodyLength` | 500 | Validation on send |
| `seenIdsCapacity` | 5 000 | Bounded LRU set for duplicate detection |

---

## 6. Wire protocol

All transports carry **UTF-8 JSON frames** encoded by `FrameCodec` (kotlinx-serialization, `classDiscriminator = "t"`, `ignoreUnknownKeys = true`).

```kotlin
@Serializable
sealed interface WireFrame {
    @Serializable @SerialName("hello")
    data class Hello(val nodeId: String, val name: String, val protocolVersion: Int = 1) : WireFrame

    @Serializable @SerialName("inventory")
    data class Inventory(val messageIds: List<String>) : WireFrame   // "here's what I have"

    @Serializable @SerialName("request")
    data class Request(val messageIds: List<String>) : WireFrame     // "send me these"

    @Serializable @SerialName("messages")
    data class Messages(val messages: List<MeshMessage>) : WireFrame // delivery / forward
}
```

### 6.1 Session flow when two nodes connect
1. Both send `Hello`.
2. Both send `Inventory` (IDs of all stored, unexpired messages).
3. Each replies with `Request` for the IDs it lacks.
4. Each answers with `Messages` (batched; see the size limit below).
5. From then on, new or forwarded messages are pushed as `Messages` frames.

### 6.2 Size limit
Nearby `BYTES` payloads have a max size (`ConnectionsClient.MAX_BYTES_DATA_SIZE`, about 32 KB). `MeshEngine` must split `Messages` and `Inventory` frames into batches that encode below **30 000 bytes**. Apply the same batching on every transport for simplicity.

---

## 7. MeshEngine (commonMain)

### 7.1 Responsibilities
- Own the `MessageStore` and the seen-ID set
- Track peers per transport
- Run the sync handshake
- Forward according to the rules
- Expose `StateFlow`s for the UI: `messages`, `peers`, `events` (log lines for Hub/Network screens)

### 7.2 Public API (sketch)
```kotlin
class MeshEngine(
    private val identity: Identity,            // nodeId + name
    private val transports: List<Transport>,
    private val config: EngineConfig = EngineConfig(),
    private val clock: () -> Long,
    private val newId: () -> String,
    private val scope: CoroutineScope,
) {
    val messages: StateFlow<List<MeshMessage>>
    val peers: StateFlow<List<Peer>>
    val log: SharedFlow<String>

    fun start()
    fun stop()
    suspend fun sendAlert(category: AlertCategory, body: String): Result<MeshMessage>
    suspend fun sendDirect(recipientId: String, body: String): Result<MeshMessage>
    fun knownNodes(): List<Pair<String, String>>   // nodeId to name, from Hello frames + message senders
}
```

### 7.3 Rules (each one must have a `commonTest`)
1. **Send:** validate the body (non-blank, ≤ max length), create a message with `ttl = defaultTtl` and `path = [myName]`, store it, mark it seen, and push it to all peers.
2. **Receive a message:**
   - If `id` is in the seen set → **drop** (stops loops).
   - If `clock() - createdAt > maxAgeMs` → **drop**.
   - Otherwise mark it seen and store it.
   - If `recipientId == null` or `recipientId == myNodeId` → it's visible in the UI.
   - If `ttl > 1` and `recipientId != myNodeId` → **forward** to all peers **except the sender peer**, with `ttl - 1` and `path + myName`.
   - If `ttl <= 1` → store it, but don't forward.
3. **Peer connects:** run the sync flow (section 6.1).
4. **Peer disconnects:** remove it from `peers`; stored messages stay.
5. **Cleanup:** every 60 s, purge expired messages and enforce `maxStoredMessages`.
6. **Thread safety:** guard mutable state with a `Mutex` or a single-threaded actor coroutine.
7. **Malformed frames:** log and ignore. Never crash.

DIRECT messages are visible to relays in the store (no encryption in v1). Only the recipient's UI shows them in the DM view. State this honestly in the README's "Limitations".

---

## 8. Transports

```kotlin
sealed interface TransportEvent {
    data class PeerConnected(val peerId: String, val name: String) : TransportEvent
    data class PeerDisconnected(val peerId: String) : TransportEvent
    data class Received(val peerId: String, val bytes: ByteArray) : TransportEvent
}

interface Transport {
    val name: String                         // "nearby" | "lan" | "sim"
    val events: Flow<TransportEvent>
    suspend fun start()
    suspend fun send(peerId: String, bytes: ByteArray)
    suspend fun stop()
}
```
Peer IDs are unique per transport. The engine keys peers by `"$transportName:$peerId"`.

### 8.1 NearbyTransport (androidMain)
- `Nearby.getConnectionsClient(context)`
- `SERVICE_ID = "app.meshlink.mesh"`; strategy `Strategy.P2P_CLUSTER`
- **Advertise and discover at the same time.** Advertised endpoint name = `"<nodeId>|<displayName>"`.
- **Collision rule:** on `onEndpointFound`, only call `requestConnection` if `myNodeId < remoteNodeId` (string compare). This avoids duplicate connections.
- `onConnectionInitiated` → **auto-accept** (`acceptConnection`) with a `PayloadCallback`.
- `onConnectionResult` success → emit `PeerConnected`; failure → retry later.
- `onDisconnected` → emit `PeerDisconnected`.
- Payload: `Payload.fromBytes(bytes)`; handle `Payload.Type.BYTES` only.
- If an endpoint is lost or a connection fails, allow rediscovery (no permanent blacklist).
- **Battery:** keep discovery continuous while the app or service is active (fine for the demo). Optionally pause discovery for 20 s after 3+ peers are connected.

### 8.2 LanServerTransport (jvmMain)
- Ktor `embeddedServer(CIO, port = 8080)` with `WebSockets`
- Route `webSocket("/mesh")`. Each session gets a peerId (UUID); binary or text frames carry `FrameCodec` JSON.
- Show the local IPv4 addresses (`java.net.NetworkInterface`, skipping loopback and virtual interfaces) in the Hub screen, e.g. `ws://192.168.43.120:8080/mesh`.
- Windows Firewall will prompt on first run. The README must tell users to click **Allow** for private networks.

### 8.3 LanClientTransport (androidMain)
- Ktor `HttpClient(OkHttp) { install(WebSockets) }`
- The user types the hub address shown on the desktop (e.g. `192.168.43.120`), and the app connects to `ws://<ip>:8080/mesh`.
- Auto-reconnect with backoff (2 s → 30 s).
- Manifest needs `android:usesCleartextTraffic="true"` (plain ws:// on a local network).

### 8.4 SimTransport (commonMain)
- `SimRadio` is an in-memory medium. Each simulator tick, it computes which `SimNode`s are within `range` and emits `PeerConnected` / `PeerDisconnected` per node.
- `send()` delivers bytes to the other node's event flow, with an optional small delay.

---

## 9. Simulator (desktop screen, shared code)
- 50 `SimNode`s, each with **its own real `MeshEngine`** + `SimTransport`, moving by random walk in a 2D area (e.g. 1000×700 units)
- Controls: **Send alert from random node**, **Range** slider (50–250), **Speed** slider, **Pause/Resume**, **Reset**
- Rendering with Compose `Canvas`:
  - Grey = hasn't received the current alert · Green = has it · Red ring = origin
  - Thin lines between connected nodes
- Stats panel: nodes reached (n/50, %), elapsed time, average hop count (`path.size - 1`)
- Tick ≈ 100 ms. Use a dedicated coroutine scope, cancelled on Reset.
- `SimulatorTest`: with a large range, an alert reaches all 50 nodes within N ticks; with range 0 it reaches only the origin.

---

## 10. UI (Compose Multiplatform, commonMain)

### 10.1 Navigation
A simple sealed `Screen` state in `MeshViewModel` (no navigation library needed). Bottom bar on Android, side rail on desktop (use window width).

### 10.2 Screens
| Screen | Content |
|---|---|
| **Onboarding** | App intro (one sentence), name field, "Start" button. On Android, also the permission request step with a plain explanation |
| **Alerts** | List of ALERT messages, newest first. Card: category icon/colour, body, sender, time ago, "via Ada → Tunde" path. Floating button → compose dialog (category chips + text, 500-char counter) |
| **Direct** | List of known nodes → conversation view → text field + send |
| **Network** | Connected peers (name, transport badge: Nearby / Wi-Fi / Sim), my node ID + name, live event log |
| **Hub** (desktop) | Server status, hub address(es) to type on phones, connected phones, message counters |
| **Simulator** (desktop) | See section 9 |
| **Connect to Hub** (Android, inside Network) | IP field + Connect/Disconnect button + status |

### 10.3 Visual style
- Material 3, a light and dark theme, and one strong accent colour
- Category colours: Health = green, Emergency = red, Market = amber, General = blue/grey. Always pair colour with an icon and label (accessibility).
- Large touch targets (≥48dp) and readable text sizes. The app is for non-technical users.

---

## 11. Android specifics

### 11.1 Manifest permissions
```xml
<uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30"/>
<uses-permission android:name="android.permission.BLUETOOTH_ADMIN" android:maxSdkVersion="30"/>
<uses-permission android:name="android.permission.BLUETOOTH_SCAN" android:usesPermissionFlags="neverForLocation"/>
<uses-permission android:name="android.permission.BLUETOOTH_ADVERTISE"/>
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT"/>
<uses-permission android:name="android.permission.ACCESS_WIFI_STATE"/>
<uses-permission android:name="android.permission.CHANGE_WIFI_STATE"/>
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION"/>
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION"/>
<uses-permission android:name="android.permission.NEARBY_WIFI_DEVICES" android:usesPermissionFlags="neverForLocation"/>
<uses-permission android:name="android.permission.INTERNET"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE"/>
<uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
```
Check the current Nearby Connections docs for the exact permission set per API level. If `neverForLocation` on `BLUETOOTH_SCAN` breaks discovery, remove that flag.

### 11.2 Runtime permissions (request by API level)
- API ≤ 30: `ACCESS_FINE_LOCATION`
- API 31–32: `BLUETOOTH_SCAN`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT`, `ACCESS_FINE_LOCATION`
- API ≥ 33: the above + `NEARBY_WIFI_DEVICES`, `POST_NOTIFICATIONS`
- Also check that Bluetooth (and Location on older devices) is switched on, and prompt the user if not.

### 11.3 MeshService
- Foreground service, `foregroundServiceType="connectedDevice"`
- Owns the Android `MeshEngine` instance (NearbyTransport + optional LanClientTransport) so the mesh keeps running with the screen off
- Persistent notification: "MeshLink is relaying messages · N nearby". It posts a regular notification when a new alert or DM for this user arrives.
- The Activity binds to it (or reads a process-wide singleton holder) to get the engine's `StateFlow`s.

---

## 12. Persistence
- `expect object Storage { fun read(name: String): String?; fun write(name: String, content: String) }`
  - Android: `context.filesDir` (initialise with app context)
  - Desktop: `~/.meshlink/`
- Files: `identity.json` (nodeId, name), `messages.json` (stored messages, saved debounced every 5 s and on stop)
- On start, load messages and rebuild the seen set from stored IDs.

---

## 13. Testing

### 13.1 Unit tests (commonTest)
- Sent message has `ttl = defaultTtl` and `path = [me]`
- Duplicate message ID is ignored (not stored or forwarded twice)
- Message isn't forwarded back to the peer it came from
- `ttl` decrements, and a message with `ttl == 1` is stored but not forwarded
- Expired message is dropped
- DIRECT for me is not forwarded; DIRECT for someone else is forwarded
- Sync: a new peer receives exactly the messages it lacks (Inventory/Request)
- Batching keeps every encoded frame under 30 000 bytes
- `FrameCodec` round-trips every `WireFrame` type
- Simulator reach tests (section 9)

Use fake transports (an in-memory pair) and a fake clock.

### 13.2 Manual test plan (2 Android phones + Windows laptop)
1. **Basic:** phones side by side → send an alert → it appears on the other phone within a few seconds
2. **Range:** walk away and note the distance where the connection drops (record it in the README)
3. **Store-and-forward:** Phone B has Bluetooth off → Phone A sends → turn B's Bluetooth on → the message arrives
4. **Relay:** Phone A ⟷ Phone B (Nearby); Phone B ⟷ laptop (hotspot + LAN) → an alert from A appears on the laptop with path "A → B"
5. **Background:** screens off, phones in pockets, walk past each other → messages swap
6. **Restart:** kill the app → reopen → messages and identity are still there

---

## 14. Coding conventions (20% of score)
- Official Kotlin style. Run **Reformat Code** (Ctrl+Alt+L) and **Optimize Imports** before every commit.
- `val` by default, immutable data classes, `sealed` hierarchies for states and frames
- No `!!`; handle nulls explicitly. Prefer `Result`/sealed results for expected failures.
- Small, single-purpose functions; descriptive names (`forwardToPeers`, not `doIt`)
- Coroutines: structured concurrency, no `GlobalScope`; inject `CoroutineScope`/dispatchers
- KDoc on public APIs in `engine/`, `transport/`, `protocol/`
- No warnings left from **Code → Inspect Code** at the end
- Clear commit messages, one feature per commit

---

## 15. Milestones

| # | Date | Milestone | Done when |
|---|---|---|---|
| M0 | Dec 2 | Project from KMP wizard (Android + Desktop), GitHub repo with **MIT LICENSE**, this spec in `docs/` | Template runs on Windows and on one phone |
| M1 | Dec 3 | Dependencies, models, `WireFrame`/`FrameCodec`, `Transport`, `MeshEngine`, engine tests | `allTests` green |
| M2 | Dec 3 | Simulator + Simulator screen on desktop | Alert visibly spreads across 50 nodes |
| M3 | Dec 4 | `NearbyTransport` + permissions + minimal Alerts screen on Android | Alert from Phone A appears on Phone B |
| M4 | Dec 5 AM | Shared UI screens complete, `MeshService`, persistence | Works with screen off; survives restart |
| M5 | Dec 5 PM | `LanServerTransport`, Hub screen, `LanClientTransport`, Connect-to-Hub UI | A → B → laptop relay works |
| M6 | Dec 6 | Polish, manual test plan, Inspect Code clean, screenshots, GitHub Release (APK + desktop build) | Stable demo; release downloads work |
| M7 | Dec 7 | README final, demo video, submit by midday | Submitted ✅ |

---

## 16. README requirements (contest-mandated)
The README must contain, in this order:
1. Name, one-line pitch, demo video link, screenshots (Android + desktop)
2. **Try it in 2 minutes:** run the desktop app → Simulator tab → "Send alert" (no phones needed)
3. **Try with one phone + laptop:** hotspot → Hub address → Connect
4. **Try with two phones:** install the APK on both → grant permissions → send an alert
5. **Install / build** for every target: prerequisites (Android Studio, JDK 17+), commands from CLAUDE.md, the GitHub Release downloads
6. How it works: architecture diagram, store-and-forward explanation, protocol summary
7. **Kotlin Multiplatform:** what is shared (engine, protocol, UI, simulator) vs platform-specific, with an approximate shared-code percentage
8. Limitations (no encryption in v1, range, battery) and Future work
9. License (MIT)

---

## 17. Risks and mitigations
| Risk | Mitigation |
|---|---|
| Nearby permission issues on some Android versions | Follow official docs; test on both phones on Dec 4 morning |
| Duplicate/flapping connections | Collision rule (lower nodeId initiates); dedupe peers by nodeId |
| Payload too large | 30 KB batching (section 6.2) |
| LAN blocked by Windows Firewall / Android cleartext | README steps; `usesCleartextTraffic` |
| Background killed by the OS | Foreground service; README notes battery-optimisation exemption |
| Running out of time | Priorities in section 2.3; feature freeze end of Dec 6 |
