#!/bin/sh
# Packs adminer/ with its pure-JavaScript dependencies (mysql2, pg) into an asset,
# so the phone never has to run npm for Adminer.
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
out="$root/app/src/main/assets/adminer.zip"
work="$(mktemp -d)"
cd "$root/adminer"
cp -r server.js package.json package-lock.json lib public "$work/"
cd "$work"
npm ci --omit=dev --ignore-scripts --no-audit --no-fund
# Fail the build here if Adminer could not load on the phone.
node -e "require('mysql2/promise'); require('pg'); require('./lib/db')"
mkdir -p "$(dirname "$out")"
rm -f "$out"
zip -qr "$out" . -x 'node_modules/.bin/*' '*/.bin/*' 'node_modules/.package-lock.json'
ls -l "$out"
