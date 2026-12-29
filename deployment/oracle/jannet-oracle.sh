#!/usr/bin/env bash
# JanNet AI on one Ubuntu server: Oracle Cloud Always Free (Section 6) or a
# small AWS EC2 such as t4g.small (docs/AWS_JANNET_ACCOUNT.md).
# Run ON the server (Ubuntu 22.04/24.04, arm64 or x86) as the default
# "ubuntu" user. Uses sudo where needed.
#
# Two sizes, picked once by "config" from the server's memory and kept in the
# settings file as JANNET_HOST_PROFILE:
#   large (6 GB RAM or more): a second MySQL server for society databases,
#         deployment/oracle/docker-compose.oracle-override.yml
#   small (under 6 GB, e.g. 2 GB t4g.small): one MySQL server for everything,
#         tight memory limits, 4 GB swap,
#         deployment/oracle/docker-compose.small-override.yml
#
#   jannet-oracle.sh setup                 packages, Docker, firewall, nginx, certbot, repo
#   jannet-oracle.sh config [aws.env]      create /opt/jannet-ai/config/jannet.env (secrets made here;
#                                          with aws.env, the AWS pilot's values are kept)
#   jannet-oracle.sh deploy <tag>          pull the release images and start everything, then HTTPS
#   jannet-oracle.sh publish-app <folder>  give the Android app in this folder to installed apps (Update button)
#   jannet-oracle.sh push-on <folder>      messages on phones while the app is closed (docs/PHONE_MESSAGES.md)
#   jannet-oracle.sh status                containers, health, certificate
#   jannet-oracle.sh backup                dump both MySQL servers and the photos, encrypted, kept 14 days
#   jannet-oracle.sh install-backup-timer  nightly backup at 02:30 India time (and upload if configured)
#   jannet-oracle.sh open-backup <file.enc>          decrypt a backup into a folder
#   jannet-oracle.sh restore-platform <file.sql.gz>   replace the platform database with a dump (AWS pilot backup)
#   jannet-oracle.sh restore-societies <file.sql.gz>  load society databases from a backup
#   jannet-oracle.sh restore-storage <file.tar.gz>    load complaint and society photos
#
# Secrets never appear in this script's output. The env file is chmod 600 and
# owned by root. See docs/ORACLE_CLOUD.md.

set -euo pipefail

APP_DIR=/opt/jannet-ai
REPO_DIR="$APP_DIR/repo"
CONFIG="$APP_DIR/config/jannet.env"
BACKUP_DIR="$APP_DIR/backups"
REPO_URL="${JANNET_REPO_URL:-https://github.com/akashkr1290/JanNet-AI.git}"
IMAGE_PREFIX="${JANNET_IMAGE_PREFIX:-ghcr.io/akashkr1290/jannet-ai}"
CERT_NAME=jannet-oracle
CERT_DIR="/etc/letsencrypt/live/$CERT_NAME"
NGINX_CONF=/etc/nginx/conf.d/jannet.conf
APP_FILES=/var/www/jannet-app

die() { echo "ERROR: $*" >&2; exit 1; }
say() { echo "==> $*"; }

compose() {
  local override=deployment/oracle/docker-compose.oracle-override.yml
  if is_small; then override=deployment/oracle/docker-compose.small-override.yml; fi
  (cd "$REPO_DIR" && sudo --preserve-env=BACKEND_IMAGE,AI_SERVICE_IMAGE docker compose --env-file .env \
    -f docker/docker-compose.yml \
    -f deployment/docker-compose.pilot-override.yml \
    -f "$override" "$@")
}

mem_kb() { awk '/^MemTotal:/ { print $2 }' /proc/meminfo; }
# Under 6 GB of RAM counts as small (t4g.small has 2 GB, the Oracle A1 24 GB).
ram_is_small() { [ "$(mem_kb)" -lt 6000000 ]; }
is_small() {
  local p
  p=$(env_get JANNET_HOST_PROFILE)
  if [ -n "$p" ]; then [ "$p" = small ]; else ram_is_small; fi
}
# Container that holds the society databases (jn_soc_*).
society_container() { if is_small; then echo jannet-mysql; else echo jannet-mysql-society; fi; }

# value of KEY in the env file (root-only file, read with sudo)
env_get() { sudo awk -F= -v k="$1" '$1 == k { sub(/^[^=]*=/, ""); print; exit }' "$CONFIG" 2>/dev/null || true; }

