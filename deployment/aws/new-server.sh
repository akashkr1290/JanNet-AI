#!/usr/bin/env bash
# JanNet AI - create the one small server in a new AWS account (Free plan).
# Run in AWS CloudShell of that account (console, top bar, the ">_" icon),
# region Asia Pacific (Mumbai). CloudShell is already signed in, so no access
# keys are made or stored anywhere.
#
#   new-server.sh create "<ssh public key line>" <your-ip>
#       key pair "jannet-server" (your laptop's public key), security group
#       "jannet-server" (SSH only from <your-ip>, 80/443 from anywhere), and one
#       t4g.small (2 vCPU, 2 GB, arm64) with Ubuntu 24.04, a 20 GB encrypted
#       gp3 disk and "standard" CPU credits (never billed for CPU bursts).
#   new-server.sh ip                    the server's public IPv4 now
#   new-server.sh allow-ssh <your-ip>   SSH from your new home IP (old rule removed)
#   new-server.sh cost                  what this account is running that uses credits
#
# Credits used: about USD 14 a month (t4g.small about 8, public IPv4 about 3.7,
# disk about 2), so the Free plan's USD 100 lasts about 7 months.
# No Elastic IP, load balancer, NAT gateway, RDS, S3 or CloudWatch.
# See docs/AWS_JANNET_ACCOUNT.md.

set -euo pipefail
export AWS_DEFAULT_REGION="${AWS_REGION:-ap-south-1}"
NAME=jannet-server
TYPE="${JANNET_INSTANCE_TYPE:-t4g.small}"
DISK_GB="${JANNET_DISK_GB:-20}"

die() { echo "ERROR: $*" >&2; exit 1; }
say() { echo "==> $*"; }

check_ip() {
  echo "$1" | grep -qE '^[0-9]{1,3}(\.[0-9]{1,3}){3}$' || die "'$1' is not an IPv4 address (on the laptop: curl -s https://checkip.amazonaws.com)"
}

instance_id() {
  aws ec2 describe-instances \
    --filters "Name=tag:Name,Values=$NAME" "Name=instance-state-name,Values=pending,running,stopping,stopped" \
    --query 'Reservations[].Instances[].InstanceId' --output text
}

sg_id() {
  aws ec2 describe-security-groups --filters "Name=group-name,Values=$NAME" \
    --query 'SecurityGroups[0].GroupId' --output text 2> /dev/null | grep -v None || true
}

