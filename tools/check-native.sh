#!/usr/bin/env bash
# Check the actual packaged native libraries, including the Termux override.
set -euo pipefail
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
align="${ZIPALIGN:-$(find "$sdk/build-tools" -name zipalign | sort -V | tail -1)}"
tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
if (( $# == 0 )); then set -- app/build/outputs/apk/debug/app-debug.apk; fi
for apk in "$@"; do
    "$align" -c -P 16 4 "$apk"
    for abi in arm64-v8a x86_64; do
        unzip -p "$apk" "lib/$abi/libtermux.so" > "$tmp"
        readelf -lW "$tmp" | awk '/LOAD/ {n++; if ($NF!="0x4000") exit 1} END{if (!n) exit 1}'
        echo "$apk $abi libtermux.so OK"
    done
done
