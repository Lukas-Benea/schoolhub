#!/usr/bin/env bash
# Erzeugt eine .env aus .env.example mit zufälligen Secrets.
# Eine bestehende .env wird nie überschrieben.
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -f .env ]]; then
  echo ".env existiert bereits – nichts geändert."
  exit 0
fi

rand() { openssl rand -base64 "$1" | tr -d '\n'; }
b64url() { openssl rand -base64 "$1" | tr '+/' '-_' | tr -d '=\n'; }
alnum() { openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c "$1"; }

sed \
  -e "s|^POSTGRES_PASSWORD=.*|POSTGRES_PASSWORD=$(alnum 24)|" \
  -e "s|^JWT_SECRET=.*|JWT_SECRET=$(b64url 48)|" \
  -e "s|^APP_ENCRYPTION_KEY=.*|APP_ENCRYPTION_KEY=$(rand 32)|" \
  -e "s|^ADMIN_PASSWORD=.*|ADMIN_PASSWORD=$(alnum 16)|" \
  .env.example > .env

./scripts/setup-vapid.sh >/dev/null
echo ".env erstellt (inkl. Push-Schlüssel). Admin-Passwort steht in .env (ADMIN_PASSWORD)."
