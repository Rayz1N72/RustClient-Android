# RUST CLIENT — Android

**A portrait-first Rust/Kotlin client and launcher for Minecraft Bedrock Edition on Android.**

RUST CLIENT is derived from [LeviLauncher-Android](https://github.com/LiteLDev/LeviLauncher-Android) (Apache-2.0). It keeps the proven launcher, native loader and account stack, and adds a Rust client core, a portrait launcher UI and an in-game client layer.

## What it does

RUST CLIENT detects an installed Minecraft Bedrock Edition automatically from real Android package data. There is no APK picker and no import step. A single **LAUNCH MINECRAFT** button starts the game, and the RUST CLIENT in-game layer attaches to the game activity.

The Google Play installation-source requirement has been removed. A compatible APK install and a Play Store install expose the same package, version, ABI and components, so both use the same detection, launch and integration path. Minecraft licensing, signature and integrity checks are untouched.

Technical requirements are verified instead: package `com.mojang.minecraftpe`, Minecraft 1.21.80 or newer, and arm64-v8a native libraries.

## Architecture

| Layer | Responsibilities |
| --- | --- |
| **Rust** (`rust-core/`) | Client core: module registry, HUD runtime (FPS/CPS/ping/coordinates), ClickGUI state and search, profiles, JSON configuration with atomic writes. Unit-tested with `cargo test`. |
| **Kotlin / Java** (`app/`) | Android UI, lifecycle, package detection, launch flow, Microsoft/Xbox accounts, permissions, in-game overlay views. |
| **JNI** (`rust-core/src/jni_bridge.rs`) | Thin, panic-safe bridge to `org.levimc.launcher.rust.RustCore`. |

The Rust library is built with `cargo-ndk` for `arm64-v8a` and packaged into the APK by the `cargoBuildRustCore` Gradle task, which `preBuild` depends on.

## In-game layer

Minecraft runs inside the launcher process, so the in-game layer is attached to the game's own window (`TYPE_APPLICATION_PANEL` with the activity token). It is not a global overlay above other apps and disappears when the game activity is destroyed.

- **Round RUST CLIENT button** — draggable, position persisted in the Rust config, opens the ClickGUI.
- **ClickGUI** — purple theme, categories, search, module toggles, HUD settings and profile management, all driven by the Rust module registry.
- **HUD** — FPS and CPS modules plus ping/coordinates elements. FPS comes from the game's native frame counter and CPS from real touch input. Ping and coordinates only render when the game exposes a sample; otherwise they show `--` instead of fabricated values.
- **Armor HUD** — vector armor icons with durability bars, percentages, item names and armor points; vertical, horizontal and grid layouts with full styling, draggable position and profile persistence. Armor data is fed through `nativeSetArmorState`, and a clearly labelled demo loadout keeps the module usable on builds without an armor hook.

Existing inbuilt modules (auto sprint, zoom, snap look, camera perspective, quick drop, FPS unlocker) are toggled through the same overlay manager used by the rest of the launcher.

## Build

Requirements: JDK 21, Android SDK 36, NDK 28.2.13676358, Rust stable with the `aarch64-linux-android` target, `cargo-ndk`, and the two git submodules.

```sh
git submodule update --init --recursive
rustup target add aarch64-linux-android
cargo install cargo-ndk --locked
cd rust-core && cargo test && cd ..
./gradlew assembleDebug
```

Add `sdk.dir` to `local.properties` and a valid `app/google-services.json` (or the CI placeholder used by the workflow).

Release builds are produced by `.github/workflows/android.yml`, which runs Rust format checks, Rust tests, the JNI build, Gradle tests and the signed release build. Tags matching `v*` publish `RUST-CLIENT-<tag>-arm64-v8a.apk` to GitHub Releases, but only when the release signing secrets are configured:

| Secret | Purpose |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded release keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Release key alias |
| `KEY_PASSWORD` | Release key password |

Without those secrets the tag build fails instead of publishing an unsigned or debug-signed APK.

## Project layout

```
app/                     Android application (Java/Kotlin, overlay, launcher flows)
rust-core/               Rust client core and JNI bridge
minecraft/               Minecraft runtime library module
pojav_controls/          On-screen controls library
resources/               Bundled assets and release changelog
scripts/                 Release validation and release-note rendering
branding/                Original RUST CLIENT artwork (source of all icon variants)
```

## License and attribution

RUST CLIENT is distributed under the Apache License 2.0; see [LICENSE](LICENSE). It is derived from LeviLauncher by LeviMC and keeps the upstream license, notices and storage-compatible application ID `org.levimc.launcher`.

RUST CLIENT is an unofficial launcher. A licensed copy of Minecraft Bedrock Edition is required. Not affiliated with Mojang or Microsoft.
