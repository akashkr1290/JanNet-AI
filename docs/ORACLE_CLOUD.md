# JanNet AI on Oracle Cloud Always Free (Section 6)

The pilot moves from one AWS EC2 `t3.small` (2 GB RAM) to one Oracle Cloud
Always Free Ampere A1 server (4 OCPU, 24 GB RAM, arm64). The rest of the
request path does not change:

```
Browser --HTTPS--> Cloudflare Pages (Flutter web app, unchanged)
Browser --HTTPS--> Cloudflare Worker jannet-api (unchanged, only ORIGIN_URL moves)
                       v  HTTPS to <oracle-ip>.sslip.io
Oracle A1 server: nginx :443 --> backend :8080
                  docker: mysql (platform data), mysql-society (society databases), ai-service, backend
```

New on this server:

- **Two MySQL servers.** `mysql` keeps the platform database (accounts, civic
  complaints). `mysql-society` keeps only the society databases (`jn_soc_*`),
  with its own root password. Neither is reachable from outside the Docker
  network.
- **Society MySQL users are limited to the Docker network** (`172.28.%`).
- **Encrypted nightly backups** of both MySQL servers and the photos, kept 14
  days on the server and, if set up, 30 days in Oracle Object Storage.
- **Multi-arch images**: `release-image-publish.yml` now builds backend and
  ai-service for `linux/amd64` and `linux/arm64`; the same tag runs on AWS and
  on Oracle.

Everything below is run from your laptop's Ubuntu (WSL) terminal or on the
Oracle server over SSH. Secrets are never typed on a command line or printed.

## Cost and limits (0 paid)

| Resource | Always Free allowance | Used |
| --- | --- | --- |
| Ampere A1 compute | 4 OCPU, 24 GB RAM in total | one VM: 4 OCPU, 24 GB |
| Block volume | 200 GB in total | boot volume 100 GB |
| Object Storage | 20 GB | backups, about 30 days |
| Outbound data | 10 TB a month | far below |

- Keep the account on **Free Tier**. Do not upgrade to Pay As You Go: that is
  the only way charges can start.
- Oracle can reclaim Always Free compute that stays idle for 7 days (very low
  CPU, network and memory use). JanNet's backend, AI service and two MySQL
  servers keep the machine busy enough in normal use; check the Oracle e-mail
  inbox for any "idle instance" notice.
- "Out of host capacity" when creating an A1 instance is common in busy
  regions. Try the other availability domain or try again later.

## 1. SSH key (laptop)

```bash
mkdir -p ~/.ssh/jannet-oracle && chmod 700 ~/.ssh/jannet-oracle && ssh-keygen -t ed25519 -N "" -C jannet-oracle -f ~/.ssh/jannet-oracle/jannet-oracle.key && cat ~/.ssh/jannet-oracle/jannet-oracle.key.pub
```

The last line prints the **public** key (safe to paste in the console). The
private key file never leaves your laptop.

## 2. Create the server (Oracle Console)

1. Menu > Compute > Instances > **Create instance**. Name `jannet-pilot`.
2. **Image**: Canonical Ubuntu 24.04 (the aarch64 build is picked with the shape).
3. **Shape**: Change shape > Ampere > `VM.Standard.A1.Flex`, **4 OCPU, 24 GB**.
   The console shows "Always Free-eligible".
4. **Networking**: create a new VCN and public subnet, **Assign a public IPv4 address: yes**.
5. **SSH keys**: Paste public key > paste the line from step 1.
6. **Boot volume**: specify size **100 GB**.
7. Create. Note the **Public IP address** when it is Running. It stays the
   same when the server is stopped and started; it is lost only if the
   instance is terminated.

## 3. Open ports 80 and 443 (Oracle Console)

Instance > Subnet > Default Security List > **Add Ingress Rules**, twice:
Source CIDR `0.0.0.0/0`, IP protocol TCP, destination port `80`; then the same
for `443`. Port 22 is already open. (The server's own firewall is opened by
the setup script.)

## 4. Set up the server

From the laptop, log in (replace the IP):

```bash
ssh -i ~/.ssh/jannet-oracle/jannet-oracle.key ubuntu@<oracle-ip>
```

On the server:

```bash
curl -fsSL https://raw.githubusercontent.com/akashkr1290/JanNet-AI/main/deployment/oracle/jannet-oracle.sh -o jannet-oracle.sh && chmod +x jannet-oracle.sh && ./jannet-oracle.sh setup
```

It installs Docker, nginx, certbot, rclone, fail2ban and automatic security
updates, opens 80/443 in the server firewall, adds 2 GB swap, sets India time
and clones the repository to `/opt/jannet-ai/repo`.

## 5. Move the data from AWS

**Laptop**, from the repository root (needs the same AWS access as
`deployment/scripts/pilot.sh`):

```bash
deployment/oracle/migrate-from-aws.sh copy <oracle-ip>
```

