#!/bin/bash
# Ensayo local con las tres implementaciones. No se toca la biblioteca del usuario.
set -euo pipefail
umask 077
jar="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
cd "$(dirname "$0")/../.."
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
work="$(cd "$work" && pwd -P)"
if [ -z "${EXCHANGE_SWIFT:-}" ]; then
  swiftc -swift-version 5 -import-objc-header iOS/Apple/Ondia.h \
    iOS/Core/{Models,Host,HistoryExchange,BackupPayload,AIProviders,IAAccess,OAuthLogin}.swift iOS/App/Backup.swift tools/interop/Exchange.swift -o "$work/exchange"
  EXCHANGE_SWIFT="$work/exchange"
fi
node tools/interop/exchange.cjs "$work" create
"$EXCHANGE_SWIFT" "$work" mac
ONDIA_INTEROP="$work" bash Ondia/extras/test-backup-android/run.sh "$jar"
"$EXCHANGE_SWIFT" "$work" android
node tools/interop/exchange.cjs "$work" verify
