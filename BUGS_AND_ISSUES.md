# Scara Linterm 1.3.0 Beta 2 — App Drawer dan penghapusan lewat Vault

**Build lokal 5** — Pembaruan APK bertanda tangan di POCO X6 Pro mempertahankan inode direktori Debian, PID systemd dan akun pengguna. Lint debug dan release bersih. Pembaruan tidak memicu pemasang.

| ID | Prioritas | Status |
|---|---|---|
| RT-55 | P2 | Diperbaiki. Kitty menggunakan ikon 256 px, UXTerm dan XTerm memakai nama mini.xterm. Pencarian lama melewatkan ukuran 256, SVG dan XPM. Keempat aplikasi Linux di drawer POCO sekarang menampilkan ikon asli. |
| RT-56 | P1 | Vault → Uninstall menyediakan penghapusan eksplisit. Launcher utama wajib diganti dahulu. Uji batal pada POCO mempertahankan Debian. Direktori tiruan tanpa penanda dan mount asing ditolak. Penghapusan direktori tiruan yang valid mempertahankan file uji di penyimpanan bersama. Penghapusan penuh instalasi aktif tidak diuji. |
| RT-57 | P2 | Uninstall langsung dari Setelan Android mempertahankan Debian. Setelah instalasi ulang, beri akses root lagi. Rootfs yang dikenali dipakai kembali. Profil launcher khusus Android dapat direset oleh uninstall. |

# Scara Linterm 1.3.0 Beta 1 — release signing dan instalasi terpandu

**Status terkini** — APK release versionCode 4 memakai sertifikat Scara Linterm. Instalasi bersih melalui UI Android berhasil di POCO X6 Pro, termasuk profil non-default. Sebanyak 18 tes unit lulus dan Lint debug serta release bersih. Hasil lama di bawah dipertahankan sebagai riwayat.

| ID | Prioritas | Status |
|---|---|---|
| RT-48 | P1 | Signing permanen diterapkan. APK debug harus dicopot sebelum migrasi. Cadangkan data dan pilih HOME alternatif terlebih dahulu. Kunci privat dan sandi tidak masuk Git. |
| RT-49 | P1 | Pemasang delapan tahap EN/ID teruji pada Android. Tahap penyimpanan memakai direktori internal dan opsi bind Android. Tidak ada format partisi. Uji dengan akun khusus, zona Asia/Jakarta, keyboard US, sudo dan mount Android nonaktif. |
| RT-50 | P2 | Setelah instalasi, systemd PID 1 privat dan dbus.socket aktif, tanpa unit gagal. Audit dpkg bersih. Kitty, Zsh dan btop berjalan. Init Android tetap init dan SELinux Enforcing. |
| RT-51 | P2 | Terverifikasi. Tampilan kernel kini sama dengan uname -r pada perangkat walaupun /boot Debian kosong. |
| RT-52 | P2 | Bridge sempat gagal menemukan root saat file su tidak terlihat melalui stat. Sesudah memakai su yang lolos pemeriksaan uid=0, pm path kembali berhasil dari akun Debian biasa. |
| RT-53 | P2 | Setiap folder Git memiliki README. Task prepareScaraResources mengecualikan Markdown dari res karena AAPT menolak file tersebut. |
| RT-54 | P2 | Pengujian lanjut diperlukan untuk sandi sudo, wilayah dan keyboard lain, variasi ROM, serta root manager lain. |

## Riwayat build debug 1.3.0

## Pengujian instalasi bersih pada POCO X6 Pro

| ID | Prioritas | Status dan bukti |
|---|---|---|
| RT-44 | P1 | Diperbaiki. Installer membawa basis Trixie ARM64 dan 207 paket dengan checksum terverifikasi. Instalasi aset APK di direktori sementara terpisah tanpa jaringan berlangsung 72 detik. Audit dpkg bersih. Arsip dalam APK debug dan release identik dengan aset sumber. |
| RT-45 | P1 | Diperbaiki pada uji terisolasi. Rootfs memerlukan bind mount privat sebelum unshare. systemd menjadi PID 1, rootterm.target dan dbus.socket aktif. Aturan runtime melewati systemd-modules-load saat berjalan di container. Uji ulang tidak menampilkan unit gagal. Init Android dan SELinux Enforcing dipertahankan. |
| RT-46 | P2 | Implementasi otomatis saat aplikasi pertama kali dibuka dengan root. Akun lokal user dan hostname rootterm tersedia. Kitty berhasil menjalankan Zsh pada X11 di rootfs bersih. Pengujian memakai installer dan skrip terisolasi, belum mencakup alur UI instalasi baru pada Android lain. Debian yang sudah ada tidak ditimpa. |
| RT-47 | P1 | Kunci rilis permanen sudah dibuat pada build berikutnya. Tetap tinjau izin bridge root, lisensi serta distribusi sumber paket. Uji berikutnya perlu mencakup implementasi root dan kernel lain. |

Direktori uji dan cgroup sementara dibersihkan. Debian utama beserta snapd tetap berjalan. Tidak ada penggantian APK launcher utama selama uji instalasi bersih ini.

## Pengujian terminal dan WM pada POCO X6 Pro

APK debug terpasang dengan sertifikat yang sama. Build terakhir lulus `assembleDebug testDebugUnitTest lintDebug` dengan 13 tes dan tanpa temuan Lint debug. Pengujian memakai USB tanpa reboot.

