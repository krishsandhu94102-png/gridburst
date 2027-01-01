#!/usr/bin/env bash
# Android installs an update over the old game only when both are signed with the same key.
# This gets that one key ready, and never makes a new one. When the repository secret
# KEY_PASSWORD is set, a password-locked copy of the key is also kept in signing/key.enc,
# so that the key can no longer be lost.
set -euo pipefail

KEY="$HOME/.blaster/test.keystore"
LOCKED=signing/key.enc
# Start of the SHA-256 fingerprint of the certificate that every release has been signed with
WANTED="${WANTED_FINGERPRINT:-8E:B9:17:26:0D:FF}"

right_key() {
  local listing
  listing=$(keytool -list -v -keystore "$1" -storepass android -alias blaster 2>/dev/null) || return 1
  grep -q "SHA256: $WANTED" <<< "$listing"
}

mkdir -p "$HOME/.blaster"
if [ -f "$LOCKED" ] && [ -n "${KEY_PASSWORD:-}" ]; then
  if openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -in "$LOCKED" -out "$KEY.opened" -pass env:KEY_PASSWORD \
      && right_key "$KEY.opened"; then
    mv "$KEY.opened" "$KEY"
    echo "Signing key opened from the locked copy"
  else
    echo "::warning::The locked copy could not be opened. Was KEY_PASSWORD changed?"
  fi
fi

if [ ! -f "$KEY" ] || ! right_key "$KEY"; then
  echo "::error::The signing key is missing. Do not make a new one: the game could no longer update over the old one."
  exit 1
fi
echo "Signing key is the right one"

if [ -f "$LOCKED" ]; then
  echo "A locked copy is already kept"
elif [ -z "${KEY_PASSWORD:-}" ]; then
  echo "::warning::No KEY_PASSWORD secret yet, so the key exists only in the GitHub cache"
elif [ "${#KEY_PASSWORD}" -lt 12 ]; then
  echo "::warning::KEY_PASSWORD needs at least 12 characters. No copy was saved."
else
  mkdir -p signing
  openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -salt -in "$KEY" -out "$LOCKED" -pass env:KEY_PASSWORD
  git config user.name "github-actions[bot]"
  git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
  git add "$LOCKED"
  git commit -qm "Keep a locked copy of the signing key"
  if git push -q; then
    echo "Locked copy saved in the repository"
  else
    echo "::warning::The locked copy could not be saved this time"
  fi
fi
