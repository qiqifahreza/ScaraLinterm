#!/bin/sh
set -eu
umask 077
keys=${SCARA_SIGNING_DIR:-"$HOME/.local/share/scara-linterm"}
test -r "$keys/release.p12" && test -r "$keys/store.pass" || { echo "Release key or password file missing" >&2; exit 1; }
export ROOTTERM_KEYSTORE="$keys/release.p12" ROOTTERM_KEY_ALIAS=scara-linterm
ROOTTERM_STORE_PASSWORD=$(cat "$keys/store.pass")
export ROOTTERM_STORE_PASSWORD ROOTTERM_KEY_PASSWORD="$ROOTTERM_STORE_PASSWORD"
exec bash gradlew --no-daemon assembleRelease "$@"
