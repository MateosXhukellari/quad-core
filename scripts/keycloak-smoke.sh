#!/usr/bin/env bash
# Smoke test of the realm (#24e): fetch a token for every demo user through the CI-only client "onboarding-ci" and
# check the roles / case_id claims. Needs DEMO_PASSWORD in the environment and Keycloak on KEYCLOAK_URL.
#   set -a; . ./.env; set +a; ./scripts/keycloak-smoke.sh
set -euo pipefail
KC="${KEYCLOAK_URL:-http://localhost:8081}"
TOKEN_URL="$KC/realms/onboarding/protocol/openid-connect/token"
: "${DEMO_PASSWORD:?Set DEMO_PASSWORD}"
fail=0
check() { # username expected-role expected-case_id(or -) expected-display_name expected-manager_name(or -)
  local body
  body=$(curl -s -d grant_type=password -d client_id=onboarding-ci -d scope=openid \
    --data-urlencode "username=$1" --data-urlencode "password=$DEMO_PASSWORD" "$TOKEN_URL")
  if python3 - "$1" "$2" "$3" "$4" "$5" "$body" <<'PY'
import base64, json, sys
user, role, case, display, manager, body = sys.argv[1:7]
d = json.loads(body)
if "access_token" not in d:
    print(f"FAIL {user}: no token ({d.get('error_description', d.get('error'))})"); sys.exit(1)
def claims(t):
    p = t.split(".")[1]; return json.loads(base64.urlsafe_b64decode(p + "=" * (-len(p) % 4)))
for name in ("access_token", "id_token"):
    c = claims(d[name])
    roles = c.get("roles") or []
    got_case = c.get("case_id") or "-"
    got_manager = c.get("manager_name") or "-"
    if role not in roles or got_case != case or c.get("display_name") != display or got_manager != manager:
        print(f"FAIL {user} {name}: roles={roles} case_id={got_case} display_name={c.get('display_name')} "
              f"manager_name={got_manager}, expected {role} / {case} / {display} / {manager}"); sys.exit(1)
print(f"ok   {user:<12} roles={roles} case_id={got_case} display_name={c.get('display_name')} manager_name={got_manager}")
PY
  then :; else fail=1; fi
}
check coordinator PMO_COORDINATOR - "PMO Coordinator" -
check techlead TECHNICAL_LEAD - "Technical Lead" -
check techlead TECH_LEAD - "Technical Lead" -
check linemanager LINE_MANAGER - "Sara Neri" "Sara Neri"
check hr HR - "HR Partner" -
check management MANAGEMENT - "Management Viewer" -
check leo.marin EMPLOYEE ONB-002 "Leo Marin" -
check eva.stone EMPLOYEE ONB-005 "Eva Stone" -
# a wrong password must be refused
if curl -s -d grant_type=password -d client_id=onboarding-ci --data-urlencode "username=coordinator" \
     --data-urlencode "password=not-the-password" "$TOKEN_URL" | grep -q access_token; then
  echo "FAIL wrong password accepted"; fail=1
else
  echo "ok   wrong password refused"
fi
# #93: the login page is served with the "quadcore" theme
AUTH="$KC/realms/onboarding/protocol/openid-connect/auth?client_id=onboarding-web&response_type=code&scope=openid"
AUTH="$AUTH&redirect_uri=http%3A%2F%2Flocalhost%3A4200%2F&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256"
page=$(curl -s "$AUTH")
if printf '%s' "$page" | grep -q 'quadcore.css' && printf '%s' "$page" | grep -q 'Sign in to Onboarding Readiness Copilot'; then
  echo "ok   login page uses the quadcore theme"
else
  echo "FAIL login page is not themed"; fail=1
fi
exit $fail
