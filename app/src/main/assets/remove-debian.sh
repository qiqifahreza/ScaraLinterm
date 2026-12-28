#!/system/bin/sh
# Only invoked after explicit confirmation in Vault. Never run on package events.
set -eu
root=/data/local/debian-trixie
cg=/sys/fs/cgroup/rootterm-debian
fail() { echo "$1" >&2; exit 1; }
owned() {
    [ "$(realpath "$root")" = "$root" ] && [ ! -L "$root" ] &&
    [ -f "$root/etc/debian_version" ] && [ -f "$root/etc/rootterm_configured_v3" ] &&
    [ -f "$root/usr/local/lib/rootterm/debian-manager.sh" ]
}
owned || fail "Cannot verify Scara Debian installation"
# Refuse unexpected mounts even before stopping services.
awk -v r="$root" '
    $5 == r && ($4 != "/local/debian-trixie" && $4 != r) {exit 1}
    index($5,r"/")==1 && $5!=r"/dev" && $5!=r"/proc" && $5!=r"/sys" && $5!=r"/sdcard" {exit 1}
' /proc/self/mountinfo || fail "Unexpected mount under Debian"
if [ -d "$cg" ] && ! grep -q '^populated 0$' "$cg/cgroup.events"; then
    # The manager checks the PID namespace and root directory before entering.
    sh "$root/usr/local/lib/rootterm/debian-manager.sh" /usr/bin/env -i PATH=/usr/bin:/bin /bin/sh -ec '
        test "$(cat /proc/1/comm)" = systemd
        exec /usr/bin/systemctl exit
    ' || fail "Debian shutdown failed"
    for i in $(seq 1 60); do
        grep -q '^populated 0$' "$cg/cgroup.events" && break
        sleep 1
    done
    grep -q '^populated 0$' "$cg/cgroup.events" || fail "Debian still running"
fi
for path in "$root/sdcard" "$root/dev" "$root/sys" "$root/proc" "$root"; do
    if awk -v p="$path" '$5==p {found=1} END {exit !found}' /proc/self/mountinfo; then
        [ "$(realpath "$path")" = "$path" ] || fail "Unexpected link"
        mount -o private none "$path" && umount "$path" || fail "Mount busy. Close sessions and retry."
    fi
done
owned || fail "Debian directory changed"
# Isolate the last check and deletion from future mount propagation.
exec /system/bin/unshare -m /system/bin/sh -ec '
    mount -o private none /data
    test "$(realpath "$1")" = "$1"
    test -s /proc/self/mountinfo || test -r /proc/self/mountinfo
    awk -v r="$1" '\''$5==r || index($5,r"/")==1 {bad=1} END {exit (bad || !NR)}'\'' /proc/self/mountinfo
    test -f "$1/etc/rootterm_configured_v3"
    rm -rf "$1"
    test ! -e "$1"
' scara-remove "$root"
