#!/bin/sh
export PATH=/usr/sbin:/usr/bin:/sbin:/bin
set -eu
dir=/usr/local/lib/rootterm
mkdir -p "$dir/home" "$dir/browser"
ln -sfn ../route-app "$dir/browser/xdg-open"
for link in "$dir/home/"*; do
    if [ "$(readlink "$link" || :)" = ../route-app ]; then unlink "$link"; fi
done
{
    printf '%s\n' top btop htop code code-insiders codium firefox firefox-esr xdg-open kitty
    awk 'FNR==1{if(!tty) print exe; tty=0; exe=""}
         /^\[/{main=($0=="[Desktop Entry]")}
         main && /^Terminal=true/{tty=1}
         main && /^Exec=/{sub(/^Exec=/,""); exe=$1}
         END{if(!tty) print exe}' /usr/share/applications/*.desktop
} | sort -u | while read -r exe; do
    exe=${exe#/usr/bin/}
    case "$exe" in ''|*[!a-zA-Z0-9_.+-]*|env|sh|bash|python*|java|perl|flatpak|snap|su|sudo|vim|emacs|xterm-wrapper) continue;; esac
    if [ -x "/usr/bin/$exe" ] && [ -f "/usr/bin/$exe" ]; then
        ln -sfn ../route-app "$dir/home/$exe"
    fi
done
