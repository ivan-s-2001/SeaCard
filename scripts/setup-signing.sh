#!/usr/bin/env bash
# Run only on a trusted machine with an authenticated, repo-scoped GitHub CLI.
set -euo pipefail
repo=ivan-s-2001/SeaCard
command -v gh >/dev/null; command -v keytool >/dev/null; command -v openssl >/dev/null
umask 077
home_key="${HOME}/.karman-signing"
mkdir -p "$home_key"; chmod 700 "$home_key"
# Refuse to replace an established signing identity. No random fallback in CI.
existing=$(gh secret list --repo "$repo" --json name --jq '.[].name')
if grep -qx 'KARMAN_KEY_B64' <<<"$existing" || grep -qx 'KARMAN_KEY_PASSWORD' <<<"$existing"; then
  echo 'Signing secrets already exist. Refusing to rotate or overwrite them.'; exit 1
fi
if gh variable get KARMAN_CERT_SHA256 --repo "$repo" >/dev/null 2>&1; then
  echo 'Signing certificate already exists. Refusing to rotate.'; exit 1
fi
if [[ ! -s "$home_key/release.p12" || ! -s "$home_key/password" ]]; then
  if [[ -e "$home_key/release.p12" || -e "$home_key/password" ]]; then echo 'Incomplete existing key; restore it rather than replacing it.'; exit 1; fi
  openssl rand -hex 32 > "$home_key/password"
  keytool -genkeypair -keystore "$home_key/release.p12" -storetype PKCS12 -storepass:file "$home_key/password" -keypass:file "$home_key/password" -alias karman -keyalg RSA -keysize 3072 -validity 12000 -dname 'CN=Karman Android Release'
fi
cert=$(keytool -exportcert -alias karman -keystore "$home_key/release.p12" -storepass:file "$home_key/password" | sha256sum | cut -d' ' -f1)
[[ "$cert" =~ ^[0-9a-f]{64}$ ]]
base64 -w0 "$home_key/release.p12" | gh secret set KARMAN_KEY_B64 --repo "$repo"
tr -d '\r\n' < "$home_key/password" | gh secret set KARMAN_KEY_PASSWORD --repo "$repo"
printf '%s' "$cert" | gh variable set KARMAN_CERT_SHA256 --repo "$repo"
echo "Signing certificate configured: $cert"
echo "Keep the encrypted PKCS12 and password backed up securely in separate locations. Do not commit them."
