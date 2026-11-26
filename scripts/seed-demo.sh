#!/usr/bin/env bash
# Seed realistic stakeholder activity for the demo (fictional data only): every role does what it would do in a normal
# week, through the real API (audit log, evidence, live events all real). Safe to re-run: each step is skipped when it
# is already in the database. With APP_DATA_INCLUDE_MOCK=true it also seeds the extra cases ONB-011..ONB-020.
#   set -a; . ./.env; set +a; ./scripts/seed-demo.sh            # app on http://localhost:8080 (Keycloak or local login)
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
ALL_INPUTS=$(api coordinator GET "/api/inputs?open=false")
CASES=$(api coordinator GET /api/cases)
has_input() { python3 -c 'import json,sys; sys.exit(0 if any(i["caseId"]==sys.argv[1] and i["type"]==sys.argv[2] for i in json.loads(sys.argv[3])) else 1)' "$1" "$2" "$ALL_INPUTS"; }
has_case_input() { api coordinator GET "/api/cases/$1/inputs" | python3 -c 'import json,sys; sys.exit(0 if any(i["kind"]==sys.argv[1] for i in json.load(sys.stdin)) else 1)' "$2"; }
has_decision() { api coordinator GET "/api/cases/$1/decisions" | python3 -c 'import json,sys; sys.exit(0 if json.load(sys.stdin).get("official") else 1)'; }
has_case() { python3 -c 'import json,sys; sys.exit(0 if any(c["caseId"]==sys.argv[1] for c in json.loads(sys.argv[2])) else 1)' "$1" "$CASES"; }
input() { # user case type payload-json note who-text
  if has_input "$2" "$3"; then say "$1" "already done: $6"; return; fi
  api "$1" POST "/api/cases/$2/inputs" "$(python3 -c 'import json,sys; print(json.dumps({"type":sys.argv[1],"payload":json.loads(sys.argv[2]),"note":sys.argv[3] or None}))' "$3" "$4" "$5")" >/dev/null
  say "$1" "$6"
}
validate() { # case level note who-text
  if has_case_input "$1" TECH_VALIDATION; then say techlead "already done: $4"; return; fi
  api techlead POST "/api/cases/$1/technical-validations" "$(python3 -c 'import json,sys; print(json.dumps({"level":sys.argv[1],"note":sys.argv[2]}))' "$2" "$3")" >/dev/null
  say techlead "$4"
}
blocker_note() { # case text who-text
  if has_case_input "$1" BLOCKER_NOTE; then say linemanager "already done: $3"; return; fi
  api linemanager POST "/api/cases/$1/notes" "$(python3 -c 'import json,sys; print(json.dumps({"text":sys.argv[1]}))' "$2")" >/dev/null
  say linemanager "$3"
}
decide() { # case type override-level-or-empty reason who-text
  if has_decision "$1"; then say coordinator "already done: $5"; return; fi
  api coordinator POST "/api/cases/$1/decisions" "$(python3 -c 'import json,sys; print(json.dumps({"type":sys.argv[1],"overrideLevel":sys.argv[2] or None,"reason":sys.argv[3]}))' "$2" "$3" "$4")" >/dev/null
  say coordinator "$5"
}
ack() { # case type who-text
  local id; id=$(api coordinator GET "/api/inputs?open=true" | python3 -c 'import json,sys; m=[i["id"] for i in json.load(sys.stdin) if i["caseId"]==sys.argv[1] and i["type"]==sys.argv[2]]; print(m[0] if m else "")' "$1" "$2")
  if [[ -z "$id" ]]; then say coordinator "already done: $3"; return; fi
  api coordinator POST "/api/inputs/$id/ack" >/dev/null; say coordinator "$3"
}

echo "Seeding a realistic week of stakeholder activity on $APP"
# HR: is onboarding started correctly? (checklist C01-C03)
input hr ONB-004 START_CONFIRMED '{"startDate":"2026-10-01","movement":"Reallocation"}' "Reallocation from Vega confirmed in the HR system; start 1 Oct." "confirmed Aron Bell's start and movement (ONB-004)"
input hr ONB-009 INFO_MISSING '{"field":"project"}' "No project on Lina West's transfer form; Technical Manager asked on 8 Oct, no answer yet." "flagged Lina West's missing project (ONB-009)"
input hr ONB-003 INFO_MISSING '{"field":"project"}' "Nora Venn started 28 Sep without a project assignment." "flagged Nora Venn's missing project (ONB-003)"