| ID | Prioritas | Status dan bukti |
|---|---|---|
| RT-40 | P2 | Teruji untuk TTY dan Kitty. Vault → Home Terminal menyimpan pilihan WS 1 Debian. Kitty tertanam di beranda dan tidak masuk hitungan WM. TTY tetap tersedia. Fish memakai shell interaktif di PTY dan belum diuji karena belum terpasang. |
| RT-41 | P2 | Diperbaiki untuk aplikasi terindeks. Validasi symlink dilakukan di Debian. Dari TTY, `code .` membuka direktori uji di display 3. `xdg-open` HTTP dari lingkungan display tersebut membuka Firefox di display 4. Overview menghitung 2 WM. Permintaan berikutnya memakai bus pengguna dan PATH Debian. Dua URL lokal berturut-turut memakai PID Firefox dan display yang sama pada uji terpisah. Login akun dan aplikasi yang melewati xdg-open atau BROWSER belum diuji. |
| RT-42 | P2 | Teruji. `top` dan `btop` interaktif tanpa argumen membuka workspace sementara dengan UID 65534, grup baca proses Android 3009 dan no-new-privs. Terlihat system_server, surfaceflinger dan aplikasi Android. Nama pengguna mengikuti pemetaan UID Debian. Fokus keyboard pulih dan q kembali ke Kitty. Untuk tampilan khusus Debian gunakan `/usr/bin/top` atau `/usr/bin/btop`. |
| RT-43 | P2 | Teruji dari pengguna scara. `pm path com.android.settings` menemukan APK. `am start -a android.settings.SETTINGS` dan pintasan RootTerm `pm launch com.android.settings` membuka Setelan. `am launch` memakai pintasan yang sama. |

Sesudah instalasi aplikasi GUI baru, jalankan `refresh` untuk mengindeks ulang dan buka shell baru. Deteksi otomatis mencakup executable langsung di /usr/bin dari entri desktop nonterminal dan beberapa nama umum. Untuk perintah lain gunakan `desktop nama-aplikasi`. Pemisahan browser memakai Firefox untuk HTTP(S). Tidak ada pemisahan otomatis untuk setiap jendela X11 anak.

Pada sesi ini systemd tetap PID 1 Debian dan snapd aktif. Vault menampilkan AUTO OFF untuk apache2, mariadb, ssh dan cron. Keempat unit berstatus inactive saat diperiksa. Pengaturan tersebut tidak diubah dan uji reboot lama di bawah ini merupakan riwayat.

## RT-34 — pengujian AppArmor di VM lokal

**Terblokir di chroot, terverifikasi di VM sementara.** Pada POCO X6 Pro, QEMU TCG dengan kernel tamu Ubuntu ARM64 menghasilkan snap debug confinement = strict dan AppArmor support-level:full. Profil enforce menolak berkas uji dan mengizinkan berkas kontrol. Kernel host tetap 6.1.138-android14-Wild dengan SELinux Enforcing. Setelah VM dimatikan, Snap chroot tetap partial dan keempat layanan Vault aktif. Belum ada uji aplikasi Snap strict atau VM persisten. [Metode dan batasan](tools/apparmor/README.md) · [Log perangkat](tools/apparmor/poco-guest.log)

## Uji reboot Snap dan empat layanan Vault — 22 Desember 2026

**Lulus pada reboot kedua setelah perbaikan.** RootTermLauncher tetap HOME default. Inisialisasi berlangsung setelah pengguna pertama kali membuka kunci. Pemeriksaan awal memakai systemctl dan findmnt sebelum menjalankan perintah snap, tanpa memulai layanan secara manual.

| ID | Prioritas | Status dan bukti |
|---|---|---|
| RT-35 | P1 | Diperbaiki. Reboot pertama hanya mengaktifkan snapd.socket. snapd.service inactive dan mount paket kosong hingga snap list dijalankan. [debian-init.sh](app/src/main/assets/debian-init.sh) kini menambahkan snapd.service ke rootterm.target.wants bila paket terpasang dan unit diaktifkan. Systemd mengatur soket dan mount melalui dependensi asli. Reboot kedua menghasilkan snapd aktif dan tiga mount otomatis. |
| RT-36 | P1 | Diperbaiki. Aturan tmpfiles Debian menetapkan izin 0666 pada /dev/fuse yang sebelumnya memakai inode Android. Skrip kini membuat node tersendiri pada tmpfs privat memakai nomor perangkat FUSE host. Pada reboot kedua, inode Android 19:1217 tetap 0600 sebelum dan sesudah unlock. Inode Debian 1048637:8 terpisah. SELinux tetap Enforcing. |

### Pengukuran pascareboot kedua

Pada uptime Android 54 detik, PID 1 Android adalah init dan PID 1 Debian adalah systemd. Systemd melaporkan running dengan 0 unit gagal. Waktu di bawah berasal dari ActiveEnterTimestampMonotonic, dibulatkan ke detik sejak boot, bukan durasi startup layanan.

| Unit | Aktif sejak | Verifikasi |
|---|---:|---|
| snapd.socket | 41,75 dtk | Aktif sebelum perintah Snap pertama |
| cron.service | 42,16 dtk | running, PID Debian 155 |
| ssh.service | 42,39 dtk | running, konfigurasi sshd -t lulus |
| apache2.service | 42,50 dtk | running, HTTP 200 pada 127.0.0.1 port 80 |
| mariadb.service | 44,95 dtk | running, mariadb-admin ping menjawab mysqld is alive |
| snapd.service | 45,35 dtk | running, PID Debian 125 |

