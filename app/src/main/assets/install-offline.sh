#!/system/bin/sh
# Android host. The caller verifies the archive before invoking this script.
set -eu
archive=$1
target=$2
[ ! -e "$target" ] && [ ! -L "$target" ] || { echo "Existing Debian directory retained"; exit 1; }
test -e /sys/fs/cgroup/cgroup.controllers || { echo "Required cgroup v2 missing"; exit 1; }
test -x /system/bin/unshare || { echo "Required unshare missing"; exit 1; }
stage=$(mktemp -d "$target.stage.XXXXXXXX")
trap 'rm -rf "$stage"' EXIT
bb=""
for candidate in /data/adb/magisk/busybox /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /system/xbin/busybox /system/bin/busybox; do
    if [ -x "$candidate" ]; then bb="$candidate"; break; fi
done
echo "Extracting Debian ARM64..."
$bb tar -xzf "$archive" -C "$stage"
root="$stage/debian-trixie-aarch64"
test -x "$root/usr/bin/bash"
test -x "$root/usr/bin/unshare"
test -s "$root/etc/passwd"
mkdir "$root/host-dev"
cat >"$root/opt/personalize.sh" <<'PERSONALIZE'
# PERSONALIZE_SCRIPT
PERSONALIZE
echo "Configuring systemd, X11, Kitty and terminal tools offline..."
/system/bin/unshare -m /system/bin/sh -ec '
    mount -o private none /data
    mount -o bind "$1" "$1"
    mount -o private none "$1"
    mount -o bind /dev "$1/host-dev"
    exec chroot "$1" /usr/bin/env -i PATH=/usr/sbin:/usr/bin:/sbin:/bin HOME=/root LANG=C.UTF-8 \
        /usr/bin/unshare --fork --pid --mount --uts --ipc --net --propagation private --mount-proc \
        /bin/bash /opt/personalize.sh "$2" "$3" "$4" "$5" "$6"
' rootterm "$root" "$3" "$4" "$5" "$6" "$7" >"$stage/setup.log" 2>&1 || { tail -15 "$stage/setup.log"; exit 1; }
test -f "$root/etc/rootterm_configured_v3"
rm -f "$root/opt/offline-bootstrap.sh" "$root/opt/personalize.sh"
chmod 755 "$root"
[ ! -e "$target" ] && [ ! -L "$target" ] || exit 1
mv -nT "$root" "$target"
test ! -e "$root"
echo "Debian offline installed"
