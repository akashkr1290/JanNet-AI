#!/usr/bin/env bash
# Runs the same checks as CI on a laptop with only Docker installed.
#   scripts/test-local.sh all       - backend, ai and flutter one after the other, with a short result
#   scripts/test-local.sh backend   - MySQL 8 + `mvn -B clean verify` (all JUnit tests, real Flyway migrations)
#   scripts/test-local.sh pub       - refresh flutter/pubspec.lock after a pubspec.yaml change
#   scripts/test-local.sh flutter   - flutter analyze + flutter test
#   scripts/test-local.sh ai        - ai-service pytest
# Throw-away containers and the network are removed at the end; nothing touches the
# running docker compose stack or its database.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NET=jn-test-net

backend() {
  docker network create "$NET" >/dev/null 2>&1 || true
  docker rm -f jn-test-mysql >/dev/null 2>&1 || true
  docker run -d --name jn-test-mysql --network "$NET" -e MYSQL_ROOT_PASSWORD=test-root \
    -e MYSQL_DATABASE=jannet_ai -e MYSQL_USER=jannet_ci -e MYSQL_PASSWORD=test-pass mysql:8.0 >/dev/null
  trap 'docker rm -f jn-test-mysql >/dev/null 2>&1; docker network rm '"$NET"' >/dev/null 2>&1' EXIT
  echo "waiting for MySQL..."
  until docker exec jn-test-mysql mysqladmin ping -h 127.0.0.1 -uroot -ptest-root --silent 2>/dev/null; do sleep 3; done
  # maven cache kept in a named volume so the second run is fast
  docker run --rm --network "$NET" -v "$ROOT":/repo -v jn-m2:/root/.m2 -w /repo/backend \
    -e DB_HOST=jn-test-mysql -e DB_PORT=3306 -e DB_NAME=jannet_ai -e DB_USERNAME=jannet_ci -e DB_PASSWORD=test-pass \
    -e JWT_SECRET=local-test-jwt-secret-0123456789abcdef0123456789 -e AI_SERVICE_ENABLED=false \
    -e NOTIFICATION_ASYNC_ENABLED=false \
    -e SOCIETY_PROVISIONER_USERNAME=root -e SOCIETY_PROVISIONER_PASSWORD=test-root maven:3.9.9-eclipse-temurin-21 mvn -B clean verify 2>&1 | tail -40
}

flutter_sdk() {
  docker build -q -f "$ROOT/docker/Dockerfile.flutter-web" --target sdk -t jn-flutter-sdk "$ROOT" >/dev/null
}

# Runs every part, keeps the full output in ~/check-<part>.txt and decides from it whether the part passed.
all() {
  local ok=1 part good
  for part in backend ai flutter; do
    echo "===== $part (several minutes, no output until it is done)"
    "$0" "$part" > "$HOME/check-$part.txt" 2>&1 || true
    grep -E "Skipped: [0-9]+$|BUILD|passed|failed|analyze:|ERROR" "$HOME/check-$part.txt" | tail -8 || true
    good=0
    case "$part" in
      backend) grep -q "BUILD SUCCESS" "$HOME/check-$part.txt" && good=1 ;;
      ai) grep -qE "[0-9]+ passed" "$HOME/check-$part.txt" && ! grep -qE "[0-9]+ (failed|error)" "$HOME/check-$part.txt" && good=1 ;;
      flutter) grep -q "analyze: 0 errors, 0 warnings" "$HOME/check-$part.txt" && grep -q "All tests passed!" "$HOME/check-$part.txt" && good=1 ;;
    esac
    [ "$good" = 1 ] && echo "$part: OK" || { echo "$part: FAILED, see ~/check-$part.txt"; ok=0; }
  done
  [ "$ok" = 1 ] && echo "ALL CHECKS PASSED" || { echo "NOT PASSED"; return 1; }
}

case "${1:-}" in
  all) all ;;
  backend) backend ;;
  pub)
    flutter_sdk
    docker run --rm -v "$ROOT/flutter":/src -w /src jn-flutter-sdk sh -c 'flutter pub get && git config --global --add safe.directory /src >/dev/null 2>&1; true'
    echo "flutter/pubspec.lock updated - commit it with pubspec.yaml" ;;
  flutter)
    flutter_sdk
    # flutter right-aligns the words, so "warning" starts at the beginning of the line and "info" does not
    # errors / warnings printed in full (infos only counted); then the tests, failures shown with their output
    docker run --rm -v "$ROOT/flutter":/src -w /src jn-flutter-sdk sh -c 'flutter pub get --enforce-lockfile >/dev/null &&
      { flutter analyze --no-fatal-infos > /tmp/analyze.txt 2>&1; echo "analyze: $(grep -cE "^ *error •" /tmp/analyze.txt) errors, $(grep -cE "^ *warning •" /tmp/analyze.txt) warnings, $(grep -cE "^ *info •" /tmp/analyze.txt) infos"; grep -E "^ *(error|warning) •" /tmp/analyze.txt; } ;
      flutter test --reporter expanded > /tmp/test.txt 2>&1; tail -3 /tmp/test.txt; grep -B2 -A25 "\[E\]\|Error:" /tmp/test.txt | head -60' ;;
  ai)
    # pip downloads several hundred MB: a slow connection can break it, so try again (finished layers are kept)
    for try in 1 2 3; do
      docker build -q -f "$ROOT/docker/Dockerfile.ai-service" -t jn-ai "$ROOT" >/dev/null && break
      [ "$try" = 3 ] && { echo "ai image not built, see the error above"; exit 1; }
      echo "download broke off, trying again ($try of 2)"
    done
    docker run --rm -u 0 -e YOLO_CONFIG_DIR=/tmp -v "$ROOT/ai-service/tests":/app/tests:ro \
      -v "$ROOT/ai-service/scripts":/app/scripts:ro jn-ai sh -c 'cd /app && python -m pytest -q -p no:cacheprovider tests 2>&1 | tail -3' ;;
  *) echo "usage: $0 all|backend|pub|flutter|ai"; exit 2 ;;
esac