- core 17290, snapd 28331 dan hello-world 29 terpasang melalui fuse.squashfuse sebelum pemanggilan pertama. Pengguna biasa scara menjalankan snap run hello-world sesudah kedua reboot dan menerima Hello World! dengan kode keluar 0. Pada reboot pertama daemon diaktifkan lewat soket oleh snap list.
- Paket uji hello-world dihapus setelah pengujian. core dan snapd dipertahankan. Keempat pilihan AUTO tetap 1 seperti sebelum pengujian. Layanan tetap aktif dan systemd melaporkan 0 unit gagal.
- Apache melaporkan AH00558 karena ServerName global belum ditetapkan. Syntax OK dan HTTP 200. Konfigurasi pengguna Listen 80 dipertahankan. Hanya koneksi lokal yang diuji. Snap masih menggunakan confinement partial karena RT-34.
- SHA-256 APK debug terpasang dan lokal sama, yaitu `7d137f73813e02b5ed94b96087574cfb44889fcc49d9c113c5bc6969d976689d`. Build debug/release serta Lint lulus, 10 tes unit lulus dari cache dan alignment native kedua APK lulus. [APK sebelum perbaikan](app/build/backup/before-snap-boot.apk).

## Workspace, keyboard dan Snap pada POCO X6 Pro

| ID | Status | Perubahan dan verifikasi |
|---|---|---|
| RT-30 | Selesai | Vault menjadi workspace virtual -1 di sebelah kiri WS 1. Ketuk tab atau geser kanan dari WS 1. Geser kiri dari Vault menuju WS 1. Back dan Close kembali ke terminal asal. Indeks terminal dan PTY disimpan terpisah. |
| RT-31 | Selesai | Dua baris tombol tanpa gulir horizontal. Uji HOME dan END di Zsh mengubah WS menjadi echo WSOK dan menghasilkan WSOK. [Bukti layar](app/build/reports/device/keys.png). |
| RT-32 | Berfungsi dengan isolasi parsial | Kernel tidak menyertakan SquashFS. Instalasi squashfuse dari Debian dan akses root ke /dev/fuse privat memungkinkan mount fuse.squashfuse. Empat tautan rusak di /usr/local/bin dipindahkan ke /var/backups/rootterm-snap-links di POCO. File asli /opt/snaps tidak dihapus. |
| RT-33 | Selesai dan teruji setelah reboot | snap-confine gagal pada pivot_root karena mount induk /data dibagikan. Skrip startup kini memisahkan propagasi /data dalam namespace baru sebelum chroot. Mount /data Android tetap shared. Uji pengguna biasa menjalankan snap run hello-world menghasilkan Hello World! |
| RT-34 | Terblokir oleh kernel | CONFIG_SECURITY_APPARMOR tidak disertakan dalam kernel 6.1.138-android14-Wild. Unit apparmor.service tetap masked. Paket userspace saja tidak menyediakan penegakan AppArmor. SELinux Android tetap Enforcing. Vault menampilkan Unsupported kernel. |

Hasil akhir transaksi Snap nomor 4 menunjukkan hello-world revisi 29 berhasil dipasang. Paket uji sudah dihapus. Sesuai pilihan pengguna, Snap core 17290 dan snapd 28331 dipertahankan. Paket Debian snapd dan squashfuse juga dipertahankan. Perintah snap debug confinement melaporkan partial. Gunakan hanya paket tepercaya. Dukungan AppArmor penuh memerlukan lingkungan dengan kernel yang menyertakan dan mengaktifkan AppArmor, misalnya VM Debian terpisah.

Skrip startup terpasang dan langkah mount privat telah diuji dalam namespace sementara. Uji eksekusi Snap dilakukan pada sesi Debian aktif. Uji reboot lanjutan tercatat pada RT-35 dan RT-36. Pada instalasi baru, pastikan paket Debian snapd, squashfs-tools dan squashfuse tersedia sebelum menjalankan manager. Tidak ada modifikasi kernel atau kebijakan SELinux.

APK debug pada uji Vault sebelumnya cocok dengan SHA-256 lokal `dc16f9ee5cbca09e6a4b8d8c68d74944286da66860a8a68cc5751e676a766bf1`. Build debug dan release, 10 tes unit, Lint kedua varian dan pemeriksaan alignment native lulus. [Backup sebelum perubahan Vault](app/build/backup/before-vault.apk).

## Riwayat uji reboot awal POCO X6 Pro melalui USB (21 Desember 2026)

**Lulus setelah perbaikan.** RootTermLauncher harus menjadi HOME default. Pada perangkat ini, inisialisasi Debian dan autostart Vault berjalan setelah pembukaan kunci Android pertama. Saat RUNNING_LOCKED belum ada proses launcher atau systemd Debian. Tidak ada perintah manual untuk membuka launcher atau memulai layanan setelah reboot kedua.

| ID | Prioritas | Status | Temuan dan tindakan |
|---|---|---|---|
| RT-28 | P1 | Diperbaiki dan diuji ulang | Pada reboot pertama, HOME terbuka tetapi Debian gagal memasang tmpfs karena Android tidak menyediakan /dev/shm. Bind mount /dev menutupi direktori yang sebelumnya dibuat. Debian sekarang membuat devpts dan shm hanya dalam /dev privat lewat debian-init.sh. Mount rootfs dibuat privat agar submount tidak muncul dua kali. |
| RT-29 | P2 | Diperbaiki dan diuji | Hasil systemctl start saat autostart sebelumnya diabaikan. Launcher kini memeriksa hasil perintah dan ActiveState setiap unit yang dipilih. Kegagalan ditampilkan dalam log Vault. Tes unit mencakup unit aktif, nonaktif, tanpa status, dan daftar kosong. |

