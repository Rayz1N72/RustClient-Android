# RUST CLIENT implementation status

This fork keeps the existing Android application ID (`org.levimc.launcher`) and Java package names so installed users can receive updates. The user-visible application name is now **RUST CLIENT**, while upstream LeviMC/LeviLauncher URLs, copyright notices, licenses, and storage compatibility are retained as attribution or migration-sensitive data.

## Implemented in this slice

- RUST CLIENT branding in localized Android string resources.
- Purple/dark design tokens: `#8B5CF6`, `#A78BFA`, `#5B21B6`, `#09090F`, `#15141F`, `#201B2D`, `#F5F3FF`, `#A6A0B5`, and `#302842`.
- Gradle root project identity changed to `rust-client` without changing the application ID.
- GitHub Actions artifact names and tag-release APK name changed to RUST CLIENT naming.

## Not claimed as complete

The repository currently contains no Rust crate or Rust/JNI client-core build. Native in-game ClickGUI/HUD integration must not be presented as complete until a documented, license-compatible integration point is available and tested on a real device. The application still relies on the existing LeviLauncher Java/Kotlin/native architecture for launch, account, package, and mod flows.
