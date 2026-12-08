# Scara Linterm

Scara Linterm is an Android launcher with a multi-workspace terminal, an optional Debian Trixie ARM64 chroot, an app drawer, and Linux GUI windows rendered inside Android.

![Scara Linterm preview](docs/scara-linterm-preview.svg)

> **Important:** Debian features require a rooted ARM64 Android device. This app is not a virtual machine and does not boot a Debian kernel. Native Debian `systemd` is disabled for device safety.

## Features

- **Multi-workspace terminal:** PTY-based terminal with shell mode selection, swipe/tap workspace navigation, previews, and a terminal key bar.
- **Android app drawer:** Search and open Android apps, Debian desktop entries, terminal workspaces, and active Linux windows.
- **Optional Debian chroot:** Downloads and extracts a Debian Trixie ARM64 root filesystem on the device.
- **Linux GUI windows:** Optional X11 applications run through Openbox and TigerVNC, displayed in Android activities.
- **Root and Shizuku integration:** Root is required for Debian setup and chroot management. Shizuku can provide selected Android shell actions but is not a replacement for root.
- **Limited userspace service manager:** `systemctl`-style commands for installed `apache2`, `mariadb`, `ssh`, and `cron` init scripts.

## Requirements and limitations

### Android app

- Android 12 or later (API 31+).
- Network access to download the Debian root filesystem and application packages.
- A rooted **ARM64/aarch64** device to install or use Debian and Linux GUI features.
- A compatible root manager, such as KernelSU or Magisk, to grant the app root access.

The launcher and basic Android shell features can run without root, but Debian chroot and Linux GUI features cannot.

### Not a full Linux boot

The Debian environment shares the Android device's kernel. It is not a VM, does not have a separate Debian kernel, and does not run as the device's PID 1. Native Debian `systemd`, `logind`, journald, Snapd, and AppArmor are not provided. Android continues to own Wi-Fi and host networking; `NetworkManager` and `wpa_supplicant` are not managed from the chroot.

The service manager is intentionally allowlisted. It supports a subset of service actions for `apache2`, `mariadb`, `ssh`, and `cron` when their Debian init scripts are installed. It does not execute arbitrary unit files. Enabled services are stored in the app's private SQLite database and started when the launcher process starts—not before Android boots. Closing the launcher from Recents does not necessarily stop running services.

Apache is configured for Android loopback on port `8080` (HTTPS on `8443` where configured), MariaDB is bound to loopback, and SSH is restricted to `127.0.0.1:2222` when installed. These settings are intended for same-device access, not LAN exposure.

## Install directly on an Android device

Once an APK has been built or provided by a trusted publisher, end users do **not** need a laptop, ADB, or a separate host to install or provision Debian. Debian is downloaded and extracted by the app on the phone.

1. Obtain the Scara Linterm APK from a trusted release or build artifact. The APK is not committed to this source repository.
2. On the device, allow installation from the app that opened the APK (for example, the browser or file manager), then install it.
3. Open Scara Linterm. If prompted, grant root access in the root manager. Debian installation requires root.
4. Optionally select Scara Linterm as the Android Home app if you want to use it as your launcher.
5. Open **App Vault** and choose **Install Debian Trixie**. The app checks for ARM64, downloads the Debian ARM64 archive, and extracts it under `/data/local/debian-trixie`.
6. When the initial Debian setup dialog appears, choose a hostname and username. Set a user password if you want password-authenticated `sudo`; leaving it blank locks password login and keeps `sudo` passwordless. Do not use a blank password if that does not match your security needs.
7. Switch a workspace to **DEB** to open the Debian shell. Linux desktop packages are optional and can be installed from the GUI setup flow.

The root filesystem archive is only the starting point; installing desktop environments and applications uses additional device storage. Keep the device online during setup and allow enough free space for packages you choose to install.

## Build from source

### Development requirements

- Android Studio with Android SDK Platform 35, or a compatible command-line Android SDK.
- JDK 17.
- Internet access for Gradle and Maven dependency downloads.
- The repository's Gradle wrapper downloads Gradle 9.7.1 automatically.

### Build a debug APK

Open the repository folder in Android Studio and allow Gradle sync to finish, or run from the repository root:

```bash
./gradlew :app:assembleDebug
```

On Windows:

```bat
gradlew.bat :app:assembleDebug
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Copy that APK to an Android device and install it. No separate Debian image needs to be built or copied from the development machine.

### Build a release variant

```bash
./gradlew :app:assembleRelease
```

The current Gradle configuration signs the release variant with the debug signing config for development convenience. **Do not publish that artifact as a production release.** Configure a private release keystore, protect its credentials outside the repository, and verify Android distribution and permission-policy requirements before publishing.

## Repository layout

```text
.
├── app/
│   └── src/main/
│       ├── java/com/rootterm/launcher/
│       │   ├── data/       # app data and service autostart database
│       │   ├── shell/      # chroot, PTY, root, and bridge logic
│       │   └── ui/         # Compose UI and native VNC client
│       └── res/            # Android resources
├── docs/
│   └── scara-linterm-preview.svg
├── gradle/
│   └── wrapper/
├── .gitignore
├── build.gradle.kts
└── settings.gradle.kts
```

## Safety notes

- Review every root permission prompt. Root gives the app privileged access to the device.
- Debian services still use the Android kernel and share the host process environment; mount namespaces are used for isolation but are not a VM boundary.
- Do not enable services that compete with Android's Wi-Fi, network, init, or security services.
- Test root-dependent features on a device you can recover before relying on them. Behavior varies by Android ROM, root manager, and kernel.
- Debian package repository errors (such as missing repository signing keys) are separate from the launcher and service manager; review third-party repository configuration before installing packages.

## License

No license is declared in this repository yet. Check with the project owner before redistributing source or binaries.
