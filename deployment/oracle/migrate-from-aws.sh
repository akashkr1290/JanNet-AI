#!/usr/bin/env bash
# JanNet AI: move the pilot from AWS EC2 to the Oracle Cloud server (Section 6).
# Run on YOUR laptop (WSL), from the repository root, with the same tools as
# deployment/scripts/pilot.sh (aws CLI logged in, the EC2 SSH key, npx).
#
#   migrate-from-aws.sh copy <oracle-ip> [oracle-ssh-key]
#       1. database backup of the AWS pilot (pilot.sh backup, checked for "Dump completed")
#       2. the complaint photos from the EC2 Docker volume
#       3. the pilot's settings (.env on EC2, plus WORKER_PROXY_KEY and ACME_EMAIL from SSM)
#       and copies all three to ~/migrate on the Oracle server (chmod 600). Nothing secret is printed.
#
#   migrate-from-aws.sh switch-worker <oracle-ip>
#       points the Cloudflare Worker at https://<oracle-ip>.sslip.io after Oracle answers there.
#
# The AWS server is not changed. Stop it yourself only after Oracle has run for a few days.

set -uo pipefail
REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REGION="${AWS_REGION:-ap-south-1}"
INSTANCE_ID="${PILOT_INSTANCE_ID:-i-06a69c838bc361f15}"
AWS_KEY="${PILOT_SSH_KEY:-$HOME/.ssh/jannet-ai/jannet-ai-pilot.pem}"
SSM_PATH="/jannet-ai/pilot-free"
WORKER_DIR="$REPO/deployment/cloudflare/worker"

die() { echo "ERROR: $*" >&2; exit 1; }
say() { echo "==> $*"; }

aws_ip() {
  local ip
  ip=$(aws --region "$REGION" ec2 describe-instances --instance-ids "$INSTANCE_ID" \
    --query 'Reservations[0].Instances[0].PublicIpAddress' --output text 2> /dev/null) || die "cannot read the EC2 instance (aws credentials?)"
  [ -n "$ip" ] && [ "$ip" != "None" ] || die "the EC2 instance has no public IP - is it stopped?"
  echo "$ip"
}

cmd_copy() {
  local oracle="${1:?Usage: migrate-from-aws.sh copy <oracle-ip> [oracle-ssh-key]}"
  local okey="${2:-$HOME/.ssh/jannet-oracle/jannet-oracle.key}"
  [ -f "$okey" ] || die "Oracle SSH key $okey not found"
  local ec2 work
  ec2=$(aws_ip)
  work=$(mktemp -d)
  chmod 700 "$work"
  trap 'rm -rf "$work"' EXIT

  say "1/3 Database backup of the AWS pilot"
  "$REPO/deployment/scripts/pilot.sh" backup || die "pilot backup failed"
  local dump
  dump=$(ls -1t "${PILOT_BACKUP_DIR:-$HOME/jannet-ai-backups}"/jannet_ai_*.sql.gz | head -n 1)
  [ -f "$dump" ] || die "no backup file found"
  cp "$dump" "$work/platform.sql.gz"

  say "2/3 Photos from EC2"
  ssh -o ConnectTimeout=15 -o StrictHostKeyChecking=accept-new -i "$AWS_KEY" "ec2-user@$ec2" \
    'sudo tar -czf - -C /var/lib/docker/volumes/docker_backend_storage/_data .' > "$work/storage.tar.gz" \
    || die "could not copy the photos"
  gzip -t "$work/storage.tar.gz" || die "the photo archive is incomplete"

  say "3/3 Settings (not shown)"
  ssh -o ConnectTimeout=15 -i "$AWS_KEY" "ec2-user@$ec2" 'sudo cat /opt/jannet-ai/repo/.env' > "$work/aws.env" \
    || die "could not read the pilot settings"
  local key value
  for key in WORKER_PROXY_KEY ACME_EMAIL; do
    value=$(aws --region "$REGION" ssm get-parameter --with-decryption --name "$SSM_PATH/$key" \
      --query 'Parameter.Value' --output text 2> /dev/null || true)
    if [ -n "$value" ] && [ "$value" != "None" ]; then printf '%s=%s\n' "$key" "$value" >> "$work/aws.env"; fi
  done
  unset value
  chmod 600 "$work"/*
  echo "    $(grep -c '=' "$work/aws.env") settings"

  say "Copying to the Oracle server (ubuntu@$oracle:~/migrate)"
  ssh -o ConnectTimeout=15 -o StrictHostKeyChecking=accept-new -i "$okey" "ubuntu@$oracle" 'mkdir -p ~/migrate && chmod 700 ~/migrate' \
    || die "cannot reach the Oracle server"
  scp -q -i "$okey" "$work/platform.sql.gz" "$work/storage.tar.gz" "$work/aws.env" "ubuntu@$oracle:migrate/" \
    || die "copy failed"
  ssh -i "$okey" "ubuntu@$oracle" 'chmod 600 ~/migrate/*'
  say "Done. On the Oracle server continue with docs/ORACLE_CLOUD.md, step 5."
}

cmd_switch_worker() {
  local oracle="${1:?Usage: migrate-from-aws.sh switch-worker <oracle-ip>}"
  local want="https://${oracle//./-}.sslip.io"
  local health
  health=$(curl -s -o /dev/null -w '%{http_code}' --max-time 20 "$want/actuator/health")
  [ "$health" = 200 ] || die "$want/actuator/health answered $health - deploy on Oracle first"
  sed -i -E "s#^ORIGIN_URL *= *\".*\"#ORIGIN_URL = \"$want\"#" "$WORKER_DIR/wrangler.toml"
  (cd "$WORKER_DIR" && npx --yes wrangler@4 deploy) || die "wrangler deploy failed"
  say "The Worker now sends the app's API calls to Oracle ($want)."
  say "Commit deployment/cloudflare/worker/wrangler.toml. Keep AWS running for a few days, then stop it."
}

case "${1:-}" in
  copy) cmd_copy "${2:-}" "${3:-}" ;;
  switch-worker) cmd_switch_worker "${2:-}" ;;
  *) sed -n '2,16p' "$0"; exit 1 ;;
esac
