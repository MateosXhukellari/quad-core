#!/usr/bin/env bash
# Recreate Keycloak from keycloak/realm-onboarding.json (run after pulling a realm change).
# start-dev keeps no state outside the container, so down + up re-imports the realm from the file.
set -euo pipefail
cd "$(dirname "$0")/.."
docker compose rm -sf keycloak
docker compose up -d keycloak
echo -n "Waiting for Keycloak"
for _ in $(seq 1 90); do
  if curl -sf http://localhost:9001/health/ready >/dev/null; then echo " ready: http://localhost:8081"; exit 0; fi
  echo -n "."; sleep 2
done
echo; echo "Keycloak did not become ready; see: docker compose logs keycloak" >&2
exit 1
