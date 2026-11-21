#!/usr/bin/env bash
# Erzeugt ein VAPID-Schlüsselpaar für Web-Push und trägt es in die .env ein,
# aber nur, wenn dort noch keines steht.
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ ! -f .env ]]; then
  echo "Keine .env gefunden – zuerst ./scripts/setup-env.sh ausführen."
  exit 1
fi
if grep -qE '^VAPID_PRIVATE_KEY=.+' .env; then
  echo "VAPID-Schlüssel sind schon gesetzt – nichts geändert."
  exit 0
fi

tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
openssl ecparam -name prime256v1 -genkey -noout -out "$tmp" 2>/dev/null
b64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }
# Privater Schlüssel: die 32 Byte nach dem DER-Kopf; öffentlicher: die letzten 65 Byte (unkomprimierter Punkt)
private=$(openssl ec -in "$tmp" -outform DER 2>/dev/null | tail -c +8 | head -c 32 | b64url)
public=$(openssl ec -in "$tmp" -pubout -outform DER 2>/dev/null | tail -c 65 | b64url)

if grep -q '^VAPID_PUBLIC_KEY=' .env; then
  sed -i.bak -e "s|^VAPID_PUBLIC_KEY=.*|VAPID_PUBLIC_KEY=$public|" -e "s|^VAPID_PRIVATE_KEY=.*|VAPID_PRIVATE_KEY=$private|" .env
  rm -f .env.bak
else
  printf '\nVAPID_PUBLIC_KEY=%s\nVAPID_PRIVATE_KEY=%s\nVAPID_SUBJECT=mailto:admin@schoolhub.local\n' "$public" "$private" >> .env
fi
echo "VAPID-Schlüssel erzeugt und in .env eingetragen."
