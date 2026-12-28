# Uji AppArmor dan Snap pada POCO X6 Pro

Pengujian 22 Desember 2026 membuktikan dukungan penuh di **VM sementara**, bukan di chroot. Tidak ada perubahan pada boot image, kebijakan SELinux, atau kernel Android.

| Lingkungan | Hasil |
|---|---|
| Android dan Debian chroot, 6.1.138-android14-Wild | CONFIG_SECURITY_APPARMOR tidak dikompilasi. SELinux Enforcing. Snap partial. |
| QEMU TCG, kernel Debian 6.12.122+deb13-arm64 | AppArmor enforce, tetapi direktori fitur dbus dan network tidak tersedia. network_v8 ada. |
| QEMU TCG, kernel Ubuntu ARM64 6.8.0-31-generic, userspace minimal Debian 13 | Profil uji enforce, snapd 2.68.3 melaporkan strict dan support-level:full. Inisialisasi selesai tanpa peringatan. |

## Bukti dan cakupan

[Log POCO](poco-guest.log) berasal dari [probe](guest-probe.sh). Baris setelah Power down menunjukkan hasil getenforce dan uname -r pada Android. Sebelum profil dimuat, /test/cat dapat membaca berkas uji. Sesudahnya, berkas kontrol masih dapat dibaca dan pembacaan /tmp/blocked menghasilkan Permission denied. Ini menguji penegakan AppArmor dan deteksi snapd. Tidak ada aplikasi Snap terpasang di initramfs tersebut. Hasil hello-world pada chroot sebelumnya bukan pengujian strict di VM.

Kernel uji historis digunakan hanya di lab offline, bukan rekomendasi produksi. Image terverifikasi dari [arsip Ubuntu Noble](https://ports.ubuntu.com/ubuntu-ports/dists/noble/InRelease) dan indeks main/binary-arm64/Packages.xz. Nama paket linux-image-6.8.0-31-generic_6.8.0-31.31_arm64.deb, SHA-256 7d0168a6ea0ebc7263fed3cce3dc45153ddd4e0e4a4b2737f74f0bd72cbaa292. GPG memverifikasi InRelease dengan kunci arsip Ubuntu 2018. Untuk mengulang, ekstrak vmlinuz dari paket terverifikasi dan dekompres gzip ke /tmp/rt-guest-7d0168a6.img di Debian ARM64. Jalankan bash guest-probe.sh di sana. Skrip memeriksa digest image dan memakai busybox, cpio, apparmor, snapd, systemd dan qemu-system-aarch64. Tidak ada jaringan, disk tamu atau folder Android yang diekspor. Periksa log hingga GUEST_END.

## Rekomendasi penggunaan tetap

Gunakan VM Ubuntu ARM64 yang mendapat pembaruan keamanan, dengan disk terpisah, AppArmor aktif dan snapd di dalam VM. Gunakan QEMU TCG sesuai hasil perangkat ini. Android Virtualization Framework melaporkan VMs are not supported dan /dev/kvm tidak tersedia. Emulasi penuh menambah latensi serta konsumsi daya. Mulai VM sesuai kebutuhan. Jangan bagikan rootfs chroot, soket snapd, atau penyimpanan pribadi Android ke tamu.

Sebelum menyediakan aplikasi, verifikasi kembali snap debug confinement, snap debug sandbox-features, aa-status, pemasangan Snap strict, label proses dan pembatasan akses, lalu uji restart VM. Pilih paket strict tanpa opsi classic atau devmode. Implementasi persisten belum dibuat.

Rujukan [AppArmor Linux](https://docs.kernel.org/admin-guide/LSM/apparmor.html), [confinement Snap](https://snapcraft.io/docs/explanation/security/snap-confinement/), [penilaian fitur snapd](https://github.com/canonical/snapd/blob/2.78/sandbox/apparmor/apparmor.go), [QEMU TCG](https://www.qemu.org/docs/master/system/introduction.html).

**Beta 1 · build 4** — Eksperimen VM terpisah dari installer. AppArmor tidak disertakan dalam chroot. [Catatan pengujian](../../BUGS_AND_ISSUES.md)
