#!/bin/sh
# Installs the WhatsApp bot's pure-JavaScript dependencies at build time and ships them as an asset,
# so the phone never has to run npm for the bot.
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
out="$root/app/src/main/assets/wa-modules.zip"
work="$(mktemp -d)"
cp "$root/app/src/main/assets/bots/whatsapp/package.json" "$work/"
cd "$work"
# Peer packages (sharp, jimp) are optional thumbnail helpers; sharp is native and would be the wrong CPU.
npm install --omit=dev --omit=peer --ignore-scripts --no-audit --no-fund
# Fail the build here if the bot could not load on the phone.
node -e "require('@whiskeysockets/baileys'); require('pino')"
rm -f "$out"
cd node_modules
zip -qr "$out" . -x '.bin/*' '*/.bin/*'
ls -l "$out"
