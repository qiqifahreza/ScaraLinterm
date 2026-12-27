#!/bin/bash
# This script runs only inside the unpacked staging root, in private namespaces.
set -euo pipefail
test "$$" = 1
test -d /opt/rootterm-packages
mount -t tmpfs -o mode=755,size=16M tmpfs /run
mount -t tmpfs -o mode=755,size=4M tmpfs /dev
for node in null zero full urandom random tty; do
    touch "/dev/$node"
    mount --bind "/host-dev/$node" "/dev/$node"
done
umount /host-dev
rmdir /host-dev
mkdir /dev/pts /dev/shm
mount -t devpts -o newinstance,ptmxmode=0666,mode=0620,gid=5 devpts /dev/pts
ln -s pts/ptmx /dev/ptmx
ln -s /proc/self/fd /dev/fd
mount -t tmpfs -o mode=1777,size=64M tmpfs /dev/shm
printf '#!/bin/sh\nexit 101\n' >/usr/sbin/policy-rc.d
chmod 755 /usr/sbin/policy-rc.d
printf 'rootterm\n' >/etc/hostname
printf '127.0.0.1 localhost rootterm\n::1 localhost\n' >/etc/hosts
rm -f /etc/machine-id /var/lib/dbus/machine-id
export DEBIAN_FRONTEND=noninteractive
mkdir /run/empty-apt
touch /run/offline.list
apt-get -o APT::Sandbox::User=root -o Dir::Etc::sourcelist=/run/offline.list \
    -o Dir::Etc::sourceparts=/run/empty-apt -o Dpkg::Use-Pty=0 --no-install-recommends \
    -y install /opt/rootterm-packages/*.deb
test -z "$(dpkg --audit)"
rm -f /usr/sbin/policy-rc.d /opt/rootterm-packages/*.deb
rmdir /opt/rootterm-packages
for program in systemctl dbus-daemon kitty Xtigervnc openbox zsh top btop sudo; do
    command -v "$program"
done
test -x /usr/lib/systemd/systemd
groupadd -f -g 3003 aid_inet
useradd -m -s /usr/bin/zsh -G aid_inet,audio,video user
passwd -l root
passwd -l user
install -o user -g user -m 644 /dev/null /home/user/.zshrc
printf 'user\n' >/etc/rootterm_default_user
touch /etc/rootterm_configured_v3
echo 'Debian offline ready'
