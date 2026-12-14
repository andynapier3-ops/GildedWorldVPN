# Gilded World VPN 1.0

This modified OpenVPN for Android client retains the GPLv2 terms in doc/LICENSE.txt, upstream notices and third-party licenses in main/src/main/assets/full_licenses.html. Distribute the matching complete source with every binary and keep modifications available under those terms. See panel/INSTALL.md for setup.

Use Java 21, SWIG 4, Android SDK 37.0, build tools 36.0.0, CMake 3.22.1 and NDK 30.0.14904198. From a Git checkout run `git submodule update --init` first. The source archive already includes submodule files. Set ANDROID_HOME and run:

    ./gradlew :main:assembleUiOvpn2Debug :main:testUiOvpn2DebugUnitTest
    bash tests/panel.sh

The UI variant uses OpenVPN 2, Android 6 or newer and Android VpnService. Fire TV support requires firmware with VPN consent and permission support. The APK uses a debug key for testing. The login screen accepts the panel directory URL or you can edit main/src/main/assets/panel_config.json before building.

Set VPNBOOK_ZIP to an absolute path to the 40-file test archive before running the commands to exercise its panel import and Android profile parsing. The optional archive test skips when no file is configured. VPNBook bundles contain public testing client keys. Keep the archive outside the panel web root. Use only with the provider's permission.