| Tahap | Bukti |
|---|---|
| Sebelum pengujian | Keempat layanan inactive dan seluruh pilihan AUTO mati. Hanya AUTO cron yang diaktifkan sementara. Sebelum reboot, cron dipastikan inactive. |
| Reboot pertama | MainActivity tampil otomatis. Vault mencatat kegagalan mount dan launcher membuka shell Android root. |
| Reboot kedua dengan APK perbaikan | Android membuka MainActivity setelah unlock. Proses launcher 4790, systemd 7375 pada host dan PID 1 di Debian. PID 1 Android tetap init. systemctl is-system-running menghasilkan running dan tidak ada unit gagal. |
| Autostart positif | cron.service aktif dengan MainPID 103 di Debian. Vault menampilkan active dan AUTO:ON. [Bukti layar Vault](app/build/reports/device/poco-reboot-cron.png). |
| Kontrol negatif | Apache, MariaDB dan SSH tetap inactive dengan MainPID 0. Autostart positif untuk ketiga layanan tersebut tidak diuji. |
| Kondisi akhir | AUTO cron dimatikan kembali dan cron dihentikan lewat Vault. SQLite menunjukkan semua pilihan bernilai 0. systemctl mengonfirmasi semua layanan uji inactive, systemd tetap running, dan HOME tetap RootTermLauncher. |

## Perbaikan Lint

| Temuan | Jumlah awal | Status dan tindakan |
|---|---:|---|
| OldTargetApi | 1 | Selesai. Target SDK 37. |
| UnusedAttribute | 1 | Selesai. Hapus override callback Back yang tidak diperlukan. Navigasi Back dari Vault diuji. |
| AndroidGradlePluginVersion | 1 | Selesai. Wrapper Gradle 9.9.4 dengan SHA-256 distribusi. |
| GradleDependency | 5 | Selesai. Compile SDK 37, core-ktx 1.20.0, lifecycle-runtime-ktx dan lifecycle-viewmodel-compose 2.11.1, activity-compose 1.13.1. |
| Aligned16KB | 3 | Selesai. Ambil hanya classes.jar dari AAR emulator. JNI Termux berasal dari build NDK lokal. ELF 64-bit dan alignment ZIP lulus di kedua APK. |
| DataExtractionRules | 1 | Selesai. Aturan cloud backup dan transfer mengecualikan skrip lingkungan shell dan token sesi Shizuku. |

Pemeriksaan AndroidX baru juga menemukan empat masalah. Locale sekarang mengikuti konfigurasi Compose, ukuran pratinjau mengikuti ukuran aktual drawer, dan panggilan super.onCleared kosong dihapus. Tidak ada baseline atau penonaktifan pemeriksaan Lint yang ditambahkan.

Verifikasi dengan `bash gradlew --offline assembleDebug testDebugUnitTest lintDebug lintRelease assembleRelease`. Versi SDK, NDK, Gradle dan dependensi harus tersedia di cache untuk mode offline. Laporan lokal tersedia untuk [debug](app/build/reports/lint-results-debug.html), [release](app/build/reports/lint-results-release.html) dan [JUnit](app/build/reports/tests/testDebugUnitTest/index.html). Gradle masih melaporkan penggunaan API usang Configuration.setVisible oleh plugin Android internal. Ini terpisah dari 12 temuan Lint. Periksa [laporan Gradle](build/reports/problems/problems-report.html) sebelum migrasi Gradle mayor.

## Systemd dan systemctl Debian asli

| ID | Status | Hasil |
|---|---|---|
| RT-24 | Selesai dan diuji | Skrip tiruan systemctl tidak lagi dibuat. Hanya versi lama dengan SHA-256 yang dikenal dipindah ke /usr/local/bin/systemctl.rootterm-legacy. Terminal memakai /usr/bin/systemctl paket Debian 257.13-1~deb13u1. |
| RT-25 | Selesai dan diuji | RootTerm menjalankan satu systemd sebagai PID 1 dalam namespace PID, mount, UTS, IPC dan cgroup privat. Terminal dan proses GUI masuk dengan nsenter. Android tetap menjalankan init sebagai PID 1. |
| RT-26 | Selesai dan diuji | Vault membaca empat status layanan dalam satu pemanggilan systemctl show. Tidak ada polling daemon baru. SQLite tetap menyimpan pilihan autostart launcher. |
| RT-27 | Selesai dan diuji | Saat uji integrasi, GUI gagal karena /tmp privat berbeda dari direktori yang dilihat Android. Persiapan dan peluncuran GUI kini berjalan dalam namespace yang sama dengan skrip di /run/rootterm. Uji buka dan tutup Openbox melalui VNC berhasil. |

### Pengoperasian

Di terminal Debian, jalankan `systemctl is-system-running`, `systemctl --user is-system-running`, `systemctl --failed` atau `systemctl status nama.service`. Untuk aksi administratif gunakan hak Debian yang sesuai, misalnya `sudo systemctl restart nama.service`. Perintah mengembalikan hasil aktual dari systemd. Vault membatasi kontrolnya pada Apache, MariaDB, SSH dan cron.