env_set_if_missing() {
  local key="$1" value="$2"
  if [ -z "$(env_get "$key")" ]; then
    sudo sed -i "/^${key}=/d" "$CONFIG"
    printf '%s=%s\n' "$key" "$value" | sudo tee -a "$CONFIG" > /dev/null
  fi
}

env_force() {
  local key="$1" value="$2"
  sudo sed -i "/^${key}=/d" "$CONFIG"
  printf '%s=%s\n' "$key" "$value" | sudo tee -a "$CONFIG" > /dev/null
}

random_secret() { openssl rand -hex "${1:-32}"; }

# ---------------------------------------------------------------- setup ----
cmd_setup() {
  say "Packages"
  sudo apt-get update -y
  sudo DEBIAN_FRONTEND=noninteractive apt-get install -y ca-certificates curl git jq gnupg openssl nginx \
    python3-venv iptables-persistent unattended-upgrades fail2ban rclone

  if ! command -v docker > /dev/null; then
    say "Docker (official repository)"
    sudo install -m 0755 -d /etc/apt/keyrings
    curl -fsSL https://download.docker.com/linux/ubuntu/gpg | sudo gpg --dearmor --yes -o /etc/apt/keyrings/docker.gpg
    echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
      | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
    sudo apt-get update -y
    sudo DEBIAN_FRONTEND=noninteractive apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
  fi
  sudo systemctl enable --now docker

  say "Firewall: open 80 and 443 (Oracle Ubuntu images reject everything else by default)"
  for port in 80 443; do
    if ! sudo iptables -C INPUT -p tcp -m state --state NEW --dport "$port" -j ACCEPT 2> /dev/null; then
      local reject
      reject=$(sudo iptables -L INPUT --line-numbers -n | awk '/REJECT/ { print $1; exit }')
      if [ -n "$reject" ]; then
        sudo iptables -I INPUT "$reject" -p tcp -m state --state NEW --dport "$port" -j ACCEPT
      else
        sudo iptables -A INPUT -p tcp -m state --state NEW --dport "$port" -j ACCEPT
      fi
    fi
  done
  sudo netfilter-persistent save > /dev/null

  say "Automatic security updates and SSH brute-force protection"
  sudo dpkg-reconfigure -f noninteractive unattended-upgrades
  sudo systemctl enable --now fail2ban

  if [ ! -f /swapfile ]; then
    # Small servers (2 GB) run MySQL, the JVM and PyTorch together: 4 GB swap keeps them alive.
    local swap=2G
    if ram_is_small; then swap=4G; fi
    say "$swap swap"
    sudo fallocate -l "$swap" /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile > /dev/null && sudo swapon /swapfile
    echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab > /dev/null
    # Use swap only when memory is really short.
    echo 'vm.swappiness=10' | sudo tee /etc/sysctl.d/90-jannet-swap.conf > /dev/null
    sudo sysctl -q -p /etc/sysctl.d/90-jannet-swap.conf || true
  fi
  sudo timedatectl set-timezone Asia/Kolkata || true

  say "certbot"
  if [ ! -x /opt/certbot/bin/certbot ]; then
    sudo python3 -m venv /opt/certbot
    sudo /opt/certbot/bin/pip install --quiet --upgrade pip certbot
  fi
  sudo mkdir -p /var/www/certbot
  sudo rm -f /etc/nginx/sites-enabled/default

  say "Repository"
  sudo mkdir -p "$APP_DIR/config" "$BACKUP_DIR"
  sudo chmod 700 "$APP_DIR/config" "$BACKUP_DIR"
  if [ ! -d "$REPO_DIR/.git" ]; then
    sudo git clone --quiet "$REPO_URL" "$REPO_DIR"
  fi
  say "Setup done. Next: jannet-oracle.sh config [path-to-aws.env]"
}

