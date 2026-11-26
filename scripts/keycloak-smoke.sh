#!/usr/bin/env bash
# Smoke test of the realm (#24e): fetch a token for every demo user through the CI-only client "onboarding-ci" and
# check the roles / case_id claims. Needs DEMO_PASSWORD in the environment and Keycloak on KEYCLOAK_URL.
#   set -a; . ./.env; set +a; ./scripts/keycloak-smoke.sh
set -euo pipefail
KC="${KEYCLOAK_URL:-http://localhost:8081}"
TOKEN_URL="$KC/realms/onboarding/protocol/openid-connect/token"
: "${DEMO_PASSWORD:?Set DEMO_PASSWORD}"
fail=0
check() { # username expected-role expected-case_id(or -)
  local body
  body=$(curl -s -d grant_type=password -d client_id=onboarding-ci -d scope=openid \
    --data-urlencode "username=$1" --data-urlencode "password=$DEMO_PASSWORD" "$TOKEN_URL")
  if python3 - "$1" "$2" "$3" "$body" <<'PY'
import base64, json, sys
user, role, case, body = sys.argv[1:5]
d = json.loads(body)
if "access_token" not in d:
    print(f"FAIL {user}: no token ({d.get('error_description', d.get('error'))})"); sys.exit(1)
def claims(t):
    p = t.split(".")[1]; return json.loads(base64.urlsafe_b64decode(p + "=" * (-len(p) % 4)))
for name in ("access_token", "id_token"):
    c = claims(d[name])
    roles = c.get("roles") or []
    got_case = c.get("case_id") or "-"
    if role not in roles or got_case != case:
        print(f"FAIL {user} {name}: roles={roles} case_id={got_case}, expected {role} / {case}"); sys.exit(1)
print(f"ok   {user:<12} roles={roles} case_id={got_case}")
PY
  then :; else fail=1; fi
}
check coordinator PMO_COORDINATOR -
check techlead TECH_LEAD -
check linemanager LINE_MANAGER -
check hr HR -
check management MANAGEMENT -
check leo.marin EMPLOYEE ONB-002
check eva.stone EMPLOYEE ONB-005
# a wrong password must be refused
if curl -s -d grant_type=password -d client_id=onboarding-ci --data-urlencode "username=coordinator" \
     --data-urlencode "password=not-the-password" "$TOKEN_URL" | grep -q access_token; then
  echo "FAIL wrong password accepted"; fail=1
else
  echo "ok   wrong password refused"
fi
exit $fail
