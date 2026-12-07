# MeshLink

**Offline community messaging that hops phone to phone, with no internet, SIM or Wi-Fi router needed.**

One Kotlin mesh engine runs on Android phones, on a Windows community hub and in a 50-phone simulator. The engine
doesn't know how bytes move: Bluetooth/Wi-Fi Direct (Google Nearby), a local Wi-Fi hub and the simulator are
interchangeable transports.

▶ **Demo video:** [Watch on Google Drive](https://drive.google.com/file/d/1JSvIhS7pdeQd5QuKuRQdW6H6r8vIVE20/view?usp=drive_link)

| Alerts feed | How an alert reached you | Community hub | Mesh simulator |
|---|---|---|---|
| ![Alerts](docs/screenshots/desktop-alerts.png) | ![Alert route](docs/screenshots/desktop-alert-route.png) | ![Hub](docs/screenshots/desktop-hub.png) | ![Simulator](docs/screenshots/desktop-simulator.png) |

| Alerts (Android) | Photo shared through the mesh (Android) | Messages (Android) | Network (Android) |
|---|---|---|---|
| ![Alerts](docs/screenshots/android-alerts.jpg) | ![Photo alert](docs/screenshots/android-photo-alert.jpg) | ![Messages](docs/screenshots/android-messages.jpg) | ![Network](docs/screenshots/android-network.jpg) |

## Why

In many places, mobile data is weak, expensive or gone exactly when it matters: during a flood, an outage or a
crowded market day. People still need to share health notices, emergency warnings and market prices, and to message
each other. MeshLink turns every phone and laptop into a relay. If no one is in range, the phone **keeps the message
and hands it on later** when it meets someone, so messages travel with people.

## Try it

### In 2 minutes, no phones needed
1. Run the desktop app: `.\gradlew.bat :desktopApp:run`
2. Open the **Simulator** tab and click **Send alert from random phone**.
3. Watch the alert spread across 50 virtual phones. Each one runs the real mesh engine, not a mock-up. Drag
   **Radio range** down and send again: shorter range means more hops, and some phones are left waiting.

### With one phone and a laptop
1. Put the laptop and the phone on the same Wi-Fi, or connect the laptop to the phone's hotspot.
2. Run the desktop app and open the **Hub** tab. It shows an address such as `192.168.1.104`.
   On first run, Windows Firewall asks for permission: click **Allow** for private networks.
3. On the phone, open **Network → Connect to a hub**, type the address and tap **Connect**.
4. Send an alert from either side. It appears on the other.

### With two phones
1. Install the APK on both phones (see [Install and build](#install-and-build)).
2. Open MeshLink on both, choose a name and allow the permissions it asks for. **Turn on Bluetooth and Location** on
   both phones: Android's Nearby needs the Location switch on to find other phones, even though MeshLink never reads
   your location.
3. Keep the phones within a few metres. After about 10–30 seconds the Alerts header shows **1 nearby · relaying**.
4. Tap **New alert**, pick a category and send. It appears on the other phone. Tap it there to see the route it took.
5. Tap **Attach a photo or file** before sending, or the paperclip in a conversation. The file follows the message
   through the mesh, with a progress bar, then shows a preview (for photos) and a **Save** button.

For a relay, line up three phones so that A and C are out of each other's range and B is in the middle. An alert
from A reaches C through B, and C's route screen shows **A → B → You**.

MeshLink keeps relaying in the background while its notification is showing. If a phone stops relaying when the
screen is off, set **Settings → Apps → MeshLink → Battery** to *Unrestricted*.

## Install and build

**Prerequisites:** JDK 17 or newer, and Android Studio (or the Android SDK) for the Android app. Run every command from
the repository root; on macOS or Linux use `./gradlew` instead of `.\gradlew.bat`.

| Target | Command |
|---|---|
| Desktop app (run) | `.\gradlew.bat :desktopApp:run` |
| Desktop package (runnable JAR) | `.\gradlew.bat :desktopApp:packageUberJarForCurrentOS` |
| Desktop installer (Windows MSI) | `.\gradlew.bat :desktopApp:packageMsi` |
| Android debug APK | `.\gradlew.bat :androidApp:assembleDebug` → `androidApp/build/outputs/apk/debug/` |
| Install on a connected phone | `.\gradlew.bat :androidApp:installDebug` |
| Shared tests (fast, JVM) | `.\gradlew.bat :shared:jvmTest` |
| All tests | `.\gradlew.bat allTests` |

<!-- If you publish a GitHub Release with the APK and desktop package, link it here. -->

The Android app runs on Android 7.0 (API 24) and newer.

## How it works

```mermaid
flowchart TB
    subgraph UI["Compose Multiplatform UI (shared)"]
        Screens["Alerts · Messages · Network · Hub · Simulator"]
    end
    Screens --> Runtime["MeshRuntime: identity, autosave"]
    Runtime --> Engine["MeshEngine: store-and-forward, dedup, TTL"]
    Engine --> Codec["FrameCodec: JSON wire frames"]
    Engine --> T{{"Transport interface"}}
    T --> Nearby["NearbyTransport<br/>Bluetooth / Wi-Fi Direct<br/>(Android)"]
    T --> LanClient["LanClientTransport<br/>WebSocket client<br/>(Android)"]
    T --> LanServer["LanServerTransport<br/>Ktor WebSocket hub<br/>(Desktop)"]
    T --> Sim["SimTransport<br/>in-memory radio<br/>(Simulator)"]
```

**Store and forward.** Every device keeps the messages it has seen, up to 500 for 24 hours. When two devices connect,
they swap an *inventory* of message IDs and each asks for what it's missing. A message therefore reaches people who
were nowhere near the sender, as long as someone carrying it walks past later.

**Flooding with limits.** A new message is passed to every connected peer except the one it came from. Duplicates are
dropped by ID. Each relay lowers the message's hop limit (TTL, 10 hops by default) and adds its name to the route, so
the receiver can see exactly how the message reached them.

**Protocol.** Six JSON frames, split so that no frame goes over 30 kB:

| Frame | Purpose |
|---|---|
| `Hello` | Who I am (node ID, display name) when a link opens |
| `Inventory` | IDs of messages I'm carrying |
| `Request` | IDs I'm missing; please send them |
| `Messages` | The messages themselves (new ones, or answers to a request) |
| `ChunkRequest` | Pieces of a file I'm missing |
| `Chunk` | One 16 KB piece of a file (Base64) |

**Messages.** *Alerts* (Health, Emergency, Market, General) go to everyone. *Direct messages* are addressed to one
person and relayed by everyone else.

**Files.** A message can carry one photo or file of up to 1 MB. Android shrinks large photos to about 300 KB first so
they cross Bluetooth in seconds. Only a short description travels with the message: name, type, size and the file's
SHA-256. The bytes follow in 16 KB chunks that each phone *pulls* from its neighbours:

- **Integrity:** the assembled file must match its SHA-256 (computed in shared Kotlin, no crypto library), or it is
  thrown away and fetched again. A damaged or altered chunk is never shown.
- **Never in the way of alerts:** at most 4 chunks per file and 2 files are in flight at a time, so messages keep
  flowing during a transfer. All files together are capped at 24 MB per device, and a file is deleted with its
  message.
- **Through relays and over time:** a relay that's still downloading remembers requests and passes each chunk on as
  it arrives, so files stream through the mesh. If a peer stops answering for 10 seconds, the request moves to
  another peer. Files are saved to disk and carried, like messages, to people who come into range later.
- **Backwards compatible:** older versions ignore the chunk frames and show the file name as text.

**Nearby links.** Every phone advertises and discovers at the same time (`P2P_CLUSTER`). To avoid duplicate
connections, only the phone with the smaller node ID starts the connection. Links stay on Bluetooth rather than
switching to Wi-Fi in a way that would drop them, because the messages are small.

## Kotlin Multiplatform

About **83% of the Kotlin code is shared** (4,970 of 6,004 non-blank lines are in `shared/src/commonMain`).

| Shared (`commonMain`) | Android only | Desktop only |
|---|---|---|
| Mesh engine, message store, dedup, TTL rules | `NearbyTransport` (Google Nearby Connections) | `LanServerTransport` (Ktor CIO WebSocket hub) |
| Wire protocol and codec (kotlinx.serialization) | `LanClientTransport` (Ktor OkHttp client) | Local IP discovery for the hub address |
| Runtime: identity, persistence, autosave | `MeshService` foreground service, permissions | Window and packaging (`desktopApp`) |
| Simulator: 50 nodes running the real engine | File storage | File storage |
| **The whole UI**: all screens, theme, fonts and icons, built with Compose Multiplatform | Launcher (`androidApp`) | |

Platform pieces plug into shared interfaces: `Transport` for links, `KeyValueStorage` for persistence and
`DeviceSetup` for permissions and radios. The engine takes its clock, ID generator and `CoroutineScope` as
parameters, so the same code runs in production, in the simulator and in tests with fake transports and a fake clock.

**Modules**
- `shared/`: the KMP library with everything above. Package root `app.meshlink`.
- `androidApp/`: thin Android launcher (activity, service, manifest).
- `desktopApp/`: thin desktop launcher (`main.kt`, window, packaging).

**Tests.** The engine's rules, the protocol codec, persistence, the runtime, the simulator's reach and the desktop hub
are covered by `commonTest` and `jvmTest` (run `.\gradlew.bat allTests`).

## Security model and limitations

MeshLink v1 is built to show that offline relaying works. It does **not** yet protect against a hostile participant:

- **No encryption.** Phones that relay a direct message can read it, and its file. The app says so on the Messages
  screen; don't share passwords or private details.
- **No signatures.** Anyone can send an alert under any name, and a relaying phone could change an alert's text.
- **The hub has no login.** Anyone on the same Wi-Fi can connect to it, though it only carries mesh traffic.
- **Range.** Nearby reaches roughly 10–30 m between phones, less through walls.
  <!-- TODO: replace with your measured range from the two-phone walk test -->
- **Battery.** Continuous discovery uses battery. Some phone makers stop background apps unless MeshLink's battery
  setting is *Unrestricted*.
- **Restart.** After a phone restarts, open MeshLink once to resume relaying.

## Future work

- **Signed messages:** a key pair per device and a signature over each message, so forged or altered alerts are dropped.
- **Trusted publishers:** a clinic or local authority's key, scanned once from a QR code, so its alerts show as verified.
- **End-to-end encryption** for direct messages.
- Engine hardening: cap incoming hop limits, reject messages dated in the future, and limit each sender's share of
  the store.
- Larger files (chunk-level inventories so several peers serve one file), and voice notes.
- iOS app, a web build of the simulator, and an SMS or internet gateway on the hub.

## License

[MIT](LICENSE). Bundled fonts and libraries keep their own licenses; see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