cmd_create() {
  local pubkey="${1:-}" myip="${2:-}"
  [ -n "$pubkey" ] && [ -n "$myip" ] || die 'usage: new-server.sh create "<ssh public key line>" <your-ip>'
  case "$pubkey" in ssh-ed25519\ *|ssh-rsa\ *) ;; *) die "the first argument must be a public key line (ssh-ed25519 ...)" ;; esac
  check_ip "$myip"
  [ -z "$(instance_id)" ] || die "a $NAME instance already exists: $(instance_id)"

  say "Account $(aws sts get-caller-identity --query Account --output text), region $AWS_DEFAULT_REGION"

  say "Key pair $NAME"
  if ! aws ec2 describe-key-pairs --key-names "$NAME" > /dev/null 2>&1; then
    local f
    f=$(mktemp)
    printf '%s\n' "$pubkey" > "$f"
    aws ec2 import-key-pair --key-name "$NAME" --public-key-material "fileb://$f" > /dev/null
    rm -f "$f"
  fi

  say "Network (default VPC)"
  local vpc
  vpc=$(aws ec2 describe-vpcs --filters Name=isDefault,Values=true --query 'Vpcs[0].VpcId' --output text)
  if [ "$vpc" = None ] || [ -z "$vpc" ]; then
    vpc=$(aws ec2 create-default-vpc --query 'Vpc.VpcId' --output text)
  fi

  say "Security group $NAME"
  local sg
  sg=$(sg_id)
  if [ -z "$sg" ]; then
    sg=$(aws ec2 create-security-group --group-name "$NAME" --vpc-id "$vpc" \
      --description "JanNet AI server: SSH from the admin IP, HTTP/HTTPS for the API" --query GroupId --output text)
    aws ec2 authorize-security-group-ingress --group-id "$sg" --ip-permissions \
      "IpProtocol=tcp,FromPort=22,ToPort=22,IpRanges=[{CidrIp=$myip/32,Description=admin-ssh}]" \
      "IpProtocol=tcp,FromPort=80,ToPort=80,IpRanges=[{CidrIp=0.0.0.0/0,Description=acme-and-redirect}]" \
      "IpProtocol=tcp,FromPort=443,ToPort=443,IpRanges=[{CidrIp=0.0.0.0/0,Description=api-https}]" > /dev/null
  fi

  say "Ubuntu 24.04 image for arm64"
  local arch=arm64 ami
  case "$TYPE" in t4g.*|m6g.*|m7g.*|c7g.*) ;; *) arch=amd64 ;; esac
  ami=$(aws ssm get-parameter --name "/aws/service/canonical/ubuntu/server/24.04/stable/current/$arch/hvm/ebs-gp3/ami-id" \
    --query Parameter.Value --output text)
  [ -n "$ami" ] || die "Ubuntu image not found"

  say "Instance $TYPE ($ami), $DISK_GB GB disk"
  local id
  id=$(aws ec2 run-instances --image-id "$ami" --instance-type "$TYPE" --key-name "$NAME" \
    --security-group-ids "$sg" \
    --block-device-mappings "DeviceName=/dev/sda1,Ebs={VolumeSize=$DISK_GB,VolumeType=gp3,Encrypted=true,DeleteOnTermination=true}" \
    --credit-specification CpuCredits=standard \
    --metadata-options "HttpTokens=required,HttpEndpoint=enabled" \
    --tag-specifications "ResourceType=instance,Tags=[{Key=Name,Value=$NAME},{Key=Project,Value=jannet-ai}]" \
                         "ResourceType=volume,Tags=[{Key=Name,Value=$NAME},{Key=Project,Value=jannet-ai}]" \
    --query 'Instances[0].InstanceId' --output text)
  say "Waiting for $id to run"
  aws ec2 wait instance-running --instance-ids "$id"
  local ip
  ip=$(cmd_ip)
  say "Server ready: $id, public IP $ip"
  echo
  echo "On the laptop:  ssh -i ~/.ssh/jannet-server/jannet-server.key ubuntu@$ip"
  echo "The IP changes only if the server is stopped and started (a reboot keeps it)."
}

cmd_ip() {
  local id
  id=$(instance_id)
  [ -n "$id" ] || die "no $NAME instance"
  aws ec2 describe-instances --instance-ids "$id" --query 'Reservations[0].Instances[0].PublicIpAddress' --output text
}

cmd_allow_ssh() {
  local myip="${1:-}" sg
  check_ip "$myip"
  sg=$(sg_id)
  [ -n "$sg" ] || die "security group $NAME not found"
  local old
  old=$(aws ec2 describe-security-groups --group-ids "$sg" \
    --query 'SecurityGroups[0].IpPermissions[?FromPort==`22`].IpRanges[].CidrIp' --output text)
  for cidr in $old; do
    aws ec2 revoke-security-group-ingress --group-id "$sg" --protocol tcp --port 22 --cidr "$cidr" > /dev/null
  done
  aws ec2 authorize-security-group-ingress --group-id "$sg" --ip-permissions \
    "IpProtocol=tcp,FromPort=22,ToPort=22,IpRanges=[{CidrIp=$myip/32,Description=admin-ssh}]" > /dev/null
  say "SSH now allowed only from $myip"
}

cmd_cost() {
  say "Instances"
  aws ec2 describe-instances --query 'Reservations[].Instances[].[InstanceId,InstanceType,State.Name,PublicIpAddress]' --output table
  say "Disks"
  aws ec2 describe-volumes --query 'Volumes[].[VolumeId,Size,VolumeType,State]' --output table
  say "Elastic IPs (should be none: an Elastic IP costs credits even when unused)"
  aws ec2 describe-addresses --query 'Addresses[].[PublicIp,InstanceId]' --output table
  say "Snapshots owned by this account (each one costs credits)"
  aws ec2 describe-snapshots --owner-ids self --query 'Snapshots[].[SnapshotId,VolumeSize,StartTime]' --output table
}

case "${1:-}" in
  create) cmd_create "${2:-}" "${3:-}" ;;
  ip) cmd_ip ;;
  allow-ssh) cmd_allow_ssh "${2:-}" ;;
  cost) cmd_cost ;;
  *) sed -n '2,20p' "$0"; exit 1 ;;
esac
