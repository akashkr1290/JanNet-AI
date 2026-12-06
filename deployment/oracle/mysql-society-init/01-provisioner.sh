#!/bin/bash
# Runs once, when the society MySQL server starts with an empty data volume
# (docker-entrypoint-initdb.d). Creates the provisioner account the backend
# uses to create society databases and their users (see
# docs/SOCIETY_FOUNDATION.md, "Production provisioner account"). Its rights on
# tables are limited to society databases (jn_soc_*).
set -euo pipefail
: "${SOCIETY_PROVISIONER_USERNAME:?SOCIETY_PROVISIONER_USERNAME is empty}"
: "${SOCIETY_PROVISIONER_PASSWORD:?SOCIETY_PROVISIONER_PASSWORD is empty}"
case "$SOCIETY_PROVISIONER_USERNAME" in
  *[!a-z0-9_]*) echo "SOCIETY_PROVISIONER_USERNAME may only use a-z, 0-9 and _" >&2; exit 1 ;;
esac
escaped_password=${SOCIETY_PROVISIONER_PASSWORD//\'/\'\'}
docker_process_sql --database=mysql <<-EOSQL
	CREATE USER IF NOT EXISTS '${SOCIETY_PROVISIONER_USERNAME}'@'%' IDENTIFIED BY '${escaped_password}';
	GRANT CREATE USER ON *.* TO '${SOCIETY_PROVISIONER_USERNAME}'@'%';
	GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, INDEX, REFERENCES
	  ON \`jn\_soc\_%\`.* TO '${SOCIETY_PROVISIONER_USERNAME}'@'%' WITH GRANT OPTION;
	FLUSH PRIVILEGES;
EOSQL
echo "Society provisioner account ready"
