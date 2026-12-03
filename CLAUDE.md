# MeshLink

Offline mesh messaging app for the Kotlin Multiplatform contest. Full spec: [docs/SPEC.md](docs/SPEC.md).

## Modules
- `shared/` — KMP library holding everything shared: model, protocol, engine, transports, simulator, Compose UI.
  - `commonMain` — engine, protocol, sim, UI (the bulk of the code lives here)
  - `androidMain` — `NearbyTransport`, `LanClientTransport`, Android `Storage`
  - `jvmMain` — `LanServerTransport` (Ktor), `NetworkInfo`, desktop `Storage`
- `androidApp/` — thin Android launcher: `MainActivity`, `MeshService`, manifest, permissions.
- `desktopApp/` — thin desktop launcher: `main.kt`, window setup, packaging.

The spec's `composeApp/` paths map to `shared/`. Package root: `app.meshlink`.

## Commands (Windows, run from repo root)
- Desktop app: `.\gradlew.bat :desktopApp:run`
- Android debug APK: `.\gradlew.bat :androidApp:assembleDebug` (output in `androidApp/build/outputs/apk/debug/`)
- Install on phone: `.\gradlew.bat :androidApp:installDebug`
- Shared tests (fast, JVM): `.\gradlew.bat :shared:jvmTest`
- All tests: `.\gradlew.bat allTests`
- Desktop packages: `.\gradlew.bat :desktopApp:packageUberJarForCurrentOS` / `:desktopApp:packageMsi`

## Conventions
- Official Kotlin style; `val` by default; immutable data classes; sealed hierarchies.
- No `!!`; no `GlobalScope`; inject `CoroutineScope`, clock, ID generator and `Random`.
- KDoc on public APIs in `engine/`, `transport/`, `protocol/`.
- Every engine rule in SPEC §7.3 has a `commonTest`.
- Dependencies only through `gradle/libs.versions.toml`.

## Deliberate deviations from the spec
- Storage is a `KeyValueStorage` interface with a `FileStorage` per platform (not `expect object`), to avoid expect/actual-class Beta warnings and allow injection.
- Engine log is `log: StateFlow<List<LogEntry>>` (capped); known nodes is `knownNodes: StateFlow<Map<String, String>>`.
- `MeshEngine.stop()` is `suspend`. Persistence hooks: `restore(saved)` before `start()`, `snapshot()` to save.
- Stored messages keep their received `ttl`/`path`; the outbound copy (ttl − 1, path + me) is made when relaying or answering a `Request`. Inventory only lists messages that may still travel.
- Simulator hop count = `path.size` of the received copy (path excludes the receiver).

## Environment notes
- AGP pinned to 9.1.1 (installed Android Studio supports up to 9.1.1; wizard generated 9.3.1).
