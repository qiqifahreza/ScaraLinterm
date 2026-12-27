#!/system/bin/sh
set -eu
root=/data/local/debian-trixie
cg=/sys/fs/cgroup/rootterm-debian
manager_pid() {
    [ -r "$cg/init.scope/cgroup.procs" ] || return 1
    while read -r p; do
        [ "$p" -gt 1 ] || continue
        [ "$(readlink /proc/$p/root)" = "$root" ] || continue
        [ "$(cat /proc/$p/comm)" = systemd ] || continue
        [ "$(readlink /proc/$p/ns/pid)" != "$(readlink /proc/1/ns/pid)" ] || continue
        echo "$p"
        return 0
    done < "$cg/init.scope/cgroup.procs"
    return 1
}
if [ "$1" = start ]; then
    if pid=$(manager_pid); then
        test -S "/proc/$pid/root/run/systemd/private" || { echo "systemd socket unavailable" >&2; exit 1; }
        exit 0
    fi
    for binary in usr/lib/systemd/systemd usr/bin/systemctl usr/bin/nsenter usr/bin/unshare; do
        test -x "$root/$binary" || { echo "Missing $binary. Use Vault to install systemd." >&2; exit 1; }
    done
    test -e /sys/fs/cgroup/cgroup.controllers || { echo "cgroup v2 required" >&2; exit 1; }
    mkdir -p "$cg"
    (
        trap '' HUP
        echo 0 > "$cg/cgroup.procs" || exit 1
        # snap-confine needs a non-shared parent for pivot_root. The Debian
        # unshare below runs inside chroot and cannot see the parent /data.
        # Change propagation only in a new mount namespace, never on Android.
        exec /system/bin/unshare -m /system/bin/sh -c '
            mount -o private none /data || echo "Snap: cannot isolate /data" >&2
            exec "$@"
        ' rootterm chroot "$root" /usr/bin/env -i PATH=/usr/sbin:/usr/bin:/sbin:/bin HOME=/root LANG=C.UTF-8 \
            /usr/bin/unshare --fork --pid --mount --uts --ipc --cgroup --propagation private --mount-proc \
            /bin/bash /usr/local/lib/rootterm/debian-init.sh
    ) </dev/null >"$root/var/log/rootterm-init.log" 2>&1 &
    child=$!
    for i in $(seq 1 80); do
        kill -0 "$child" 2>/dev/null || break
        pid=$(manager_pid) && [ -S "/proc/$pid/root/run/systemd/private" ] && exit 0
        sleep 0.1
    done
    tail -12 "$root/var/log/rootterm-init.log" >&2
    exit 1
fi
pid=$(manager_pid) || { echo 'Debian systemd unavailable' >&2; exit 1; }
exec chroot "$root" /usr/bin/nsenter --target "$pid" --mount --uts --ipc --pid --cgroup --root --wd=/ -- "$@"
