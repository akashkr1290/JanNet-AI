# JanNet AI on the new AWS account (one t4g.small, lowest credit use)

The pilot moves from the old AWS account (710404047578, its Free Tier credit is
used up) to the new **JanNet** account (311160248028, Free plan, USD 100 credit,
ends 7 June 2027). Everything runs on **one EC2 t4g.small** (2 vCPU, 2 GB RAM,
arm64) with Ubuntu 24.04. The Cloudflare Worker and the Pages web app do not
change; only the Worker's `ORIGIN_URL` moves to the new server.

```
Browser --HTTPS--> Cloudflare Pages (Flutter web app, unchanged)
Browser --HTTPS--> Cloudflare Worker jannet-api (unchanged, ORIGIN_URL moves)
                       v  HTTPS to <new-ip>.sslip.io
t4g.small: nginx :443 --> backend :8080
           docker: mysql (platform + society databases), ai-service, backend
```

The server is run with the same script as the Oracle plan,
`deployment/oracle/jannet-oracle.sh`. On a server with less than 6 GB of RAM it
uses the **small** layout (`deployment/oracle/docker-compose.small-override.yml`):
one MySQL server for the platform and the society databases, memory limits for
2 GB, and 4 GB of swap.

## Credit use

| What | About per month |
| --- | --- |
| EC2 t4g.small (USD 0.0112 an hour, Mumbai) | USD 8.2 |
| Public IPv4 address (USD 0.005 an hour) | USD 3.7 |
| 20 GB gp3 disk | USD 2 |
| **Total** | **about USD 14** |

USD 100 lasts about 7 months, longer than the 6-month Free plan. The old pilot
used about USD 36 a month (t3.small, Amplify, S3, Secrets Manager).

Rules that keep it there:

- Free plan only. Never press "Upgrade plan".
- No Elastic IP, load balancer, NAT gateway, RDS, S3, CloudWatch alarms, Secrets
  Manager or Amplify in this account. Settings live in a root-only file on the
  server; Parameter Store is not needed.
- CPU credits are **standard**: a long CPU burst slows down, it is never billed.
- Do not join AWS Organizations (that switches the account to the Paid plan).
- Earn the extra credits: Console Home > "Explore AWS" activities, USD 20 each,
  up to USD 100. Do **"Set up a cost budget using AWS Budgets"** first: it also
  e-mails you if anything starts to cost money.
- `new-server.sh cost` (in CloudShell) lists everything that uses credits.

## 1. Prepare the account (console)

1. Region (top right): **Asia Pacific (Mumbai) ap-south-1**.
2. Account menu > Security credentials > **Assign MFA device** (authenticator app).
3. Console Home > Explore AWS > the Budgets activity (budget with e-mail alert).

## 2. Release with arm64 images (laptop)

Merge to `main`, CI green, then:

```bash
cd ~/jannet-section1 && git fetch origin && git tag -a v0.8.0-pilot origin/main -m "Sections 1-7 on the new AWS account" && git push origin v0.8.0-pilot && sleep 20 && gh run watch "$(gh run list --workflow release-image-publish.yml --limit 1 --json databaseId -q '.[0].databaseId')" --exit-status
```

The arm64 ai-service image takes the longest (up to about an hour). The
web-frontend job may fail by design (the web app is published by `pilot.sh deploy-web`).

## 3. SSH key and your IP (laptop)

```bash
mkdir -p ~/.ssh/jannet-server && chmod 700 ~/.ssh/jannet-server && ssh-keygen -t ed25519 -N "" -C jannet-server -f ~/.ssh/jannet-server/jannet-server.key && echo && cat ~/.ssh/jannet-server/jannet-server.key.pub && echo "Your IP: $(curl -s https://checkip.amazonaws.com)"
```

The public key line (it starts with `ssh-ed25519`) and your IP are not secret.
The private key never leaves the laptop.

## 4. Create the server (AWS CloudShell of the new account)

Console top bar > **CloudShell** (the `>_` icon), region Mumbai:

```bash
curl -fsSL https://raw.githubusercontent.com/akashkr1290/JanNet-AI/main/deployment/aws/new-server.sh -o new-server.sh && chmod +x new-server.sh && ./new-server.sh create "<public key line>" <your-ip>
```

It prints the server's public IP and the SSH command.

## 5. Set up the server (laptop, then on the server)

```bash
ssh -i ~/.ssh/jannet-server/jannet-server.key ubuntu@<new-ip>
```

