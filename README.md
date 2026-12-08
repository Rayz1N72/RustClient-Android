RUST CLIENT
An Android launcher and client for Minecraft Bedrock Edition

Releases: https://github.com/LiteLDev/LeviLauncher-Android/releases
Documentation: https://levimc.org/LeviLauncher/?platform=android
Mod development: https://levimc.org/tutorials/develop/first-android-mod/

OVERVIEW
Rust Client is an open-source launcher for Minecraft Bedrock Edition on Android. It lets you manage multiple game versions, load native mods, and organize your worlds and resource packs.

The official Minecraft app from Google Play must be installed on your device. Rust Client imports official APK files and runs them inside the launcher, so you don't have to install each version on the system.

KEY FEATURES
- Import official Minecraft APKs and run them inside the launcher
- Manage multiple Minecraft versions with full isolation
- Load native mods (.so libraries)
- Switch between multiple Xbox accounts
- Back up, import and export worlds and resource packs

SYSTEM REQUIREMENTS
- OS: Android 9.0 (API 28) or higher
- Architecture: ARM64 (v8a)
- RAM: at least 1 GB available (3 GB recommended)
- Storage: at least 2 GB free (5 GB recommended)
- Minecraft: Bedrock Edition 1.21.80 or later, installed from Google Play
- License: a valid, purchased copy of Minecraft Bedrock Edition

INSTALLATION
1. Download the latest APK from the Releases page.
2. Open the file and, if asked, allow installing unknown apps.
3. Tap Install.
4. Open the app; it appears as "RUST CLIENT".
5. Grant the requested permissions and make sure the official Minecraft app is installed.

Note: Use Rust Client only with a legitimately purchased copy of Minecraft Bedrock Edition.

DEVELOPMENT
Requirements: Android Studio, JDK 21+, Android SDK (API 28+), and Android NDK and CMake if native code is built.

git clone https://github.com/LiteLDev/LeviLauncher-Android.git
cd LeviLauncher-Android
./gradlew assembleDebug

The Gradle project name is rust-client. Install the official Minecraft app on your test device first.

CONTRIBUTING
- Use small, focused commits with clear messages.
- Update the README and docs when adding features.
- Build the project and test on at least one device before opening a pull request.
- Describe what your change does; add screenshots or video for UI changes.

USAGE GUIDELINES
Allowed: personal use, educational content, and derivative projects that comply with the Apache License 2.0.
Not allowed: presenting the project as your own without credit, violating Mojang/Microsoft terms, or using it with pirated or unauthorized copies of Minecraft.

This software is provided "as is". The authors are not responsible for bans, damages, or other issues resulting from its use.

SUPPORT
Discord: senzycr

Rust Client - developed by the LeviMC community