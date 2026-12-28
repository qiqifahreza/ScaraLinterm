<div align="center">

<img src="docs/scara-linterm-preview.svg" width="100%" alt="Scara Linterm 1.3.0 beta — Debian on your Android home screen">

# Scara Linterm

**Open your phone to a shell. Keep Android apps and Linux windows one swipe away.**

[Download Beta 2](https://github.com/qiqifahreza/ScaraLinterm/releases/tag/v1.3.0-beta.2) · [First launch](#first-launch) · [Upgrading from the debug beta](#moving-from-the-debug-beta) · [Build](#build-from-source) · [Bahasa Indonesia](#mulai-dalam-bahasa-indonesia)

</div>

Scara Linterm turns your Android home screen into a terminal workspace. Start in Kitty, switch to an Android shell, then open a Linux GUI app in its own window. Your original terminal stays where you left it.

> [!IMPORTANT]
> **1.3.0 is a beta for testing.** The bundled Debian environment needs a rooted ARM64 phone with Android 12 or later. The beta APK now uses the permanent release certificate. Use a device you can recover and keep your existing launcher installed.

## One phone, three workspaces

| Where to go | What you can do |
| --- | --- |
| **WS 1 · Home** | Choose Kitty or the built-in TTY. Fish appears as a shell option when installed. Two rows keep Esc, Tab, Ctrl, Home, End and arrows within reach. |
| **WS 2 · Debian** | Keep a second session open for logs, package management or a long-running process. |
| **WS 3 · Android** | Switch to Android tools without closing your Debian session. Shell access depends on your permissions. |
| **WS −1 · Vault** | Change the home terminal, configure your Debian account and manage supported services and autostart. |
| **Overview** | Search Android apps and Debian desktop entries, switch workspaces and revisit running Linux windows. |

## What’s new in Beta 2

**Already running signed Beta 1?** Install Beta 2 directly over it. Your Debian account, packages and files stay in place. On the POCO X6 Pro, systemd kept running through the update.

- **App drawer** now finds more Linux icons, including Kitty, XTerm and UXTerm, and supports PNG, SVG and XPM.
- **Vault → Uninstall** lets you remove Debian before uninstalling Scara. Switch your Home app first and back up your files. Cancelling the final Android dialog cannot restore Debian.
- **Keeping Debian?** Uninstall through Android Settings. Reinstall Scara and grant root to reuse an intact installation.

## Moving from the debug beta

The Android package name is unchanged but the signing certificate is new. **Back up your data before uninstalling the debug APK.** Select another Home app first. Android will not install the release over a debug-signed copy. Removing the APK clears launcher settings and can leave the old Debian directory intact. Never delete a mounted Debian directory. Existing Debian installations skip the new wizard.

Release certificate SHA-256

```text
51:69:65:CA:E1:B8:B5:37:A0:09:4E:50:29:E4:26:F4:49:89:F2:42:ED:3A:E0:93:BE:5A:26:F2:1D:C3:60:DB
```

## First launch

**No computer, ADB or separate Debian download required.** The APK includes the base system and 207 packages for offline setup.

1. Download [**Scara-Linterm-1.3.0-beta.2-arm64-release.apk**](https://github.com/qiqifahreza/ScaraLinterm/releases/download/v1.3.0-beta.2/Scara-Linterm-1.3.0-beta.2-arm64-release.apk) (about 191 MiB). [Verify SHA-256](https://github.com/qiqifahreza/ScaraLinterm/releases/download/v1.3.0-beta.2/SHA256SUMS).
2. Install and open Scara Linterm. Leave **1.5 GiB free** on internal storage after installing the APK.
3. Grant root through your root manager and reopen the app if necessary. Choose your installer language, time zone, X11 keyboard layout, storage sharing, hostname and user. Review your choices before pressing **Install**.
4. Try the terminal before selecting Scara Linterm as your default Home app. Use **Vault → User / Host Setup** to configure credentials and sudo.

The default is `user@rootterm`. Set an optional password to enable sudo. Root password login stays locked. Android storage sharing is off by default. If setup stops, read the Vault log and retry with **Install Offline**.

### Updates, reinstalls and removal

| Action | What happens to Debian |
| --- | --- |
| Update with the same signing key | Keeps the existing installation, home directory and packages. |
| Uninstall from Android Settings | Removes the app and its local preferences. Debian remains in `/data/local/debian-trixie`. Grant root again after reinstalling to reuse a valid installation. |
| Remove both from Vault (build 5+) | Select another Home app first. In Vault, choose **Hapus Debian & copot aplikasi**. Back up your files and confirm permanent deletion. Android asks to uninstall the app **after** Debian has been removed. |

> [!WARNING]
> Cancelling the final Android dialog leaves the launcher installed with Debian already removed. If cleanup stops on a busy or unknown mount, do not manually delete the directory. Close sessions and inspect the Vault log.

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

**Build checks** · 18 unit tests passed. Debug and release Android Lint reported no issues.

**Clean installation** · The eight-step Android installer completed after removing the previous app and Debian installation on POCO X6 Pro. A custom username and hostname, Jakarta time zone and US X11 layout were verified. Android storage sharing and sudo were left off.

**Still testing** · Other ROMs and root managers, optional sudo credentials, additional layouts and browser sign-in. See the [test log and open issues](BUGS_AND_ISSUES.md).

[Report a beta issue](https://github.com/qiqifahreza/ScaraLinterm/issues/new) with your phone model, Android version, kernel, root manager and the steps to reproduce. Remove tokens, account details and device identifiers from logs.

## Mulai dalam Bahasa Indonesia

> **Versi uji dengan akses root.** Gunakan perangkat yang bisa dipulihkan, hindari akun sensitif, dan pertahankan launcher lama selama pengujian.

**Dari Beta 1 bertanda tangan resmi?** Langsung pasang Beta 2 tanpa mencopot aplikasi. Akun, paket, dan berkas Debian tetap tersedia. Ikon Kitty, XTerm, dan UXTerm kini muncul di laci aplikasi.

Untuk mempertahankan Debian saat mencopot aplikasi, gunakan Setelan Android. Untuk menghapus keduanya, cadangkan data, pilih launcher lain, lalu buka **Vault → Uninstall → Hapus Debian & copot aplikasi**. Membatalkan dialog terakhir Android tidak mengembalikan Debian yang sudah dihapus.

Jika menggunakan APK debug lama, cadangkan data, pilih launcher lain dan copot APK lama terlebih dahulu karena sertifikat berubah. Unduh **APK release** di [rilis beta](https://github.com/qiqifahreza/ScaraLinterm/releases/tag/v1.3.0-beta.2). Pasang, buka, lalu izinkan root. Sisakan ruang internal 1,5 GiB dan pilih bahasa pemasang, zona waktu, keyboard, penyimpanan serta akun. Periksa ringkasan sebelum menekan **Pasang**. Debian dan Kitty sudah ada di APK. Arsip `.tgz` terpisah hanya untuk pengembang.

Coba terminal sebelum menjadikannya launcher utama. Untuk mengatur akun, buka **Vault → User / Host Setup**. Baca [panduan instalasi offline](tools/offline/README.md) untuk persyaratan kernel dan cara mencoba ulang.

## Build from source

<details>
<summary><strong>Developer setup and verification</strong></summary>

Use JDK 17, Android SDK 37, NDK 28.2.13676358, the included Gradle wrapper and GitHub CLI with access to this repository. Set `ANDROID_HOME` or configure `local.properties`.

The large Debian archive is attached to the beta release. Download it once after cloning. Gradle also needs network access the first time it resolves dependencies.

```sh
git clone https://github.com/qiqifahreza/ScaraLinterm.git
cd ScaraLinterm
gh release download v1.3.0-beta.2 --pattern debian-arm64.tgz --dir app/src/main/assets
echo 'fb6a741b8ebdb8895454616bc74aabf9b39d0f440b9255dc7519198f6865118b  app/src/main/assets/debian-arm64.tgz' | sha256sum -c -
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. For release signing and archive preparation, see [offline build notes](tools/offline/README.md). Keep signing credentials outside the repository.

</details>

## Credits and licensing

Scara Linterm uses the [Termux terminal emulator](https://github.com/termux/termux-app), a [proot-distro base archive](https://github.com/termux/proot-distro) and packages from [Debian](https://www.debian.org/). See the [native component license](app/src/main/jni/LICENSE.md). No project-wide license has been declared. Review redistribution terms before sharing source or binaries.
