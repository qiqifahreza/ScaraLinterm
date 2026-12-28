# RootTermLauncher 1.3.0 — Debian offline

## Di perangkat pengguna

Pasang APK, buka launcher, izinkan root dan ikuti delapan tahap pemasang dan biarkan aplikasi terbuka sampai selesai. APK menyertakan Debian Trixie ARM64, systemd, D-Bus, X11, Openbox, Kitty, Zsh, top dan btop. WS 1 otomatis memilih Kitty bila tersedia. Akun lokal awal bernama `user` dan hostname `rootterm`. Sandi root terkunci. Akun pengguna dapat memakai sandi opsional untuk sudo. Atur kredensial dan akses sudo dari **Vault → User / Host Setup** sesuai kebutuhan. Akun bawaan tidak diberi sudo tanpa sandi saat instalasi.

- Minimal Android 12 (API 31). Debian membutuhkan ARM64, akses su yang mendukung -mm, tar gzip, chroot, unshare, cgroup v2 serta izin mount dan namespace yang sesuai. Pemeriksaan awal meminta ruang kosong internal 1,5 GiB setelah APK terpasang.
- Saat pertama dibuka dengan akses root dan belum ada Debian, installer meminta konfirmasi di halaman Ringkasan, menyiapkan direktori sementara lalu memindahkannya ke /data/local/debian-trixie setelah semua pemeriksaan lulus. Direktori lama tidak diganti. Jika pemasangan gagal, periksa log di Vault dan gunakan **Install Offline**. Jika Debian sudah terpasang tetapi systemd gagal mulai, periksa kondisi kernel dan log sebelum menggunakan opsi setup systemd.
- Pengguna tetap memilih launcher HOME dan izin di Android. Aplikasi tambahan seperti VS Code, Firefox, Fish, Snap, server dan paket LAMPP tidak ikut terpasang. Pemasangan tambahan serta pembaruan APT dapat memerlukan koneksi. Dukungan AppArmor dan Snap mengikuti kernel masing-masing.
- Menghapus APK tidak otomatis menghapus sistem Debian di /data/local. Pemasangan ulang tidak memigrasikan paket tambahan dari perangkat lain.

## Untuk pemelihara

Setelah clone, unduh debian-arm64.tgz dari rilis v1.3.0-beta.1 ke app/src/main/assets/ sesuai petunjuk README utama. Ekstensi tgz mempertahankan data gzip saat pengemasan Android. Untuk memeriksa ulang, bandingkan SHA-256 aset sumber dengan hasil ekstraksi APK dan konstanta DebianChrootManager.SHA256. Verifikasi menggunakan versi Python 3.11+ dan Gradle wrapper proyek.

Basis bersih berasal dari [Termux proot-distro v4.26.0](https://github.com/termux/proot-distro/releases/download/v4.26.0/debian-trixie-aarch64-pd-v4.26.0.tar.xz). SHA-256 tersemat di pack.py. Indeks paket Debian trixie/main ARM64 21 November 2026 diverifikasi dengan kunci arsip Debian dari basis tersebut. Daftar URI berasal dari apt-get --print-uris --no-install-recommends pada basis bersih. fetch.py hanya menerima indeks tersemat dan memeriksa SHA-256 setiap paket. Tidak ada file dari instalasi Debian pengguna dalam arsip.

Untuk membangun ulang dari direktori app/build/offline, siapkan base.tar.xz dan Packages.xz yang sesuai. Jalankan `python3 ../../../tools/offline/fetch.py` lalu `python3 ../../../tools/offline/pack.py`. Jika mirror sudah mengganti versi, gunakan snapshot yang sesuai atau verifikasi InRelease baru, buat ulang rencana APT, perbarui hash dan uji instalasi dari awal. Jangan lewati validasi checksum. Skrip bootstrap dipaketkan di /opt dan dijalankan di namespace privat tanpa jaringan. Tidak ada layanan yang sengaja dimulai saat pemasangan paket.

Dari akar proyek, jalankan `bash gradlew assembleDebug testDebugUnitTest lintDebug assembleRelease lintRelease`. Periksa hasil dengan `unzip -p app/build/outputs/apk/debug/app-debug.apk assets/debian-arm64.tgz | sha256sum`. Untuk distribusi, gunakan kunci rilis sendiri melalui ROOTTERM_KEYSTORE, ROOTTERM_STORE_PASSWORD, ROOTTERM_KEY_ALIAS dan ROOTTERM_KEY_PASSWORD. Simpan kunci yang sama untuk pembaruan berikutnya. Tinjau lisensi aplikasi dan paket Debian serta siapkan sumber terkait sebelum distribusi publik.

Profil awal diterapkan oleh personalize.sh di namespace instalasi. Zona waktu dan layout X11 berlaku di Debian. Mount /sdcard bersifat opsional. Untuk build pemilik proyek, jalankan bash tools/sign-release.sh. File release.p12 dan store.pass harus disimpan terpisah dari repository.

**Beta 1 · build 4** — Arsip offline dipertahankan. Profil pengguna ditambahkan setelah ekstraksi. [Catatan pengujian](../../BUGS_AND_ISSUES.md)
