#!/bin/sh
name=${0##*/}
binary=/usr/bin/$name
case "$name" in
    top|btop|htop)
        if [ "$#" = 0 ] && [ -t 0 ] && [ -t 1 ]; then
            exec /usr/local/bin/android "__MONITOR__ $name"
        fi
        exec "$binary" "$@";;
    xdg-open)
        case "$1" in
            http://*|https://*)
                if [ -x /usr/bin/firefox ]; then binary=/usr/bin/firefox
                elif [ -x /usr/bin/firefox-esr ]; then binary=/usr/bin/firefox-esr
                else exec /usr/bin/xdg-open "$@"; fi;;
            *) exec /usr/bin/xdg-open "$@";;
        esac;;
    *)
        case "$1" in --help|--version|-h|-v) exec "$binary" "$@";; esac
        [ -t 0 ] || exec "$binary" "$@"
        # Each WM starts in HOME. Resolve existing relative file arguments here.
        for arg do
            shift
            case "$arg" in
                /*|-*|*://*) ;;
                *) if [ -n "$arg" ] && [ -e "$arg" ]; then arg="$PWD/$arg"; fi ;;
            esac
            set -- "$@" "$arg"
        done;;
esac
# Transport argv without interpolating it into the Android shell.
exec /usr/local/bin/android "__GUI_ARGV__ $(printf '%s\0' "$binary" "$@" | base64 -w0)"
