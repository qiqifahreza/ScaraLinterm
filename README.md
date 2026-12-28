<div align="center">

<img src="docs/scara-linterm-preview.svg" width="100%" alt="Scara Linterm 1.3.0 beta — Debian on your Android home screen">

# Scara Linterm

**Open your phone to a shell. Keep Android apps and Linux windows one swipe away.**

[Download the beta](https://github.com/qiqifahreza/ScaraLinterm/releases/tag/v1.3.0-beta.1) · [First launch](#first-launch) · [Build](#build-from-source) · [Bahasa Indonesia](#mulai-dalam-bahasa-indonesia)

</div>

Scara Linterm turns your Android home screen into a terminal workspace. Start in Kitty, switch to an Android shell, then open a Linux GUI app in its own window. Your original terminal stays where you left it.

> [!IMPORTANT]
> **1.3.0 is a beta for testing.** The bundled Debian environment needs a rooted ARM64 phone with Android 12 or later. The test APK is debug-signed. Use a device you can recover and keep your existing launcher installed.

## One phone, three workspaces

| Where to go | What you can do |
| --- | --- |
| **WS 1 · Home** | Choose Kitty or the built-in TTY. Fish appears as a shell option when installed. Two rows keep Esc, Tab, Ctrl, Home, End and arrows within reach. |
| **WS 2 · Debian** | Keep a second session open for logs, package management or a long-running process. |
| **WS 3 · Android** | Switch to Android tools without closing your Debian session. Shell access depends on your permissions. |
| **WS −1 · Vault** | Change the home terminal, configure your Debian account and manage supported services and autostart. |
| **Overview** | Search Android apps and Debian desktop entries, switch workspaces and revisit running Linux windows. |

## First launch

**No computer, ADB or separate Debian download required.** The APK includes the base system and 207 packages for offline setup.

1. Download [**RootTermLauncher-1.3.0-offline-debug.apk**](https://github.com/qiqifahreza/ScaraLinterm/releases/download/v1.3.0-beta.1/RootTermLauncher-1.3.0-offline-debug.apk) (about 215 MiB). [Verify SHA-256](https://github.com/qiqifahreza/ScaraLinterm/releases/download/v1.3.0-beta.1/SHA256SUMS).
2. Install and open Scara Linterm. Leave **1.5 GiB free** on internal storage after installing the APK.
3. Grant root through your root manager. Keep the launcher open while Vault prepares Debian. An existing Debian directory is preserved.
4. Try the terminal before selecting Scara Linterm as your default Home app. Use **Vault → User / Host Setup** to configure credentials and sudo.

The initial Debian account is `user@rootterm`. Password login is locked for both user and root. If setup stops, read the Vault log and retry with **Install Offline**.

### Try it in Kitty

```sh
# Check the Debian service manager
cat /proc/1/comm
systemctl is-active dbus.socket

# Inspect Android and Debian processes together. Press q to return.
btop

# Open Android Settings from Debian
pm launch com.android.settings
```

Want just Debian processes? Run `/usr/bin/top`. Once VS Code and Firefox are installed, run `refresh`, open a fresh shell and try `code .`. HTTP links sent through the supported browser integration can open in a separate Firefox window. Further links reuse it.

## What travels inside the APK?

| Included offline | Install separately |
| --- | --- |
| Debian 13 Trixie, systemd, D-Bus | Firefox, VS Code, Fish |
| Kitty, Zsh, top, btop | Snap packages, LAMPP and other servers |
| X11, TigerVNC, Openbox | Package updates and your own tools |

Debian runs in a chroot and shares the Android kernel. Its systemd runs as PID 1 in a private PID namespace. Android keeps its own init. Root access alone cannot guarantee cgroup v2, namespace support or full Snap confinement.

> [!WARNING]
> Root and the Android command bridge give this app extensive access to the phone. Treat installed Debian software as trusted code. Avoid sensitive accounts during beta testing. Uninstalling the APK can leave Debian files under `/data/local/debian-trixie`.

## Beta field notes

**POCO X6 Pro** · The offline installer finished in **72 seconds** in an isolated directory. Kitty ran Zsh over X11. The systemd target and D-Bus socket were active, and Android SELinux remained enforcing. Installation time varies by device.

**Build checks** · 15 unit tests passed. Debug and release Android Lint reported no issues.

**Still testing** · First launch on clean phones, more ROMs and root managers, and account sign-in through external browsers. See the [test log and open issues](BUGS_AND_ISSUES.md).

[Report a beta issue](https://github.com/qiqifahreza/ScaraLinterm/issues/new) with your phone model, Android version, kernel, root manager and the steps to reproduce. Remove tokens, account details and device identifiers from logs.

## Mulai dalam Bahasa Indonesia

> **Versi uji dengan akses root.** Gunakan perangkat yang bisa dipulihkan, hindari akun sensitif, dan pertahankan launcher lama selama pengujian.

Unduh **APK debug** di [rilis beta](https://github.com/qiqifahreza/ScaraLinterm/releases/tag/v1.3.0-beta.1). Pasang, buka, lalu izinkan root. Sisakan ruang internal 1,5 GiB dan biarkan Vault terbuka sampai instalasi selesai. Debian dan Kitty sudah ada di APK. Arsip `.tgz` terpisah hanya untuk pengembang.

Coba terminal sebelum menjadikannya launcher utama. Untuk mengatur akun, buka **Vault → User / Host Setup**. Baca [panduan instalasi offline](tools/offline/README.md) untuk persyaratan kernel dan cara mencoba ulang.

## Build from source

<details>
<summary><strong>Developer setup and verification</strong></summary>

Use JDK 17, Android SDK 37, NDK 28.2.13676358, the included Gradle wrapper and GitHub CLI with access to this repository. Set `ANDROID_HOME` or configure `local.properties`.

The large Debian archive is attached to the beta release. Download it once after cloning. Gradle also needs network access the first time it resolves dependencies.

```sh
git clone https://github.com/qiqifahreza/ScaraLinterm.git
cd ScaraLinterm
gh release download v1.3.0-beta.1 --pattern debian-arm64.tgz --dir app/src/main/assets
echo 'fb6a741b8ebdb8895454616bc74aabf9b39d0f440b9255dc7519198f6865118b  app/src/main/assets/debian-arm64.tgz' | sha256sum -c -
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. For release signing and archive preparation, see [offline build notes](tools/offline/README.md). Keep signing credentials outside the repository.

</details>

## Credits and licensing

Scara Linterm uses the [Termux terminal emulator](https://github.com/termux/termux-app), a [proot-distro base archive](https://github.com/termux/proot-distro) and packages from [Debian](https://www.debian.org/). See the [native component license](app/src/main/jni/LICENSE.md). No project-wide license has been declared. Review redistribution terms before sharing source or binaries.