# --------------------------------------------------------------- config ----
cmd_config() {
  local import="${1:-}"
  sudo mkdir -p "$APP_DIR/config" && sudo chmod 700 "$APP_DIR/config"
  if [ ! -f "$CONFIG" ]; then
    if [ -n "$import" ]; then
      [ -f "$import" ] || die "$import not found"
      sudo install -m 600 -o root -g root "$import" "$CONFIG"
      say "Started from the AWS pilot settings ($import). Delete that copy now: shred -u $import"
    else
      sudo install -m 600 -o root -g root /dev/null "$CONFIG"
    fi
  fi

  say "Secrets that can be made here (kept when already set)"
  env_set_if_missing MYSQL_ROOT_PASSWORD "$(random_secret 24)"
  env_set_if_missing DB_PASSWORD "$(random_secret 24)"
  env_set_if_missing JWT_SECRET "$(random_secret 48)"
  env_set_if_missing AI_SERVICE_API_KEY "$(random_secret 32)"
  env_set_if_missing LOCAL_STORAGE_SIGNING_SECRET "$(random_secret 32)"
  env_set_if_missing WORKER_PROXY_KEY "$(random_secret 32)"
  env_set_if_missing BACKUP_PASSPHRASE "$(random_secret 32)"
  env_set_if_missing SOCIETY_MYSQL_ROOT_PASSWORD "$(random_secret 24)"
  env_set_if_missing SOCIETY_PROVISIONER_USERNAME jannet_provisioner
  env_set_if_missing SOCIETY_PROVISIONER_PASSWORD "$(random_secret 24)"
  env_set_if_missing SOCIETY_DB_CREDENTIAL_SECRET "$(random_secret 48)"

  if [ -z "$(env_get JANNET_HOST_PROFILE)" ]; then
    if ram_is_small; then env_force JANNET_HOST_PROFILE small; else env_force JANNET_HOST_PROFILE large; fi
  fi
  say "Server size: $(env_get JANNET_HOST_PROFILE) ($(( $(mem_kb) / 1024 )) MB RAM)"

  say "Fixed settings for this server"
  env_force DB_NAME jannet_ai
  env_force DB_USERNAME jannet_user
  env_force DB_HOST mysql
  env_force DB_PORT 3306
  env_force SPRING_DATASOURCE_URL "jdbc:mysql://mysql:3306/jannet_ai?useSSL=true&requireSSL=true&verifyServerCertificate=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=utf8"
  # small: the society databases live in the same MySQL server as the platform database
  if is_small; then env_force SOCIETY_DB_HOST mysql; else env_force SOCIETY_DB_HOST mysql-society; fi
  env_force SOCIETY_DB_PORT 3306
  env_force SOCIETY_DB_USER_HOST "172.28.%"
  env_force SOCIETY_DB_URL_OPTIONS "useSSL=true&requireSSL=true&verifyServerCertificate=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=utf8"
  env_force SPRING_PROFILES_ACTIVE prod
  env_force SERVER_PORT 8080
  env_force LOG_FORMAT json
  env_force STORAGE_PROVIDER local
  env_force LOCAL_STORAGE_PATH /app/storage
  env_force RATE_LIMIT_CLIENT_IP_HEADER X-Real-IP
  env_force AI_SERVICE_BASE_URL http://ai-service:8001
  env_force AI_SERVICE_ENABLED true
  env_force AI_SERVICE_ENV production
  env_force AI_SERVICE_HOST 0.0.0.0
  env_force AI_SERVICE_PORT 8001
  env_force REQUIRE_MODEL true

  say "Settings only you know (typing is hidden; press Enter to keep the current value)"
  ask CORS_ALLOWED_ORIGINS "Web app address (https://jannet-ai.pages.dev)" visible
  ask BOOTSTRAP_SUPER_ADMIN_MOBILE "Super Admin mobile number" visible
  ask BOOTSTRAP_SUPER_ADMIN_PASSWORD "Super Admin first password" hidden
  ask ACME_EMAIL "E-mail for the TLS certificate (ZeroSSL fallback)" visible
  ask GEMINI_API_KEY "Gemini API key (Enter = keep or none)" hidden
  ask SMTP_USERNAME "Brevo SMTP login (Enter = keep or none)" visible
  ask SMTP_PASSWORD "Brevo SMTP key (Enter = keep or none)" hidden

  sudo chmod 600 "$CONFIG"
  say "Saved $CONFIG ($(sudo grep -c '=' "$CONFIG") settings). Next: jannet-oracle.sh deploy <tag>"
}

ask() {
  local key="$1" prompt="$2" mode="$3" current value
  current=$(env_get "$key")
  if [ -n "$current" ]; then
    prompt="$prompt [set]"
  fi
  if [ "$mode" = hidden ]; then
    read -r -s -p "$prompt: " value; echo
  else
    read -r -p "$prompt: " value
  fi
  if [ -n "$value" ]; then env_force "$key" "$value"; fi
  unset value
}