Manager memakai rootterm.target dengan basic.target dan soket D-Bus. Target ini sengaja tidak menarik seluruh multi-user.target. Unit yang hanya diaktifkan untuk multi-user.target belum tentu dimulai saat launcher membuka Debian. Untuk unit milik sendiri yang perlu aktif bersama manager, gunakan WantedBy=rootterm.target pada bagian Install unit tersebut lalu aktifkan dengan systemctl enable. Autostart Vault bekerja terpisah saat inisialisasi launcher. Manajer dapat tetap hidup setelah UI ditutup.

Prasyarat mencakup root, cgroup v2 yang dapat ditulis, dukungan unshare dan nsenter, serta paket systemd dan dbus. Untuk rootfs yang belum menyediakannya, Vault menawarkan SETUP / RETRY SYSTEMD. Periksa /var/log/rootterm-init.log jika gagal. Skrip ada di [debian-manager.sh](app/src/main/assets/debian-manager.sh) dan [debian-init.sh](app/src/main/assets/debian-init.sh). Rujukan teknis tersedia di [antarmuka container systemd](https://systemd.io/CONTAINER_INTERFACE/).

Isolasi ini memisahkan pengelolaan proses Debian dari init Android. Kernel, jaringan dan penyimpanan bersama tetap dipakai. Ini bukan sandbox keamanan untuk program tidak tepercaya. Pengujian tidak mencakup instalasi baru, perangkat 16 KB, atau sistem Android tanpa kemampuan namespace yang diperlukan.

### Bukti pengujian USB

- POCO X6 Pro 2311DRK48G dengan Android API 36, HyperOS 3.0 dan halaman 4 KB. APK debug diperbarui tanpa uninstall. SHA-256 versi pada uji reboot sebelumnya adalah `a15fa5ef8330f5c8d5b92ae16d29ae8a1b1ba145c453cbca50d33421bc2676cd`. Launcher tetap HOME.
- Uji awal dihentikan dengan systemctl exit di namespace privat. Cgroup uji kembali kosong. Launcher kemudian memulai manager baru dan mempertahankan PID host yang sama setelah pembaruan kedua. /sys dan /proc/sys Debian terbaca read-only.
- [Terminal pada POCO](app/build/reports/device/poco-systemctl.png) menunjukkan manager sistem dan pengguna berstatus running. daemon-reload, pembuatan unit sementara systemd-run, restart dan stop berhasil. Unit berubah dari active ke inactive. Tidak ada unit gagal pada pemeriksaan terakhir.
- Empat layanan Vault menunjukkan inactive, sesuai keluaran systemctl. Tidak ada layanan jaringan pengguna yang dinyalakan untuk pengujian. Setelah uji jendela, proses Xtigervnc, openbox dan obconf berhenti. Tidak ada crash fatal pada log proses yang diperiksa.
- [APK sebelum integrasi](app/build/backup/RootTermLauncher-before-systemd.apk) hanya mencadangkan aplikasi, tidak menyertakan rootfs atau data pengguna. Berkas di direktori build dapat hilang saat clean.

## Riwayat perbaikan RT-01 sampai RT-23


Semua 23 temuan sudah mendapat perubahan kode. Kolom verifikasi membedakan hasil uji dari kasus yang masih perlu diuji. Tingkat keparahan merujuk pada risiko sebelum perubahan.

| ID | Level | Status dan implementasi | Verifikasi dan batasan |
|---|---|---|---|
| RT-01 | P0 | Diamankan dengan menonaktifkan instalasi ulang. Installer menolak direktori lama dan symlink. Tidak ada penghapusan rekursif rootfs. | Tes direktori dan symlink lulus. POCO menampilkan DEBIAN INSTALLED. Penggantian rootfs dan migrasi data tidak disediakan. |
| RT-02 | P1 | URL dan SHA-256 mengikuti metadata Termux. Ekstraksi memakai direktori staging unik, pemeriksaan file, uji chroot, lalu pemindahan tanpa menimpa. | SHA-256 unduhan dan struktur arsip terverifikasi. Tidak melakukan instalasi pada POCO. Perlu uji instalasi baru dan kehabisan ruang di perangkat kosong. Staging yang gagal bisa tertinggal. |
| RT-03 | P1 | Mount wajib berhenti saat gagal dan diperiksa lewat mountinfo. Tidak menghapus symlink pada /dev yang di-bind. | Debian aktif di POCO. Kegagalan mount belum disimulasikan pada perangkat. |
| RT-04 | P1 | Satu Mutex melindungi ketiga operasi provisioning sebelum pemeriksaan root dan dilepas di finally. | Ditinjau pada kode. Ketukan serentak belum diuji di perangkat. |
| RT-05 | P1 | TUI dijalankan langsung lewat enter-shell di PTY Debian khusus. Tidak ada penundaan 400 ms atau penulisan ke terminal aktif. | POCO membuka Htop di WS 4 dari WS 3. Kedua Zsh lama tetap hidup. |
| RT-06 | P1 | Mode dan objek sesi asal dicatat sebelum operasi asinkron. Penggantian dibatalkan bila sesi tidak lagi sama. | Perpindahan biasa lulus di POCO. Pergantian tepat saat mount belum diuji. |
| RT-07 | P1 | Instalasi mempertahankan sesi dan perubahan identitas membuat workspace baru. | Ditinjau pada kode. Identitas pengguna POCO tidak diubah. |
| RT-08 | P1 | Pemilihan dan registrasi display diserialkan lintas instance. Kapasitas penuh ditolak. | Tes pool penuh dan slot sibuk lulus. Satu jendela diuji pada POCO. |
| RT-09 | P1 | runBounded menggabungkan dan menguras keluaran, membatasi hasil dan menghentikan proses pemanggil saat timeout untuk jalur yang diaudit. | Tes stderr 1 MiB dan timeout lulus. Tidak menjamin proses turunan su ikut berhenti. |
| RT-10 | P1 | Build release tidak lagi memakai kunci debug otomatis. | Release tanpa kunci berhasil dibuat unsigned. Debug cocok dengan sertifikat POCO dan pembaruan berhasil. Migrasi kunci produksi belum dilakukan. |
| RT-11 | P1 | libtermux.so dibangun dari sumber Termux v0.118.0 memakai NDK 28 dengan alignment 16 KB. | Pemeriksaan ELF dan ZIP debug serta release lulus. Terminal berfungsi di POCO 4 KB. Belum ada perangkat 16 KB. |
| RT-12 | P2 | Writer diinterupsi saat stop termasuk finally. Koneksi baru memakai objek client baru. | Buka dan tutup VNC lulus di POCO. Belum diuji berulang dengan putus paksa. |
| RT-13 | P2 | Periksa port lokal LISTEN, status skrip, proses server dan aplikasi. | Tes TIME_WAIT dan port remote lulus. obconf berjalan di POCO. Aplikasi yang langsung melakukan fork masih perlu diuji. |
| RT-14 | P2 | Entri dipertahankan sampai penghentian berhasil dan port berhenti mendengarkan. Ada pesan untuk mencoba lagi. | POCO menutup obconf, openbox, dan Xtigervnc. Penolakan root belum diuji. |
| RT-15 | P2 | Mutasi registry dan preview disinkronkan. Preview untuk display yang sudah hilang diabaikan. | Tes 10 operasi registry bersamaan lulus. |
| RT-16 | P2 | Wrapper Shizuku eksplisit meneruskan argumen saat dipanggil. Status proses juga diteruskan. | Build lulus. Belum ada uji layanan Shizuku langsung. |
| RT-17 | P2 | Drawer menampilkan aplikasi launcher nonaktif bertanda ❄ dan aksi Unfreeze. Kedua aksi menyasar profil aplikasi. | Belum diuji pada profil kedua. Tidak menonaktifkan aplikasi pengguna. |
| RT-18 | P2 | Terminal mati ditandai Exited · restart. Pilih workspace untuk membuat PTY baru. | POCO menjalankan exit di WS 2 lalu menghasilkan PID Zsh baru. PID WS 1 tetap. |
| RT-19 | P2 | Log provisioning menunjukkan penyebab jika root atau Debian tidak tersedia. | Ditinjau pada kode. Izin root POCO tidak dicabut. |
| RT-20 | P2 | Ditambahkan dua kelas tes JUnit dan skrip pemeriksaan APK. | 10 tes berhasil, 0 gagal dan 0 dilewati. |
| RT-21 | P3 | Input VNC mengirim satu keysym per Unicode code point. | Tes ASCII, emoji dan Enter lulus. |
| RT-22 | P3 | Pesan fallback force stop mengikuti hasil operasi. | Tes kegagalan dengan output kosong lulus. |
| RT-23 | P3 | Ikon adaptif dengan lapisan monochrome ditambahkan. | Build resource lulus. Peringatan ikon hilang dari Lint. |

## Catatan rilis dan pemeriksaan APK

- POCO X6 Pro 2311DRK48G, HyperOS 3.0, API 36, halaman 4096 byte. APK debug diperbarui lewat USB dengan install -r setelah pencocokan sertifikat. Aplikasi tetap menjadi HOME. Pengujian selesai dengan tiga workspace dan tanpa jendela uji. Tidak ada crash fatal dalam log proses selama pemeriksaan.
- Jalankan `bash gradlew --offline assembleDebug testDebugUnitTest lintDebug assembleRelease` setelah dependensi tersedia. Lihat [hasil unit test](app/build/reports/tests/testDebugUnitTest/index.html) dan [hasil Lint](app/build/reports/lint-results-debug.html).
- Periksa artefak akhir dengan `bash tools/check-native.sh app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/release/app-release-unsigned.apk`.
- Untuk rilis bertanda tangan, sediakan ROOTTERM_KEYSTORE, ROOTTERM_STORE_PASSWORD, ROOTTERM_KEY_ALIAS dan ROOTTERM_KEY_PASSWORD di lingkungan build. Jangan menyimpan rahasia di repositori. APK dengan sertifikat berbeda tidak dapat langsung menggantikan instalasi debug POCO.
- [Metadata Debian sumber](https://github.com/termux/proot-distro/blob/v4.29.0/distro-plugins/debian.sh) merujuk arsip aarch64 v4.26.0. [Sumber JNI](https://github.com/termux/termux-app/blob/v0.118.0/terminal-emulator/src/main/jni/termux.c) disimpan di app/src/main/jni.

## Arsip audit awal

Nama Kotlin relatif terhadap app/src/main/java/com/rootterm/launcher/. VM berarti ui/LauncherViewModel.kt dan Debian berarti shell/DebianChrootManager.kt. Deskripsi dan nomor baris berikut merekam keadaan sebelum perbaikan. Gunakan tabel di atas untuk status terkini.

P0 berarti hentikan penggunaan fitur terkait sampai aman. P1 berarti perbaiki sebelum rilis. P2 berarti jadwalkan pada iterasi berikutnya. P3 berarti dampak kecil. Bukti berasal dari pembacaan kode kecuali bila disebut lain. Risiko bersyarat bergantung pada kondisi perangkat, kegagalan proses, atau urutan eksekusi. Skenario uji berikut merupakan kriteria penerimaan untuk perbaikan.

## P0 · Kritis

### RT-01 · Instalasi ulang berpotensi menghapus data Android

`ui/AppVaultScreen.kt:158–161` dan `MainActivity.kt:135` menghubungkan tombol instalasi ulang langsung ke VM. Debian baris 63–84 memasang beberapa filesystem termasuk bind mount /sdcard dan /dev. Baris 918 menghapus pohon rootfs secara rekursif tanpa memeriksa mount aktif. Jika mount terlihat oleh proses penghapus dan dapat ditulis, penghapusan bisa menjangkau data di luar Debian. Dampak aktual belum diuji.

**Tindakan segera** — Nonaktifkan instalasi ulang. Pisahkan alur instalasi baru dan penggantian. Minta konfirmasi setelah menjelaskan data terdampak, cadangkan data, hentikan proses, lepaskan mount dari yang terdalam dan batalkan jika masih ada mount atau pemeriksaan gagal. Jangan menghapus pohon aktif.

**Uji aman** — Simulasikan daftar mount dan kegagalan unmount menggunakan fungsi tiruan. Pastikan tidak ada operasi penghapusan atau penggantian. Jangan menguji jalur lama pada penyimpanan nyata.

## P1 · Tinggi

| ID | Bukti dan dampak | Perbaikan dan uji penerimaan |
|---|---|---|
| RT-02 | Debian 30–32, 897–945. Instalasi lama dibuang sebelum arsip terbukti valid. Status ekstraksi bisa tertutup perintah berikutnya. Keberadaan bash saja dapat meloloskan instalasi parsial. | Verifikasi arsip dengan digest tepercaya, ekstrak di direktori baru, periksa status setiap tahap dan kelengkapan sistem. Pertahankan versi lama untuk pemulihan. Simulasikan arsip terpotong dan ruang habis. Versi lama harus tetap utuh. |
| RT-03 | Debian 59–84, 456–460. Skrip dapat melanjutkan sesudah mount wajib gagal. Hasil chmod terakhir menentukan laporan sukses. VM 395–404 dapat memulai layanan di lingkungan yang belum siap. | Periksa setiap mount wajib dan hasil akhirnya. Laporkan tahap gagal. Simulasikan kegagalan mount proc dan pastikan autostart dibatalkan. |
| RT-04 | VM 796–844. Pemeriksaan operasi aktif dan penandaan sibuk dipisahkan oleh pemeriksaan root yang dapat menunda coroutine. Dua ketukan dapat memulai dua operasi yang memakai arsip dan direktori sementara sama. | Gunakan satu Mutex dengan tryLock sebelum pemeriksaan awal untuk seluruh operasi dan lepaskan di finally. Uji dua ketukan dengan respons root tertunda. Hanya satu operasi boleh berjalan. |
| RT-05 | VM 737–790, 1008–1021. Membuka TUI dari Android root memutar mode ke Shizuku atau user. Setelah 400 ms perintah dikirim ke sesi mana pun yang aktif, termasuk jika pergantian belum selesai. | Pilih Debian secara eksplisit, tunggu PTY tujuan siap dan periksa identitas sesi sebelum mengirim. Uji semua mode awal, keterlambatan lebih dari 400 ms dan perpindahan workspace. Tidak boleh ada input ke sesi lain. |
| RT-06 | VM 739–790. Mode awal dibaca sebelum beberapa operasi asinkron, tetapi indeks sesi yang diganti baru dibaca setelahnya. Beralih workspace selama proses bisa menutup terminal lain. | Simpan referensi sesi asal sebelum operasi pertama. Batalkan jika sesi berubah. Uji ganti A ke B saat pemeriksaan Debian tertunda. B harus tetap hidup. |
| RT-07 | VM 413–429, 816, 894–900. Menyimpan identitas Debian atau menyelesaikan instalasi mengakhiri semua sesi, termasuk shell Android yang sedang menjalankan pekerjaan. | Pertahankan sesi lain, tawarkan mulai ulang hanya untuk sesi terdampak. Uji simpan identitas dengan pekerjaan aktif di workspace Android. |
| RT-08 | Debian 713–716, 790–801. Saat semua 10 display terpakai, pemilihan kembali ke nomor 1. Dua peluncuran bersamaan juga bisa memilih slot sama sebelum registrasi. | Reservasi slot secara atomik sebelum startup, lepaskan saat gagal dan laporkan kapasitas penuh. Uji pembukaan serentak dan jendela ke-11. Jendela pertama harus tetap sama. |
| RT-09 | Debian 1026–1034 menunggu proses tanpa menguras kedua pipa. `shell/ShellManager.kt:218–225` membaca stdout lalu stderr secara berurutan. Jika pipa penuh, proses dan pemanggil bisa saling menunggu tanpa batas. | Gabungkan atau baca kedua aliran secara paralel, batasi log dan beri tenggat sesuai operasi. Uji proses tiruan yang mengeluarkan banyak stderr dan proses yang tidak selesai. |
| RT-10 | `app/build.gradle.kts:18–23` memakai penandatanganan debug untuk build release. Mesin dengan kunci debug berbeda menghasilkan APK yang tidak bisa saling memperbarui. | Gunakan kredensial rilis konsisten dari penyimpanan rahasia. Periksa sertifikat versi yang sudah beredar sebelum migrasi. Uji pembaruan APK tanpa menghapus data. |
| RT-11 | Lint Aligned16KB melaporkan tiga kali bahwa arm64-v8a/libtermux.so dari terminal-emulator 0.118.0 tidak selaras 16 KB. Ada risiko terminal gagal dimuat pada perangkat dengan ukuran halaman 16 KB. | Gunakan artefak yang mendukung 16 KB atau bangun ulang pustaka native. Periksa APK akhir dan uji pembukaan PTY pada sistem 4 KB dan 16 KB. |

## P2 · Sedang

| ID | Bukti dan dampak | Perbaikan dan uji penerimaan |
|---|---|---|
| RT-12 | `ui/NativeVncClient.kt:106–120,191–198,293–302`. Jika pembacaan gagal, interrupt dilewati. Penulis yang menunggu antrean kosong bisa tertinggal walau socket ditutup. | Simpan referensi thread dan hentikan di finally serta stop. Putuskan koneksi saat idle berulang kali dan periksa jumlah thread kembali ke awal. |
| RT-13 | Debian 704–705, 790–801. Pencarian port di seluruh baris tabel TCP juga cocok dengan endpoint jauh dan koneksi yang sudah ditutup. Hasil skrip startup diabaikan. Jendela bisa tercatat aktif padahal gagal. | Periksa status proses, port lokal dalam status LISTEN, kesiapan VNC dan aplikasi. Uji startup gagal saat tabel hanya memuat TIME_WAIT. |
| RT-14 | Debian 825–835 dan VM 916–918. Registrasi jendela dihapus sebelum penghentian berhasil. Jika akses root hilang, jendela lenyap dari daftar walau proses masih berjalan. | Tandai sedang ditutup, verifikasi proses berhenti, lalu hapus. Simulasikan penolakan root dan sediakan aksi coba lagi. |
| RT-15 | `data/LinuxWindowRegistry.kt:37–70`. Pembaruan daftar dan preview memakai salinan nilai lama. Operasi bersamaan dari dispatcher IO dapat saling menimpa. | Gunakan StateFlow.update dan sinkronkan perubahan lintas daftar. Uji tambah dua jendela sambil menghapus satu. Pastikan tidak ada entri hilang atau muncul kembali. |
| RT-16 | `shell/ShellManager.kt:183–186`. Dalam definisi fungsi Shizuku, parameter posisi diekspansi saat eval membentuk fungsi. Argumen saat fungsi dipanggil dapat hilang. | Teruskan argumen saat fungsi dijalankan dengan wrapper eksplisit. Uji menggunakan bridge tiruan yang mencatat nama perintah dan argumen. |
| RT-17 | `ui/AppDrawerSheet.kt:459`, `shell/ShellManager.kt:271–279`. Freeze menargetkan user 0 dan UI tidak memanggil unfreezeApp. Pengguna tidak bisa memulihkan aplikasi dari drawer. | Tambahkan daftar aplikasi dinonaktifkan dan tombol pulihkan untuk profil yang sama. Uji dengan aplikasi contoh pada profil sekunder. |
| RT-18 | VM 266–270, 1008–1021. Ketika shell berakhir, hanya tampilan diperbarui. Sesi mati tetap bisa dipilih sebagai tujuan perintah TUI. | Tandai sesi selesai, tawarkan mulai ulang dan blokir pengiriman ke PTY mati. Uji keluar dari shell lalu pilih TUI. |
| RT-19 | VM 825–848. Saat pemeriksaan root atau Debian gagal, setup GUI dan LAMPP kembali tanpa memberi alasan. | Tampilkan status gagal beserta tahap yang gagal. Uji pencabutan root setelah Vault terbuka. |
| RT-20 | Gradle melaporkan testDebugUnitTest NO-SOURCE. Tidak ada perlindungan regresi otomatis untuk jalur yang berisiko kehilangan data. | Pisahkan eksekutor proses, penyimpanan, dan pemilih sesi agar dapat diuji tanpa root. Prioritaskan RT-01 hingga RT-08 dan pastikan CI menjalankan tes nyata. |

## P3 · Rendah

| ID | Bukti dan dampak | Perbaikan dan uji penerimaan |
|---|---|---|
| RT-21 | `ui/NativeVncClient.kt:279–291` mengirim karakter per unit UTF-16. Karakter di luar BMP seperti emoji terpecah menjadi dua keysym. | Iterasi per Unicode code point. Uji teks campuran ASCII dan emoji pada penerima tiruan. |
| RT-22 | `shell/ShellManager.kt:266–269` dan VM 1037–1041. Force stop yang gagal dengan output kosong tetap menghasilkan pesan sukses. | Gunakan nilai ok dalam pesan cadangan. Uji exit code gagal tanpa stdout atau stderr. |
| RT-23 | Lint MissingApplicationIcon di `app/src/main/AndroidManifest.xml:11`. Aplikasi belum menentukan ikon sehingga sulit dikenali di daftar aplikasi. | Tambahkan ikon adaptif dan periksa di launcher serta pengaturan Android. |
