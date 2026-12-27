#!/bin/bash
# Run only as the new PID 1, after unshare has made mount propagation private.
set -eu
test "$$" = 1
test "$(cat /proc/1/comm)" = bash
mount -o remount,bind,ro /sys
mount --bind /proc/sys /proc/sys
mount -o remount,bind,ro /proc/sys
mount -t cgroup2 -o nosuid,nodev,noexec none /sys/fs/cgroup
mount -t tmpfs -o mode=755,nosuid,nodev,size=96M tmpfs /run
mkdir /run/host-dev
mount --bind /dev /run/host-dev
mount -t tmpfs -o mode=755,nosuid,size=8M tmpfs /dev
for node in null zero full random urandom tty; do
    touch "/dev/$node"
    mount --bind "/run/host-dev/$node" "/dev/$node"
done
# Debian tmpfiles changes the mode of /dev/fuse. Never bind the Android
# inode here: give the guest its own device node with the same major/minor.
if [ -c /run/host-dev/fuse ] && [ -x /usr/bin/squashfuse ] && [ -x /usr/bin/snap ]; then
    major=$(stat -c %t /run/host-dev/fuse)
    minor=$(stat -c %T /run/host-dev/fuse)
    mknod -m 600 /dev/fuse c "$((16#$major))" "$((16#$minor))" ||
        echo "Snap FUSE device unavailable" >&2
fi
umount /run/host-dev
rmdir /run/host-dev
mkdir /dev/pts /dev/shm
mount -t devpts -o newinstance,ptmxmode=0666,mode=0620,gid=5 devpts /dev/pts
mount -t tmpfs -o mode=1777,nosuid,nodev,size=128M tmpfs /dev/shm
ln -s pts/ptmx /dev/ptmx
ln -s /proc/self/fd /dev/fd
ln -s /proc/self/fd/0 /dev/stdin
ln -s /proc/self/fd/1 /dev/stdout
ln -s /proc/self/fd/2 /dev/stderr
# Android owns the shared kernel. Debian boot must not request host modules.
mkdir -p /run/systemd/system/systemd-modules-load.service.d
printf '[Unit]\nConditionVirtualization=!container\n' > /run/systemd/system/systemd-modules-load.service.d/rootterm.conf
cat > /run/systemd/system/rootterm.target <<'UNIT'
[Unit]
Description=RootTerm Debian service manager
Requires=basic.target
After=basic.target
Wants=dbus.socket
UNIT
# rootterm.target does not pull in multi-user.target. Respect the native
# enablement of snapd; its own dependencies start its socket and mounts.
if [ -x /usr/lib/snapd/snapd ] &&
    [ "$(systemctl --root=/ is-enabled snapd.service 2>/dev/null)" = enabled ]; then
    mkdir -p /run/systemd/system/rootterm.target.wants
    ln -s /usr/lib/systemd/system/snapd.service /run/systemd/system/rootterm.target.wants/snapd.service
fi
export container=rootterm
exec /usr/lib/systemd/systemd --system --unit=rootterm.target --log-target=console --show-status=no
