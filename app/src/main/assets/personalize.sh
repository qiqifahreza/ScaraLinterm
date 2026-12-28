#!/bin/bash
# Invoked inside the installer namespace as PID 1. Only the pipe carries the password.
set -euo pipefail
account=$1
host=$2
zone=$3
layout=$4
sharing=$5
IFS= read -r pass
source /opt/offline-bootstrap.sh
test -f "/usr/share/zoneinfo/$zone"
ln -sfn "/usr/share/zoneinfo/$zone" /etc/localtime
printf '%s\n' "$zone" >/etc/timezone
printf '%s\n' "$layout" >/etc/rootterm_keyboard
printf '%s\n' "$host" >/etc/hostname
printf '127.0.0.1 localhost\n127.0.1.1 %s\n::1 localhost\n' "$host" >/etc/hosts
if [ "$account" != user ]; then
    usermod -l "$account" -d "/home/$account" -m user
    groupmod -n "$account" user
fi
if [ -n "$pass" ]; then
    printf '%s:%s\n' "$account" "$pass" | chpasswd
    usermod -aG sudo "$account"
fi
unset pass
printf '%s\n' "$account" >/etc/rootterm_default_user
if [ "$sharing" = off ]; then touch /etc/rootterm_private_storage; fi
echo "Preferences applied"