It makes a checked backup of the pilot database, copies the photos and the
pilot settings, and puts the three files in `~/migrate` on the Oracle server.
AWS is not changed.

**Oracle server**: settings first (the AWS values are kept; new society
secrets are made; you are asked only for what is missing, typing hidden):

```bash
./jannet-oracle.sh config ~/migrate/aws.env
```

Then the first release with Sections 2 to 7 (the tag must exist and its images
must be published, see "Releases" below), the database and the photos:

```bash
./jannet-oracle.sh deploy <tag> && ./jannet-oracle.sh restore-platform ~/migrate/platform.sql.gz && ./jannet-oracle.sh restore-storage ~/migrate/storage.tar.gz && shred -u ~/migrate/* && ./jannet-oracle.sh status
```

`status` must show the backend UP and a certificate for `<ip>.sslip.io`.

## 6. Switch the app to Oracle (laptop)

```bash
deployment/oracle/migrate-from-aws.sh switch-worker <oracle-ip>
```

It refuses unless Oracle answers on HTTPS. Then open
https://jannet-ai.pages.dev, log in and check a complaint photo. Commit the
changed `deployment/cloudflare/worker/wrangler.toml`.

Keep AWS running for a few days as the fallback (switching back is the same
command with the AWS IP). Then stop the EC2 instance in the AWS console.

## 7. Backups

Nightly at 02:30 India time:

```bash
./jannet-oracle.sh install-backup-timer
```

Backups are AES-256 encrypted with `BACKUP_PASSPHRASE` from the server's
settings file. **Copy that passphrase to your password manager once**
(`sudo grep '^BACKUP_PASSPHRASE=' /opt/jannet-ai/config/jannet.env`, on the
server, not in a chat): without it a backup cannot be opened.

Off-server copies (Oracle Object Storage, Always Free 20 GB):

1. Console > Storage > Buckets > Create bucket `jannet-backups` (Standard, private).
2. Profile > User settings > **Customer secret keys** > Generate. Keep the window open.
3. Note your **Object Storage namespace** (Profile > Tenancy) and region key (for example `ap-hyderabad-1`).
4. On the server (the two keys are typed hidden):

```bash
read -r -p "Namespace: " NS && read -r -p "Region (e.g. ap-hyderabad-1): " RG && read -r -s -p "Access key: " AK && echo && read -r -s -p "Secret key: " SK && echo && sudo rclone config create jannet-backup s3 provider Other endpoint "https://$NS.compat.objectstorage.$RG.oraclecloud.com" region "$RG" access_key_id "$AK" secret_access_key "$SK" no_check_bucket true > /dev/null && unset AK SK && sudo ./jannet-oracle.sh backup
```

Restore: `jannet-oracle.sh open-backup <file.enc>`, then
`restore-platform`, `restore-societies` and `restore-storage` with the files
it lists.

## Releases

1. Merge to `main`, then tag: `git tag v0.8.0 && git push origin v0.8.0`.
2. `release-image-publish.yml` builds amd64 and arm64 images (the arm64
   ai-service build takes longest, up to about an hour).
3. `deploy-oracle.yml` deploys the tag to Oracle once the images exist, when
   the repository has variable `ORACLE_HOST` and secrets `ORACLE_SSH_KEY` and
   `ORACLE_SSH_KNOWN_HOSTS`. Without them, deploy by hand on the server:
   `./jannet-oracle.sh deploy v0.8.0`.

Deploy key for GitHub Actions (laptop; a separate key, only for deploys):

```bash
ssh-keygen -t ed25519 -N "" -C jannet-deploy -f ~/.ssh/jannet-oracle/deploy.key && ssh-copy-id -i ~/.ssh/jannet-oracle/deploy.key.pub -o "IdentityFile ~/.ssh/jannet-oracle/jannet-oracle.key" ubuntu@<oracle-ip> && gh secret set ORACLE_SSH_KEY < ~/.ssh/jannet-oracle/deploy.key && ssh-keyscan -t ed25519 <oracle-ip> 2> /dev/null | gh secret set ORACLE_SSH_KNOWN_HOSTS && gh variable set ORACLE_HOST --body <oracle-ip>
```

Rollback: deploy the previous tag. Tags that add a Flyway migration are
forward-only: restore the last backup instead.

## Files

| File | What |
| --- | --- |
| `deployment/oracle/jannet-oracle.sh` | server script: setup, config, deploy, status, backup, restore |
| `deployment/oracle/docker-compose.oracle-override.yml` | second MySQL, memory limits, fixed subnet |
| `deployment/oracle/mysql-society-init/01-provisioner.sh` | creates the society provisioner account on first start |
| `deployment/oracle/docker-compose.small-override.yml` | the same server script on a 2 GB machine (one MySQL), see `docs/AWS_JANNET_ACCOUNT.md` |
| `deployment/oracle/migrate-from-aws.sh` | laptop script: copy from AWS, switch the Worker |
| `.github/workflows/deploy-oracle.yml` | deploy a tag over SSH |
