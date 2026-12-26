#!/usr/bin/env bash
# Writes the signing key from $KEYSTORE_BASE64 to the file $1 and checks its password.
# Never prints any part of the secrets.
set -euo pipefail

# tolerate what is easily copied along: the name of the secret, quotes, spaces and line breaks
value="$(printf '%s' "$KEYSTORE_BASE64" | tr -d '[:space:]"'"'"'`' \
  | sed -E 's/^VIDEOPIPE_KEYSTORE_BASE64[:=]+//')"

if ! printf '%s' "$value" | base64 -d > "$1" 2> /dev/null; then
  invalid="$(printf '%s' "$value" | tr -d 'A-Za-z0-9+/=' | wc -m)"
  echo "::error::VIDEOPIPE_KEYSTORE_BASE64 is not valid:" \
    "${#value} characters, of which $invalid are not allowed." \
    "If none are, the end or another part of it is missing."
  exit 1
fi

if ! keytool -list -keystore "$1" -storepass:env VIDEOPIPE_KEYSTORE_PASSWORD > /dev/null 2>&1; then
  echo "::error::The signing key can't be opened: VIDEOPIPE_KEYSTORE_PASSWORD is wrong," \
    "or VIDEOPIPE_KEYSTORE_BASE64 is something else ($(wc -c < "$1") bytes)."
  exit 1
fi