# --------------------------------------------------------------- deploy ----
cmd_deploy() {
  local tag="${1:?Usage: jannet-oracle.sh deploy <tag>, e.g. v0.8.0}"
  # The config folder is root-only (chmod 700), so the check below must run as
  # root, the same as backup does.
  [ "$(id -u)" = 0 ] || exec sudo "$0" deploy "$tag"
  [ -f "$CONFIG" ] || die "run 'jannet-oracle.sh config' first"
  say "Code for $tag"
  sudo git -C "$REPO_DIR" fetch --quiet --tags origin
  sudo git -C "$REPO_DIR" checkout --quiet "refs/tags/$tag" || die "tag $tag not found"
  sudo install -m 600 -o root -g root "$CONFIG" "$REPO_DIR/.env"

  export BACKEND_IMAGE="$IMAGE_PREFIX/backend:$tag"
  export AI_SERVICE_IMAGE="$IMAGE_PREFIX/ai-service:$tag"
  say "Images $tag (this machine: $(uname -m))"
  local services=(mysql mysql-society ai-service backend)
  if is_small; then services=(mysql ai-service backend); fi
  compose pull "${services[@]}"
  compose up -d --remove-orphans "${services[@]}"

  say "Waiting for the backend (a 2 GB server can take several minutes)"
  local i
  for i in $(seq 1 120); do
    if curl -fsS http://127.0.0.1:8080/actuator/health 2> /dev/null | grep -q '"UP"'; then
      say "Backend is UP"
      break
    fi
    [ "$i" = 120 ] && die "backend did not become healthy in 10 minutes: sudo docker logs jannet-backend --tail 100"
    sleep 5
  done
  # Old release images fill a small disk quickly.
  sudo docker image prune -af > /dev/null || true
  setup_https
  echo "$tag" | sudo tee "$APP_DIR/DEPLOYED_TAG" > /dev/null
  say "Deployed $tag. API origin: https://$(origin_host)/api/v1"
}

