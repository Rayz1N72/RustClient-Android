# RUST CLIENT implementation status

This fork keeps the existing Android application ID (`org.levimc.launcher`) and Java package names so installed users can receive updates. The user-visible application name is **RUST CLIENT**; upstream LeviMC/LeviLauncher URLs, copyright notices, licenses and storage compatibility are retained as attribution or migration-sensitive data.

## Implemented in this slice

- **Rust client core** (`rust-core/`): module registry, HUD runtime, profiles, ClickGUI state, atomic JSON configuration, JNI bridge. Covered by host-side `cargo test` (33 tests).
- **Kotlin facade** `org.levimc.launcher.rust.RustCore` loading `librust_client_core.so`, built by the `cargoBuildRustCore` Gradle task for `arm64-v8a`.
- **Play Store gate removed**: `MinecraftCompatibility` verifies package, version (1.21.80+) and arm64 ABI. Installation source is informational only, so APK and Play Store installs take the same path.
- **Portrait launcher**: `RustHomeActivity` with automatic detection, account status, single launch button, settings, language and support. Splash and all launcher activities are portrait; settings has a dedicated portrait layout.
- **Branding**: official artwork used for the legacy icon, adaptive icon (foreground + monochrome), splash and home screen. Original file kept in `branding/`.
- **In-game layer**: round draggable RUST CLIENT button, purple ClickGUI with categories/search/module toggles/HUD settings/profiles, and a HUD with FPS (native frame counter) and CPS (real touch input).
- **Armor HUD**: `armor_hud` module in the HUD category with a draggable overlay (vector armor icons, names, durability bar/number/percent, low-durability warning + blink, armor points, vertical/horizontal layouts). Every visual option is a persisted, profile-aware module setting. Armor values are read live from the local player through exported Bedrock symbols (`Actor::getArmor`, `ItemStackBase` readers) hooked via the preloader chain; the install is all-or-nothing and unsupported builds report their state instead of fabricating items.
- **Crosshair**: centered reticle with plus, diagonal cross, dot or circle shape; size, stroke, center gap, color and outline are configurable and saved in the Rust profile.
- **Keystrokes**: physical WASD, space and mouse button states are drawn in-game; key size, accent color and mouse-button visibility are configurable. Touch-control pressed states are not exposed by this launcher.
- **CI**: Rust format check and tests, JNI build, Gradle tests, secret-based APK signing and tag releases.

## Not claimed as complete

- **Device testing**: no physical Android device or arm64 emulator was available in the build environment, so in-game button placement, ClickGUI touch behaviour and portrait layouts on small screens are compiled and reviewed but not device-verified.
- **Ping and coordinates**: the available native libraries expose no player-position or server-latency source. These HUD elements render `--` and say so in the ClickGUI; they do not fabricate values.
- **Remaining requested Minecraft-world modules**: Block Overlay, Bow Indicator, CPS Limiter, Chunk Borders, Coordinates, Dynamic Light, Fullbright, Hitboxes, Item Physics, Motion Blur, Nametag, Ping Display, Reach Display, Render Options, TNT Timer and Speed Display need Bedrock-version-specific entity, input, render, camera, lighting or network hooks that are not present in this repository. They are not exposed as fake toggles.
- **Release signing**: the repository has no release keystore secrets configured. CI refuses to publish an unsigned APK; a release signed locally uses a newly generated key and must not be treated as the project's long-term signing identity.
- **About/Download navigation**: the Download and About tabs were removed from the navigation bar; the legacy `MainActivity` screen is retained for instance-shortcut and restart flows.