# Employees: self-reports (lowest authority) and questions
input leo.marin ONB-002 ACCESS_CONFIRMED '{"system":"Nova VPN"}' "Logged in from home on 14 Oct, VPN works." "confirmed Nova VPN works (self-report)"
input leo.marin ONB-002 QUESTION '{"text":"Who is my KT owner for Nimbus, and when do the sessions start?"}' "" "asked who his KT owner is"
input eva.stone ONB-005 QUESTION '{"text":"When is my final readiness review with Luca?"}' "" "asked when her final review is"

# Line Manager (Sara Neri, Leo's manager): practical blockers
input linemanager ONB-002 ROLE_CONFIRMED '{"project":"Nimbus","role":"Service Desk Analyst"}' "Confirmed with the Nimbus project lead." "confirmed Leo's project and role"
blocker_note ONB-002 "Helix Service Desk request escalated to the Access Support lead; promised by 16 Oct." "added a blocker note on Leo's Helix account"

# Technical Lead: KT plan and a validation (not Eva: she is validated live in the demo)
input techlead ONB-001 KT_PLAN '{"topics":["Aurora release process","Incident triage runbook","Customer data model"]}' "Three KT sessions booked for 15-22 Oct." "defined Mila Rowan's KT plan (ONB-001)"
validate ONB-010 PARTIALLY_READY "Handles standard Vega changes alone; still needs review on production releases." "validated Owen Hart as Partially Ready (ONB-010)"

# PMO Coordinator: a couple of decisions and one acknowledged input, so the screens show a realistic mix
decide ONB-006 ACCEPT "" "Pre-onboarding on plan; nothing blocking." "accepted Noah Lane's suggested level (ONB-006)"
decide ONB-003 REQUEST_INFO "" "Cannot assess Nora without a project assignment; asked the Technical Manager." "requested more info on Nora Venn (ONB-003)"
ack ONB-004 START_CONFIRMED "acknowledged HR's start confirmation for Aron Bell"

if has_case ONB-011; then
  echo "Extra fictional cases are on (APP_DATA_INCLUDE_MOCK=true): seeding ONB-011..ONB-020"
  input hr ONB-015 START_CONFIRMED '{"startDate":"2026-10-19","movement":"New Hire"}' "Contract signed, laptop ordered for 19 Oct." "confirmed Elin Shaw's start (ONB-015)"
  input hr ONB-015 INFO_MISSING '{"field":"project"}' "Elin Shaw starts 19 Oct and still has no project." "flagged Elin Shaw's missing project (ONB-015)"
  input hr ONB-014 INFO_MISSING '{"field":"manager"}' "Dev Arun's reallocation form names no Line Manager." "flagged Dev Arun's missing Line Manager (ONB-014)"
  input hr ONB-020 START_CONFIRMED '{"startDate":"2026-10-26","movement":"New Hire"}' "Offer accepted; start 26 Oct." "confirmed Jae Moon's start (ONB-020)"
  validate ONB-016 READY_WITH_SUPPORT "Runs Ember support tickets alone; complex releases still paired." "validated Finn Rao as Ready with Support (ONB-016)"
  validate ONB-019 PARTIALLY_READY "Comfortable with Halo routine work; not yet on incident duty." "validated Ines Vale as Partially Ready (ONB-019)"
  input techlead ONB-018 KT_PLAN '{"topics":["Juniper architecture walkthrough","Deployment pipeline","On-call basics"]}' "Shadowing sessions with Ivy Cross twice a week." "defined Hugo Lee's KT plan (ONB-018)"
  decide ONB-020 ACCEPT "" "Pre-onboarding on plan; start confirmed by HR." "accepted Jae Moon's suggested level (ONB-020)"
  decide ONB-013 OVERRIDE SHADOWING "Tracker says On Track, but there is no execution evidence yet; keep at Shadowing until the Technical Lead observes her." "overrode Cara Lind to Shadowing (ONB-013)"
  decide ONB-012 REQUEST_INFO "" "Blocked with no owner or date for the blocker; asked Clara Dunn." "requested more info on Ben Ortiz (ONB-012)"
fi

echo "Done. Log in as coordinator: Today shows open inbox items, recent changes and a mix of decided and open cases."