On the server:

```bash
curl -fsSL https://raw.githubusercontent.com/akashkr1290/JanNet-AI/main/deployment/oracle/jannet-oracle.sh -o jannet-oracle.sh && chmod +x jannet-oracle.sh && ./jannet-oracle.sh setup
```

## 6. Copy the data from the old account (laptop, repository root)

Uses your AWS CLI login of the **old** account and the old pilot key, exactly
like `pilot.sh`. The old server is not changed.

```bash
cd ~/jannet-section1 && git checkout main && git pull --ff-only && deployment/oracle/migrate-from-aws.sh copy <new-ip>
```

## 7. Settings, release, data (on the new server)

```bash
./jannet-oracle.sh config ~/migrate/aws.env && ./jannet-oracle.sh deploy v0.8.0-pilot && ./jannet-oracle.sh restore-platform ~/migrate/platform.sql.gz && ./jannet-oracle.sh restore-storage ~/migrate/storage.tar.gz && shred -u ~/migrate/* && ./jannet-oracle.sh install-backup-timer && ./jannet-oracle.sh status
```

`config` keeps the old pilot's passwords and keys, makes the new society
secrets, records `JANNET_HOST_PROFILE=small` and asks only for missing values
(Enter keeps the current one). `restore-platform` replaces the empty database
with the old one, and the backend then adds the newer tables (V39, V40).
`status` must show the backend UP and a certificate for `<new-ip>.sslip.io`.

## 8. Switch the app (laptop)

```bash
cd ~/jannet-section1 && deployment/oracle/migrate-from-aws.sh switch-worker <new-ip>
```

Open https://jannet-ai.pages.dev, log in, open a complaint photo and file a
test complaint with a photo (the AI check runs). Then commit
`deployment/cloudflare/worker/wrangler.toml` on a branch and open a PR.

## 9. Shut down the old account (after 2 or 3 good days)

In the old account (Mumbai region): EC2 > Instances > the pilot > **Terminate**.
Then check that nothing else is left: EC2 > Elastic IPs, Volumes and
Snapshots empty; Amplify app deleted; Secrets Manager secrets deleted; S3
buckets emptied and deleted. Billing > Bills must stay at USD 0.00.
Keep the last `~/jannet-ai-backups/*.sql.gz` on the laptop.

## Every day use

| Task | Where | Command |
| --- | --- | --- |
| Health | server | `./jannet-oracle.sh status` |
| New release | laptop, then server | tag `vX.Y.Z-pilot` as in step 2, then `./jannet-oracle.sh deploy vX.Y.Z-pilot` |
| Backup now | server | `./jannet-oracle.sh backup` (nightly at 02:30 India time, kept 14 days) |
| Copy the newest backup to the laptop | laptop | `K=~/.ssh/jannet-server/jannet-server.key; S=ubuntu@<ip>; mkdir -p ~/jannet-ai-backups && f=$(ssh -i $K $S "sudo ls -1t /opt/jannet-ai/backups | grep enc$ | head -1") && ssh -i $K $S "sudo cat /opt/jannet-ai/backups/$f" > ~/jannet-ai-backups/$f && ls -l ~/jannet-ai-backups/$f` (stays encrypted; do it weekly) |
| Your home IP changed (SSH times out) | CloudShell | `./new-server.sh allow-ssh <your-new-ip>` |
| Server was stopped and started (new IP) | server, then laptop | `./jannet-oracle.sh deploy <running tag>` (new certificate), then `migrate-from-aws.sh switch-worker <new-ip>` |

A reboot keeps the IP. Only stop and start changes it. Avoid stopping the
server: an Elastic IP would keep the address but costs credits.

## If the arm64 AI image does not work

Run the server on Intel instead (about USD 22 a month, still inside the Free
plan): in CloudShell terminate the t4g instance, then
`JANNET_INSTANCE_TYPE=t3.small ./new-server.sh create "<public key line>" <your-ip>`
and repeat steps 5 to 8.

## Files

| File | What |
| --- | --- |
| `deployment/aws/new-server.sh` | CloudShell script: key pair, security group, t4g.small, SSH rule, credit check |
| `deployment/oracle/jannet-oracle.sh` | server script (small and large layouts) |
| `deployment/oracle/docker-compose.small-override.yml` | one MySQL, memory limits for 2 GB |
| `deployment/oracle/migrate-from-aws.sh` | laptop script: copy from the old pilot, switch the Worker |
