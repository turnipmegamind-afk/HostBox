#!/bin/sh
# Installs the WhatsApp bot's pure-JavaScript dependencies at build time and ships them as an asset,
# so the phone never has to run npm for the bot.
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
out="$root/app/src/main/assets/wa-modules.zip"
work="$(mktemp -d)"
cp "$root/app/src/main/assets/bots/whatsapp/package.json" "$work/"
cp "$root/app/src/main/assets/bots/whatsapp/package-lock.json" "$work/"
cd "$work"
# Peer packages (sharp, jimp) are optional thumbnail helpers; sharp is native and would be the wrong CPU.
npm ci --omit=dev --omit=peer --ignore-scripts --no-audit --no-fund
# Fail the build here if the bot could not load on the phone or ships an unpatched Baileys.
node -e "require('@whiskeysockets/baileys'); require('pino')"
node -e '
const v = require("@whiskeysockets/baileys/package.json").version;
console.log("Bundled Baileys version: " + v);
const [major, minor, patch] = v.split(".").map(Number);
const ok = major > 6 || (major === 6 && (minor > 7 || (minor === 7 && patch >= 22)));
if (!ok) { console.error("Baileys " + v + " is below 6.7.22"); process.exit(1); }
'
rm -f "$out"
cd node_modules
zip -qr "$out" . -x '.bin/*' '*/.bin/*'
ls -l "$out"
