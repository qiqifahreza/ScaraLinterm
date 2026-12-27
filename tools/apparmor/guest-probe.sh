#!/bin/bash
# Offline feature probe only. Run in Debian on ARM64 with the verified
# test image described in README.md. No device disks, network or host mounts.
set -eu
echo "d29e317d66517190f6437b9b9bd2cedd26a424fe6da7b1a28451247a13fe1336  /tmp/rt-guest-7d0168a6.img"|sha256sum -c
work=$(mktemp -d /tmp/rt-guest.XXXXXXXX)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/root"/{bin,proc,sys,dev,tmp,run,etc,lib}
cd "$work/root"
cp /bin/busybox bin/
ln -s busybox bin/sh
for file in /bin/busybox /usr/sbin/apparmor_parser /usr/bin/aa-enabled /usr/lib/snapd/snapd /usr/bin/snap /usr/lib/snapd/snap-seccomp /usr/bin/systemctl /usr/bin/systemd-detect-virt; do
    cp -L --parents "$file" .
    for lib in $(ldd "$file" | awk '{for(i=1;i<=NF;i++) if ($i ~ /^\//) print $i}'); do cp -L --parents "$lib" .; done
done
mkdir -p etc/apparmor var/lib/snapd var/cache/snapd var/snap snap root usr/lib
mkdir -p etc/apparmor.d usr/share
cp -r /usr/share/apparmor-features usr/share/
cp -r /etc/apparmor.d/abi etc/apparmor.d/
cp /etc/apparmor/parser.conf etc/apparmor/
cp -L /etc/os-release etc/
cp /usr/lib/snapd/info usr/lib/snapd/
echo 'root:x:0:0:root:/root:/bin/sh' > etc/passwd
echo 'root:x:0:' > etc/group
cat >init <<'INITSCRIPT'
#!/bin/sh
/bin/busybox --install -s /bin
export PATH=/bin:/usr/bin:/usr/sbin
mount -t proc proc /proc
mount -t sysfs sysfs /sys
mount -t devtmpfs devtmpfs /dev
mount -t securityfs securityfs /sys/kernel/security
echo GUEST_CHECK
date -u -s "@$rt_epoch"
echo
uname -r
cat /sys/kernel/security/lsm
aa-enabled
ls /sys/kernel/security/apparmor/features
for f in caps dbus domain file mount namespaces network ptrace signal; do
  test -e /sys/kernel/security/apparmor/features/$f || echo "missing $f"
done
mkdir /test
cp /bin/busybox /test/cat
echo control-ok >/tmp/allowed
echo private >/tmp/blocked
/test/cat /tmp/blocked >/dev/null && echo "before profile: readable"
echo 'profile rootterm-test /test/cat { /test/cat mr, /lib/** mr, /tmp/allowed r, deny /tmp/blocked r, }' | apparmor_parser -a -K
/test/cat /tmp/allowed && { /test/cat /tmp/blocked || echo "after profile: denied"; }
cat /sys/kernel/security/apparmor/profiles
export HOME=/root
cat /proc/sys/kernel/random/uuid |tr -d '-' > /etc/machine-id
/usr/lib/snapd/snapd > /tmp/snapd.log 2>&1 &
for i in $(seq 1 15); do [ -S /run/snapd.socket ] && break; sleep 1; done
tail -10 /tmp/snapd.log
if test -S /run/snapd.socket; then
    timeout 12 snap debug confinement; timeout 12 snap warnings | head -6; timeout 12 snap changes |head -4
    timeout 12 snap debug sandbox-features |grep -oE 'support-level:[^ ]+|confinement-options:.*'
fi
echo GUEST_END
poweroff -f
INITSCRIPT
chmod +x init
find . | cpio -o -H newc --quiet > "$work/initrd"
timeout 85 qemu-system-aarch64 -machine virt -accel tcg -cpu cortex-a72 -smp 2 -m 1024 -nodefaults -nic none -display none -monitor none -serial stdio -no-reboot -kernel /tmp/rt-guest-7d0168a6.img -initrd "$work/initrd" -append "console=ttyAMA0 rdinit=/init quiet panic=1 rt_epoch=$(date +%s)" 2>&1 |tail -40
