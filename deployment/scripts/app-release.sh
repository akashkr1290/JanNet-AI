#!/usr/bin/env bash
# The Android app of a release, on the coordinator's laptop. Nobody gets an
# update without a "y" here or "send".
#
#   app-release.sh get [tag]   (make apk)       wait for the build of the tag (default: the newest
#                              release tag), download it, check it, then ask once:
#                              offer this version to ALL phones as an update? (y/n)
#                                y       every installed app shows the Update button
#                                n       nobody sees it; the APK stays on this laptop to try out
#   app-release.sh send        (make apk-send)  offer the version downloaded last, after trying it out
#
# Only "y" or "yes" sends it. An unclear answer is asked again; after three, or without an answer, it is no.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
REPO="${JANNET_GITHUB_REPO:-akashkr1290/JanNet-AI}"
DIR="${NAGRIK_APP_DIR:-$HOME/nagrikconnect-app}"
KEY="${JANNET_SSH_KEY:-$HOME/.ssh/jannet-server/jannet-server.key}"
export AWS_PROFILE="${AWS_PROFILE:-jannet}"

die() { echo "ERROR: $*" >&2; exit 1; }
say() { echo "==> $*"; }

version() { jq -r .version "$DIR/current/latest.json"; }

# The files are complete and exactly what latest.json describes.
check_files() {
  [ -f "$DIR/current/latest.json" ] || die "no app on this laptop yet: run 'make apk' first"
  jq -r '.files[] | "\(.sha256)  \(.name)"' "$DIR/current/latest.json" \
    | (cd "$DIR/current" && sha256sum --check --quiet) || die "the downloaded app is damaged: run 'make apk' again"
}

# Newest release tag by version number.
newest_tag() { git -C "$ROOT" ls-remote --tags --refs origin 'v*.*.*' | sed 's#.*/##' | sort -V | tail -n 1; }

cmd_get() {
  local tag="${1:-}" run="" i new windows apk
  [ -n "$tag" ] || tag=$(newest_tag)
  [ -n "$tag" ] || die "no release tag found"
  say "Android app of $tag"
  for i in $(seq 1 12); do # a tag that was just pushed needs a moment to start its build
    run=$(gh run list --repo "$REPO" --workflow android-apk.yml --branch "$tag" --limit 1 --json databaseId -q '.[0].databaseId')
    [ -n "$run" ] && break
    sleep 5
  done
  [ -n "$run" ] || die "no Android build found for $tag"
  gh run watch "$run" --repo "$REPO" --exit-status || die "the Android build of $tag failed"

  mkdir -p "$DIR"
  new=$(mktemp -d "$DIR/new.XXXXXX")
  gh run download "$run" --repo "$REPO" --name app-for-server --dir "$new" || { rm -rf "$new"; die "the download failed"; }
  rm -rf "$DIR/current"
  mv "$new" "$DIR/current"
  check_files

  apk="$DIR/current/$(jq -r '.files["arm64-v8a"].name' "$DIR/current/latest.json")"
  # In WSL also a copy in the Windows Downloads folder, easy to send to your own phone.
  if command -v wslpath > /dev/null && command -v cmd.exe > /dev/null; then
    windows=$(cd /mnt/c && cmd.exe /c 'echo %USERPROFILE%' 2> /dev/null | tr -d '\r' || true)
    windows=$(wslpath "$windows" 2> /dev/null || true)
    if [ -n "$windows" ] && [ -d "$windows/Downloads" ] && cp "$apk" "$windows/Downloads/MyNivjan-$(version).apk"; then
      apk="Downloads/MyNivjan-$(version).apk"
    fi
  fi
  say "Ready: $apk"

  local answer="" key
  echo
  for i in 1 2 3; do
    # Keys pressed during the long wait do not count as the answer.
    while read -r -t 0.1 -n 1 key; do :; done
    answer=n
    read -r -p "Offer version $(version) to ALL phones as an update now? (y/n) " answer || { answer=n; break; }
    answer=$(printf '%s' "${answer,,}" | tr -cd 'a-z') # invisible characters from the terminal
    case "$answer" in y | yes | n | no) break ;; esac
    echo "Please type y or n."
  done
  case "$answer" in
    y | yes) cmd_send ;;
    *)
      echo
      say "Not sent. Nobody sees version $(version)."
      echo "    Try $apk on your own phone. If it is fine: make apk-send"
      ;;
  esac
}

cmd_send() {
  local ip to ssh_options
  check_files
  [ -f "$KEY" ] || die "SSH key $KEY not found"
  say "Sending version $(version) to the server"
  "$ROOT/deployment/aws/new-server.sh" allow-ssh "$(curl -4 -fsS https://checkip.amazonaws.com)" > /dev/null
  ip=$("$ROOT/deployment/aws/new-server.sh" ip)
  ssh_options=(-i "$KEY" -o StrictHostKeyChecking=accept-new -o ConnectTimeout=20)
  to="/tmp/nagrikconnect-app"
  # shellcheck disable=SC2029  # $to is meant to be filled in here
  ssh "${ssh_options[@]}" "ubuntu@$ip" "rm -rf $to && mkdir $to"
  scp "${ssh_options[@]}" "$DIR/current/"* "ubuntu@$ip:$to/"
  # shellcheck disable=SC2029
  ssh "${ssh_options[@]}" "ubuntu@$ip" "/opt/jannet-ai/repo/deployment/oracle/jannet-oracle.sh publish-app $to && rm -rf $to" \
    || die "the server did not take the app; phones still see the version before"
  say "SENT: every phone with the Update button now sees version $(version)"
}

case "${1:-}" in
  get) cmd_get "${2:-}" ;;
  send) cmd_send ;;
  *) sed -n '2,14p' "$0"; exit 1 ;;
esac
