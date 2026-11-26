#!/usr/bin/env bash
# Seed realistic stakeholder activity for the demo (fictional data only): every role does what it would do in a normal
# week, through the real API (audit log, evidence, live events all real). Run once against a fresh database:
#   set -a; . ./.env; set +a; ./scripts/seed-demo.sh            # app on http://localhost:8080, Keycloak login
#   FORCE=1 ./scripts/seed-demo.sh                               # seed again even if inputs already exist
# Eva Stone's technical validation is left out on purpose: that is the live demo moment (#72).
set -euo pipefail
APP="${APP_URL:-http://localhost:8080}"
: "${DEMO_PASSWORD:?Set DEMO_PASSWORD (it is in .env)}"
JAR_DIR="$(mktemp -d)"; trap 'rm -rf "$JAR_DIR"' EXIT

login() { # username -> cookie jar with a logged-in session (Keycloak or local form login)
  local u=$1 jar="$JAR_DIR/$1"
  local auth; auth=$(curl -s -b "$jar" -c "$jar" -o /dev/null -w '%{redirect_url}' "$APP/oauth2/authorization/keycloak")
  if [[ -n "$auth" ]]; then
    local action; action=$(curl -s -b "$jar" -c "$jar" "$auth" | grep -oE 'action="[^"]+"' | head -1 | sed 's/action="//;s/"$//;s/&amp;/\&/g')
    local cb; cb=$(curl -s -b "$jar" -c "$jar" -o /dev/null -w '%{redirect_url}' \
      --data-urlencode "username=$u" --data-urlencode "password=$DEMO_PASSWORD" "$action")
    curl -s -b "$jar" -c "$jar" -o /dev/null "$cb"
  else # APP_AUTH_MODE=local: Spring form login
    curl -s -b "$jar" -c "$jar" -o /dev/null "$APP/login"
    local t; t=$(awk '$6=="XSRF-TOKEN"{print $7}' "$jar")
    curl -s -b "$jar" -c "$jar" -o /dev/null -H "X-XSRF-TOKEN: $t" \
      --data-urlencode "username=$u" --data-urlencode "password=$DEMO_PASSWORD" "$APP/login"
  fi
  [[ $(curl -s -b "$jar" -o /dev/null -w '%{http_code}' "$APP/api/me") == 200 ]] || { echo "login failed for $u" >&2; exit 1; }
  curl -s -b "$jar" -c "$jar" -o /dev/null "$APP/api/csrf" # writes the XSRF-TOKEN cookie
}

api() { # username METHOD path [json] -> prints the response body; fails on HTTP >= 400
  local jar="$JAR_DIR/$1" t; t=$(awk '$6=="XSRF-TOKEN"{print $7}' "$jar")
  local out code
  out=$(curl -s -b "$jar" -c "$jar" -X "$2" -H "X-XSRF-TOKEN: $t" -H 'Content-Type: application/json' \
    ${4:+--data "$4"} -w '\n%{http_code}' "$APP$3")
  code=${out##*$'\n'}; out=${out%$'\n'*}
  if (( code >= 400 )); then echo "FAILED $1 $2 $3 -> $code $out" >&2; exit 1; fi
  printf '%s' "$out"
}
say() { printf '  %-12s %s\n' "$1" "$2"; }

for u in coordinator techlead linemanager hr leo.marin eva.stone; do login "$u"; done
existing=$(api coordinator GET "/api/inputs?open=false" | python3 -c 'import json,sys; print(len(json.load(sys.stdin)))')
if (( existing > 0 )) && [[ "${FORCE:-}" != 1 ]]; then
  echo "There are already $existing stakeholder inputs; not seeding twice (FORCE=1 to override)."; exit 0
fi

echo "Seeding a realistic week of stakeholder activity on $APP"
# HR: is onboarding started correctly? (checklist C01-C03)
hr_start=$(api hr POST /api/cases/ONB-004/inputs '{"type":"START_CONFIRMED","payload":{"startDate":"2026-10-01","movement":"Reallocation"},"note":"Reallocation from Vega confirmed in the HR system; start 1 Oct."}' \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
say hr "confirmed Aron Bell's start and movement (ONB-004)"
api hr POST /api/cases/ONB-009/inputs '{"type":"INFO_MISSING","payload":{"field":"project"},"note":"No project on Lina West'"'"'s transfer form; Technical Manager asked on 8 Oct, no answer yet."}' >/dev/null
say hr "flagged Lina West's missing project (ONB-009)"
api hr POST /api/cases/ONB-003/inputs '{"type":"INFO_MISSING","payload":{"field":"project"},"note":"Nora Venn started 28 Sep without a project assignment."}' >/dev/null
say hr "flagged Nora Venn's missing project (ONB-003)"

# Employees: self-reports (lowest authority) and questions
api leo.marin POST /api/cases/ONB-002/inputs '{"type":"ACCESS_CONFIRMED","payload":{"system":"Nova VPN"},"note":"Logged in from home on 14 Oct, VPN works."}' >/dev/null
say leo.marin "confirmed Nova VPN works (self-report)"
api leo.marin POST /api/cases/ONB-002/inputs '{"type":"QUESTION","payload":{"text":"Who is my KT owner for Nimbus, and when do the sessions start?"},"note":null}' >/dev/null
say leo.marin "asked who his KT owner is"
api eva.stone POST /api/cases/ONB-005/inputs '{"type":"QUESTION","payload":{"text":"When is my final readiness review with Luca?"},"note":null}' >/dev/null
say eva.stone "asked when her final review is"

# Line Manager (Sara Neri, Leo's manager): practical blockers
api linemanager POST /api/cases/ONB-002/inputs '{"type":"ROLE_CONFIRMED","payload":{"project":"Nimbus","role":"Service Desk Analyst"},"note":"Confirmed with the Nimbus project lead."}' >/dev/null
say linemanager "confirmed Leo's project and role"
api linemanager POST /api/cases/ONB-002/notes '{"text":"Helix Service Desk request escalated to the Access Support lead; promised by 16 Oct."}' >/dev/null
say linemanager "added a blocker note on Leo's Helix account"

# Technical Lead: KT plan and a validation (not Eva: she is validated live in the demo)
api techlead POST /api/cases/ONB-001/inputs '{"type":"KT_PLAN","payload":{"topics":["Aurora release process","Incident triage runbook","Customer data model"]},"note":"Three KT sessions booked for 15-22 Oct."}' >/dev/null
say techlead "defined Mila Rowan's KT plan (ONB-001)"
api techlead POST /api/cases/ONB-010/technical-validations '{"level":"PARTIALLY_READY","note":"Handles standard Vega changes alone; still needs review on production releases."}' >/dev/null
say techlead "validated Owen Hart as Partially Ready (ONB-010)"

# PMO Coordinator: a couple of decisions and one acknowledged input, so the screens show a realistic mix
api coordinator POST /api/cases/ONB-006/decisions '{"type":"ACCEPT","reason":"Pre-onboarding on plan; nothing blocking."}' >/dev/null
say coordinator "accepted Noah Lane's suggested level (ONB-006)"
api coordinator POST /api/cases/ONB-003/decisions '{"type":"REQUEST_INFO","reason":"Cannot assess Nora without a project assignment; asked the Technical Manager."}' >/dev/null
say coordinator "requested more info on Nora Venn (ONB-003)"
api coordinator POST "/api/inputs/$hr_start/ack" >/dev/null
say coordinator "acknowledged HR's start confirmation"

echo "Done. Log in as coordinator: Today now has inbox items, changes and a mix of decided and open cases."
