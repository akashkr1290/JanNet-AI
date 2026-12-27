#!/usr/bin/env bash
# Makes the signing key of the Android app ONCE and gives it to GitHub, so that
# every release is signed with the same key and phones accept the update.
# Run on the coordinator's laptop (needs gh, signed in, and Java's keytool).
# Safe to run again: an existing key is kept and only sent to GitHub again.
#
# The key stays in ~/.nagrikconnect (never in the repository). Keep a copy of
# that folder in a safe place: with the key lost, everyone has to uninstall the
# app and install it again. The password is never shown.
set -euo pipefail
DIR="$HOME/.nagrikconnect"
KEY="$DIR/release.jks"
PASS="$DIR/password"
REPO="${JANNET_GITHUB_REPO:-akashkr1290/JanNet-AI}"

command -v keytool > /dev/null || { echo "keytool is missing: install Java (sudo apt install openjdk-21-jdk-headless)" >&2; exit 1; }
gh auth status > /dev/null 2>&1 || { echo "sign in first: gh auth login" >&2; exit 1; }
umask 077
mkdir -p "$DIR"
if [ ! -f "$KEY" ]; then
  openssl rand -hex 24 | tr -d '\n' > "$PASS"
  keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -storepass:file "$PASS" -alias nagrikconnect \
    -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=NagrikConnect" > /dev/null 2>&1
  echo "Signing key made: $KEY (keep a copy of the folder $DIR in a safe place)"
else
  echo "Signing key found: $KEY"
fi
base64 -w0 "$KEY" | gh secret set ANDROID_KEYSTORE_BASE64 --repo "$REPO"
gh secret set ANDROID_KEYSTORE_PASSWORD --repo "$REPO" < "$PASS"
echo "GitHub has the key."
