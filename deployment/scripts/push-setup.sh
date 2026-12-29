#!/usr/bin/env bash
# Messages on the phone while the app is closed: run ONCE on the coordinator's
# laptop, after the two files of the Firebase project were downloaded (see
# docs/PHONE_MESSAGES.md). Safe to run again.
#
#   push-setup.sh [folder]     folder with google-services*.json and
#                              *firebase-adminsdk*.json (default: the Windows
#                              Downloads folder, or ~/Downloads)
#
# The service account is a secret: it goes to our server over SSH and into
# ~/.nagrikconnect, never into the repository. Nothing secret is shown.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
KEY="${JANNET_SSH_KEY:-$HOME/.ssh/jannet-server/jannet-server.key}"
PACKAGE=com.example.jannet_ai
export AWS_PROFILE="${AWS_PROFILE:-jannet}"
die() { echo "ERROR: $*" >&2; exit 1; }

folder="${1:-}"
if [ -z "$folder" ] && command -v wslpath > /dev/null && command -v cmd.exe > /dev/null; then
  folder=$(cd /mnt/c && cmd.exe /c 'echo %USERPROFILE%' 2> /dev/null | tr -d '\r' || true)
  folder="$(wslpath "$folder" 2> /dev/null || true)/Downloads"
fi
[ -d "$folder" ] || folder="$HOME/Downloads"
newest() { find "$folder" -maxdepth 1 -type f -name "$1" -printf '%T@ %p\n' | sort -rn | head -n 1 | cut -d' ' -f2-; }
app=$(newest 'google-services*.json')
account=$(newest '*firebase-adminsdk*.json')
[ -n "$app" ] || die "google-services.json is not in $folder"
[ -n "$account" ] || die "the service account file (...firebase-adminsdk-....json) is not in $folder"
[ -f "$KEY" ] || die "SSH key $KEY not found"

umask 077
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
jq -e --arg package "$PACKAGE" '
  . as $all | [.client[] | select(.client_info.android_client_info.package_name == $package)][0] // error("no app") |
  {appId: .client_info.mobilesdk_app_id, apiKey: .api_key[0].current_key,
   projectId: $all.project_info.project_id, senderId: $all.project_info.project_number}' "$app" > "$work/push.json" 2> /dev/null \
  || die "google-services.json has no Android app with the package name $PACKAGE"
cp "$account" "$work/service-account.json"
[ "$(jq -r .project_id "$work/service-account.json")" = "$(jq -r .projectId "$work/push.json")" ] || die "the two files belong to different Firebase projects"
echo "==> Firebase project $(jq -r .projectId "$work/push.json")"

"$ROOT/deployment/aws/new-server.sh" allow-ssh "$(curl -4 -fsS https://checkip.amazonaws.com)" > /dev/null
ip=$("$ROOT/deployment/aws/new-server.sh" ip)
ssh_options=(-i "$KEY" -o StrictHostKeyChecking=accept-new -o ConnectTimeout=20)
to=/tmp/mynivjan-push
ssh "${ssh_options[@]}" "ubuntu@$ip" "rm -rf $to && mkdir -m 700 $to"
scp -q "${ssh_options[@]}" "$work/push.json" "$work/service-account.json" "ubuntu@$ip:$to/"
ok=1
ssh "${ssh_options[@]}" "ubuntu@$ip" "/opt/jannet-ai/repo/deployment/oracle/jannet-oracle.sh push-on $to; r=\$?; rm -rf $to; exit \$r" || ok=0
[ "$ok" = 1 ] || die "the server did not take it, see the lines before this one"

mkdir -p "$HOME/.nagrikconnect"
cp "$work/service-account.json" "$HOME/.nagrikconnect/firebase-service-account.json"
rm -f "$account"
echo "==> DONE: phone messages are on. The secret file is now only in ~/.nagrikconnect and on the server."