public_ip() {
  local ip="${JANNET_PUBLIC_IP:-}"
  [ -n "$ip" ] || ip=$(curl -fsS --max-time 10 https://api.ipify.org || curl -fsS --max-time 10 https://ifconfig.me || true)
  echo "$ip" | grep -qE '^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$' || die "could not find this server's public IPv4 (set JANNET_PUBLIC_IP)"
  echo "$ip"
}

origin_host() { local ip; ip=$(public_ip); echo "${ip//./-}.sslip.io"; }

# Same request path as the AWS pilot (deployment/aws/PILOT_README.md): the
# Cloudflare Worker calls https://<ip>.sslip.io; nginx forwards /api/v1 to the
# backend and passes the caller's IP on only when the Worker's key matches.
write_nginx() {
  local tls="$1" key
  key=$(env_get WORKER_PROXY_KEY)
  local locations
  locations=$(cat << 'LOC'
    client_max_body_size 11M;
    location /actuator/health {
        proxy_pass http://127.0.0.1:8080/actuator/health;
        proxy_set_header X-Real-IP $remote_addr;
    }
    # Android app and latest.json (publish-app); plain files, no backend.
    location /api/v1/public/app/ {
        alias /var/www/jannet-app/;
        types { application/json json; application/vnd.android.package-archive apk; }
        add_header Cache-Control "no-cache" always;
        add_header X-Content-Type-Options nosniff always;
    }
    location /api/v1/ {
        proxy_pass http://127.0.0.1:8080/api/v1/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $jannet_client_ip;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header X-Request-Id $request_id;
        proxy_read_timeout 30s;
        proxy_connect_timeout 5s;
    }
    location / {
        return 404;
    }
LOC
)
  {
    cat << NGINX
map_hash_bucket_size 128;
map \$http_x_jannet_proxy_key \$jannet_via_worker {
    default 0;
    "$key" 1;
}
map \$jannet_via_worker \$jannet_client_ip {
    default \$remote_addr;
    1       \$http_x_jannet_client_ip;
}
server_tokens off;
NGINX
    if [ "$tls" = 1 ]; then
      cat << NGINX
server {
    listen 80;
    server_name _;
    location /.well-known/acme-challenge/ { root /var/www/certbot; }
    location / { return 308 https://\$host\$request_uri; }
}
server {
    listen 443 ssl;
    server_name _;
    ssl_certificate     $CERT_DIR/fullchain.pem;
    ssl_certificate_key $CERT_DIR/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;
    ssl_session_cache shared:jannet_tls:10m;
    add_header Strict-Transport-Security "max-age=31536000" always;
    add_header X-Content-Type-Options nosniff always;
$locations
}
NGINX
    else
      cat << NGINX
server {
    listen 80;
    server_name _;
    location /.well-known/acme-challenge/ { root /var/www/certbot; }
$locations
}
NGINX
    fi
  } | sudo tee "$NGINX_CONF" > /dev/null
  sudo chmod 600 "$NGINX_CONF"
  sudo nginx -t > /dev/null 2>&1 || die "nginx rejected the new config (sudo nginx -t)"
  sudo systemctl enable nginx > /dev/null 2>&1
  sudo systemctl restart nginx
}

cert_matches() {
  sudo test -f "$CERT_DIR/fullchain.pem" && sudo openssl x509 -in "$CERT_DIR/fullchain.pem" -noout -text | grep -q "DNS:$1"
}

setup_https() {
  local host email
  host=$(origin_host)
  if ! cert_matches "$host"; then
    write_nginx 0
    email=$(env_get ACME_EMAIL)
    local args=(certonly --webroot -w /var/www/certbot -d "$host" --cert-name "$CERT_NAME" --keep-until-expiring
                --non-interactive --agree-tos --deploy-hook "systemctl reload nginx")
    if [ -n "$email" ]; then args+=(-m "$email"); else args+=(--register-unsafely-without-email); fi
    if ! sudo /opt/certbot/bin/certbot "${args[@]}"; then
      say "Let's Encrypt refused $host (shared sslip.io quota?) - trying ZeroSSL"
      [ -n "$email" ] || die "set ACME_EMAIL (jannet-oracle.sh config) for the ZeroSSL fallback"
      local eab kid hmac
      eab=$(curl -s --max-time 30 --data-urlencode "email=$email" https://api.zerossl.com/acme/eab-credentials-email || true)
      kid=$(echo "$eab" | jq -r '.eab_kid // empty' 2> /dev/null || true)
      hmac=$(echo "$eab" | jq -r '.eab_hmac_key // empty' 2> /dev/null || true)
      [ -n "$kid" ] && [ -n "$hmac" ] || die "ZeroSSL did not return account credentials"
      sudo /opt/certbot/bin/certbot "${args[@]}" --server https://acme.zerossl.com/v2/DV90 \
        --eab-kid "$kid" --eab-hmac-key "$hmac" || die "no TLS certificate for $host"
    fi
  fi
  write_nginx 1
  if [ ! -f /etc/systemd/system/certbot-renew.timer ]; then
    sudo tee /etc/systemd/system/certbot-renew.service > /dev/null << 'UNIT'
[Unit]
Description=Renew the JanNet AI TLS certificate
[Service]
Type=oneshot
ExecStart=/opt/certbot/bin/certbot renew --quiet --deploy-hook "systemctl reload nginx"
UNIT
    sudo tee /etc/systemd/system/certbot-renew.timer > /dev/null << 'UNIT'
[Unit]
Description=Twice-daily TLS certificate renewal check (JanNet AI)
[Timer]
OnCalendar=*-*-* 03,15:17:00
RandomizedDelaySec=1h
Persistent=true
[Install]
WantedBy=timers.target
UNIT
    sudo systemctl daemon-reload
    sudo systemctl enable --now certbot-renew.timer
  fi
}

# ---------------------------------------------------------- publish-app ----
# <folder> holds latest.json and the two APKs of one release build (the
# "app-for-server" artifact of the Android APK workflow). latest.json goes last,
# so an app never hears of a file that is not there yet.
cmd_publish_app() {
  local from="${1:?Usage: jannet-oracle.sh publish-app <folder>}" name sum
  [ -f "$from/latest.json" ] || die "$from/latest.json not found"
  sudo install -d -m 755 "$APP_FILES"
  while read -r name sum; do
    [[ "$name" =~ ^app-[0-9]+-[a-z0-9-]+\.apk$ ]] || die "unexpected file name in latest.json"
    echo "$sum  $from/$name" | sha256sum --check --quiet || die "$name is damaged"
    sudo install -m 644 "$from/$name" "$APP_FILES/$name"
  done < <(jq -r '.files[] | "\(.name) \(.sha256)"' "$from/latest.json")
  # One address that always gives the newest app, for people who do not have it yet.
  # NagrikConnect.apk is the address from before the app was called MyNivjan; links to it still work.
  sudo install -m 644 "$from/$(jq -r '.files["arm64-v8a"].name' "$from/latest.json")" "$APP_FILES/MyNivjan.apk.new"
  sudo mv "$APP_FILES/MyNivjan.apk.new" "$APP_FILES/MyNivjan.apk"
  sudo ln -sfn MyNivjan.apk "$APP_FILES/NagrikConnect.apk"
  sudo install -m 644 "$from/latest.json" "$APP_FILES/latest.json.new"
  sudo mv "$APP_FILES/latest.json.new" "$APP_FILES/latest.json"
  # Phones may still be downloading the build before this one: keep two builds.
  sudo find "$APP_FILES" -name 'app-*.apk' -printf '%T@ %p\n' | sort -rn | tail -n +5 | cut -d' ' -f2- | sudo xargs -r rm -f
  write_nginx 1
  curl -fsS --resolve "$(origin_host):443:127.0.0.1" "https://$(origin_host)/api/v1/public/app/latest.json" \
    | jq -e --argjson b "$(jq .build "$from/latest.json")" '.build == $b' > /dev/null || die "nginx does not give out the app"
  say "Android app $(jq -r '.version' "$from/latest.json") (build $(jq .build "$from/latest.json")) is out"
}

# --------------------------------------------------------------- status ----
# --------------------------------------------------------------- push-on ----
# <folder> holds service-account.json (secret, for the backend) and push.json
# (public ids the app needs). Made by deployment/scripts/push-setup.sh.
cmd_push_on() {
  local from="${1:?Usage: jannet-oracle.sh push-on <folder>}" pair
  jq -e '.type == "service_account" and .private_key != null' "$from/service-account.json" > /dev/null || die "service-account.json is not a Firebase service account"
  jq -e '.appId and .apiKey and .projectId and .senderId' "$from/push.json" > /dev/null || die "push.json is not complete"
  [ "$(jq -r .project_id "$from/service-account.json")" = "$(jq -r .projectId "$from/push.json")" ] || die "the two files belong to different Firebase projects"
  # The config folder is closed to everybody but root; the backend in its container reads the file as another user.
  sudo install -d -m 755 "$APP_DIR/config/firebase"
  sudo install -m 644 "$from/service-account.json" "$APP_DIR/config/firebase/service-account.json"
  for pair in NOTIFICATION_PUSH_ENABLED=true FIREBASE_CREDENTIALS_PATH=/app/firebase/service-account.json; do
    sudo sed -i "/^${pair%%=*}=/d" "$CONFIG"
    echo "$pair" | sudo tee -a "$CONFIG" > /dev/null
  done
  "$0" deploy "$(cat "$APP_DIR/DEPLOYED_TAG")"
  sudo docker exec jannet-backend test -r /app/firebase/service-account.json || die "the backend cannot read the service account"
  sudo install -d -m 755 "$APP_FILES"
  sudo install -m 644 "$from/push.json" "$APP_FILES/push.json"
  say "Phone messages are on. Phones start with them when the app is opened the next time."
}

cmd_status() {
  sudo docker ps --format 'table {{.Names}}\t{{.Status}}\t{{.Image}}'
  echo
  echo "Deployed tag: $(cat "$APP_DIR/DEPLOYED_TAG" 2> /dev/null || echo none)"
  echo -n "Backend health: "; curl -fsS --max-time 5 http://127.0.0.1:8080/actuator/health 2> /dev/null || echo "DOWN"
  echo
  local host; host=$(origin_host)
  echo "API origin: https://$host/api/v1"
  if cert_matches "$host"; then
    sudo openssl x509 -in "$CERT_DIR/fullchain.pem" -noout -issuer -enddate
  else
    echo "No TLS certificate for $host yet"
  fi
  echo "Android app: $(jq -r '"\(.version) (build \(.build))"' "$APP_FILES/latest.json" 2> /dev/null || echo "none published")"
  echo "Disk: $(df -h / | awk 'NR==2 { print $3 " used of " $2 }')"
  echo "Memory: $(free -m | awk '/^Mem:/ { print $3 " MB used of " $2 }'), swap $(free -m | awk '/^Swap:/ { print $3 " MB used of " $2 }')"
  echo "Server size: $(env_get JANNET_HOST_PROFILE)"
  echo "Last backup: $(sudo ls -1t "$BACKUP_DIR" 2> /dev/null | head -n 1 || true)"
}

# --------------------------------------------------------------- backup ----
# One encrypted file per run: the platform database, every society database
# and the photos. Encrypted with BACKUP_PASSPHRASE (AES-256, openssl), kept 14
# days here; uploaded to Oracle Object Storage when rclone remote "jannet-backup"
# is configured (docs/ORACLE_CLOUD.md, "Backups").
cmd_backup() {
  # Runs as root (the nightly timer does), so the passphrase never goes on a command line.
  [ "$(id -u)" = 0 ] || exec sudo "$0" backup
  local stamp work out
  stamp=$(date -u +%Y%m%dT%H%M%SZ)
  work=$(mktemp -d)
  out="$BACKUP_DIR/jannet-$stamp.tar.gz.enc"
  JANNET_BACKUP_PASSPHRASE=$(env_get BACKUP_PASSPHRASE)
  export JANNET_BACKUP_PASSPHRASE
  [ -n "$JANNET_BACKUP_PASSPHRASE" ] || die "BACKUP_PASSPHRASE is not set (jannet-oracle.sh config)"
  mkdir -p "$BACKUP_DIR" && chmod 700 "$BACKUP_DIR"

  say "Platform database"
  docker exec jannet-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --routines --triggers --no-tablespaces --databases jannet_ai' \
    | gzip > "$work/platform.sql.gz"
  say "Society databases"
  local dbs
  local soc
  soc=$(society_container)
  dbs=$(docker exec "$soc" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N -e "SHOW DATABASES LIKE '"'"'jn\\_soc\\_%'"'"'"' | tr '\n' ' ')
  if [ -n "${dbs// /}" ]; then
    # Only the society databases: their MySQL users are made again from SOCIETY_DB_CREDENTIAL_SECRET
    # by the backend (SocietyProvisioner) after a restore.
    docker exec "$soc" sh -c "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysqldump -uroot --single-transaction --routines --triggers --no-tablespaces --databases $dbs" \
      | gzip > "$work/societies.sql.gz"
  fi
  say "Photos"
  docker run --rm -v docker_backend_storage:/data:ro -v "$work":/out alpine:3.20 tar -czf /out/storage.tar.gz -C /data . \
    || say "no photo volume yet"

  local f
  for f in "$work"/*.sql.gz; do
    gzip -t "$f" || die "$f is not a complete gzip file"
    gzip -dc "$f" | tail -n 1 | grep -q "Dump completed" || die "$(basename "$f") is incomplete"
  done
  tar -czf - -C "$work" . | openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -salt -pass env:JANNET_BACKUP_PASSPHRASE -out "$out"
  chmod 600 "$out"
  rm -rf "$work"
  unset JANNET_BACKUP_PASSPHRASE
  say "Backup: $out ($(du -h "$out" | cut -f1))"
  find "$BACKUP_DIR" -name 'jannet-*.tar.gz.enc' -mtime +14 -delete
  if rclone listremotes 2> /dev/null | grep -q '^jannet-backup:'; then
    rclone copy "$out" "jannet-backup:jannet-backups/" && say "Uploaded to Object Storage"
    rclone delete --min-age 30d "jannet-backup:jannet-backups/" || true
  fi
}

# Opens a backup made by cmd_backup into a folder (platform.sql.gz, societies.sql.gz, storage.tar.gz).
cmd_open_backup() {
  [ "$(id -u)" = 0 ] || exec sudo "$0" open-backup "$@"
  local file="${1:?Usage: jannet-oracle.sh open-backup <jannet-....tar.gz.enc>}" dir
  [ -f "$file" ] || die "$file not found"
  dir="$BACKUP_DIR/opened-$(date -u +%Y%m%dT%H%M%SZ)"
  mkdir -p "$dir" && chmod 700 "$dir"
  JANNET_BACKUP_PASSPHRASE=$(env_get BACKUP_PASSPHRASE)
  export JANNET_BACKUP_PASSPHRASE
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -pass env:JANNET_BACKUP_PASSPHRASE -in "$file" | tar -xzf - -C "$dir"
  unset JANNET_BACKUP_PASSPHRASE
  ls -l "$dir"
  say "Then: restore-platform $dir/platform.sql.gz, restore-societies $dir/societies.sql.gz, restore-storage $dir/storage.tar.gz"
}

cmd_install_backup_timer() {
  sudo install -m 755 "$REPO_DIR/deployment/oracle/jannet-oracle.sh" /usr/local/bin/jannet-oracle.sh
  sudo tee /etc/systemd/system/jannet-backup.service > /dev/null << UNIT
[Unit]
Description=JanNet AI nightly backup
[Service]
Type=oneshot
User=root
ExecStart=/usr/local/bin/jannet-oracle.sh backup
UNIT
  sudo tee /etc/systemd/system/jannet-backup.timer > /dev/null << 'UNIT'
[Unit]
Description=JanNet AI nightly backup at 02:30 India time
[Timer]
OnCalendar=*-*-* 02:30:00 Asia/Kolkata
Persistent=true
[Install]
WantedBy=timers.target
UNIT
  sudo systemctl daemon-reload
  sudo systemctl enable --now jannet-backup.timer
  systemctl list-timers jannet-backup.timer --no-pager
}

# -------------------------------------------------------------- restore ----
cmd_restore_platform() {
  local file="${1:?Usage: jannet-oracle.sh restore-platform <file.sql.gz>}"
  [ -f "$file" ] || die "$file not found"
  gzip -t "$file" || die "$file is not a complete gzip file"
  say "Loading $file into jannet_ai (the backend is stopped meanwhile)"
  compose stop backend
  # Start from an empty database: the first deploy already ran the newest Flyway
  # migrations, and an older dump would leave those tables behind while its
  # flyway_schema_history says they were never made (the next start would fail
  # with "table already exists"). The backend runs the missing migrations at start.
  # jannet_user keeps its rights: MySQL does not drop grants with the database.
  sudo docker exec jannet-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -e "DROP DATABASE IF EXISTS jannet_ai; CREATE DATABASE jannet_ai"'
  # A pilot dump made without --databases has no CREATE DATABASE/USE lines.
  gzip -dc "$file" | sudo docker exec -i jannet-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot jannet_ai'
  compose start backend
  say "Waiting for the backend to apply the newer migrations"
  local i
  for i in $(seq 1 120); do
    if curl -fsS http://127.0.0.1:8080/actuator/health 2> /dev/null | grep -q '"UP"'; then break; fi
    [ "$i" = 120 ] && die "backend did not come back in 10 minutes: sudo docker logs jannet-backend --tail 100"
    sleep 5
  done
  say "Restored. Check: jannet-oracle.sh status"
}

cmd_restore_societies() {
  local file="${1:?Usage: jannet-oracle.sh restore-societies <societies.sql.gz>}"
  [ -f "$file" ] || die "$file not found"
  gzip -t "$file" || die "$file is not a complete gzip file"
  say "Loading society databases (the backend is stopped meanwhile)"
  compose stop backend
  gzip -dc "$file" | sudo docker exec -i "$(society_container)" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot'
  # The backend re-creates each society's MySQL user and grants at start (SocietyMigrationsOnStartup).
  compose start backend
  say "Restored"
}

cmd_restore_storage() {
  local file="${1:?Usage: jannet-oracle.sh restore-storage <file.tar.gz>}"
  [ -f "$file" ] || die "$file not found"
  sudo docker run --rm -v docker_backend_storage:/data -v "$(cd "$(dirname "$file")" && pwd)":/in:ro alpine:3.20 \
    tar -xzf "/in/$(basename "$file")" -C /data
  say "Photos restored"
}

case "${1:-}" in
  setup) cmd_setup ;;
  config) cmd_config "${2:-}" ;;
  deploy) cmd_deploy "${2:-}" ;;
  publish-app) cmd_publish_app "${2:-}" ;;
  push-on) cmd_push_on "${2:-}" ;;
  status) cmd_status ;;
  backup) cmd_backup ;;
  install-backup-timer) cmd_install_backup_timer ;;
  open-backup) cmd_open_backup "${2:-}" ;;
  restore-platform) cmd_restore_platform "${2:-}" ;;
  restore-societies) cmd_restore_societies "${2:-}" ;;
  restore-storage) cmd_restore_storage "${2:-}" ;;
  *) sed -n '2,31p' "$0"; exit 1 ;;
esac
