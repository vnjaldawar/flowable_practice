#!/usr/bin/env bash
# End-to-end smoke test against the running docker compose stack. Requires curl and jq.
set -euo pipefail
APP=${APP:-http://localhost:8081}
UI=${UI:-http://localhost:8080/flowable-ui}
PASS=0

post() { curl -sf -X POST -H 'Content-Type: application/json' "$APP$1" -d "${2:-{\}}"; }
put()  { curl -sf -X PUT  -H 'Content-Type: application/json' "$APP$1" -d "$2"; }
get()  { curl -sf "$APP$1"; }
ok()   { PASS=$((PASS + 1)); echo "  ok - $1"; }
fail() { echo "  FAIL - $1"; exit 1; }
check() { [ "$2" == "$3" ] && ok "$1 ($2)" || fail "$1: expected '$3', got '$2'"; }
wait_for() { # wait_for <description> <command producing "true">
  for _ in $(seq 1 60); do [ "$(eval "$2" 2>/dev/null)" == "true" ] && { ok "$1"; return; }; sleep 1; done; fail "$1 (timeout)"
}
task_of() { get "/api/tasks?$1" | jq -r ".[] | select(.taskDefinitionKey==\"$2\") | .id" | head -1; }
wait_task() { # prints the id of the first task with the given definition key, waiting for async continuations
  for _ in $(seq 1 60); do id=$(task_of "$1" "$2"); [ -n "$id" ] && { echo "$id"; return; }; sleep 1; done
  echo "  FAIL - no task $2 for $1" >&2; exit 1
}
complete() { post "/api/tasks/$1/complete" "$2" >/dev/null; }

echo "== Loan application (BPMN + HTTP task + Groovy + DMN + forms)"
LOW=$(post /api/processes/loans '{"applicantName":"Alice","loanAmount":20000,"monthlyIncome":5000,"requestedBy":"john"}' | jq -r .id)
wait_for "low-risk loan auto-approved" "get /api/processes/$LOW | jq '.ended and .variables.riskLevel==\"LOW\" and .variables.decision==\"Approve\"'"
MED=$(post /api/processes/loans '{"applicantName":"Average Joe","loanAmount":80000,"requestedBy":"john"}' | jq -r .id)
wait_for "medium-risk loan waits for underwriter" "[ -n \"\$(task_of processInstanceId=$MED underwriterReview)\" ] && echo true"
T=$(wait_task "processInstanceId=$MED" underwriterReview)
check "underwriter form key" "$(get /api/tasks/$T/form | jq -r .key)" underwriterReviewForm
post "/api/tasks/$T/complete-form" '{"userId":"sam","variables":{"decision":"Approve","reviewComment":"fine"}}' >/dev/null
wait_for "medium-risk loan approved by underwriter" "get /api/processes/$MED | jq .ended"
HIGH=$(post /api/processes/loans '{"applicantName":"Risky Rick","loanAmount":300000,"requestedBy":"john"}' | jq -r .id)
wait_for "high-risk loan reaches senior review after parallel checks" "[ -n \"\$(task_of processInstanceId=$HIGH seniorReview)\" ] && echo true"
complete "$(wait_task processInstanceId=$HIGH seniorReview)" '{"userId":"mary","variables":{"decision":"Reject"}}'
wait_for "high-risk loan rejected" "get /api/processes/$HIGH | jq .ended"
BAD=$(post /api/processes/loans '{"applicantName":"Bob","loanAmount":0,"requestedBy":"john"}' | jq -r .id)
wait_for "invalid loan caught by error boundary" "get /api/processes/$BAD/history | jq 'any(.[]; .activityId==\"endInvalid\")'"
check "diagram PNG" "$(curl -s -o /dev/null -w '%{http_code} %{content_type}' $APP/api/processes/$MED/diagram)" "200 image/png"

echo "== Leave request (user tasks, timer escalation, message event sub process)"
L1=$(post /api/processes/leaves '{"employee":"john","startDate":"2027-01-04","endDate":"2027-01-08","reason":"Holiday"}' | jq -r .id)
T=$(wait_task "processInstanceId=$L1" managerApproval)
post "/api/tasks/$T/claim?userId=mary" >/dev/null
complete "$T" '{"userId":"mary","variables":{"decision":"Reject"}}'
T=$(wait_task "processInstanceId=$L1" adjustRequest)
complete "$T" '{"userId":"john","variables":{"resubmit":"Yes","endDate":"2027-01-05"}}'
complete "$(wait_task processInstanceId=$L1 managerApproval)" '{"userId":"mary","variables":{"decision":"Approve"}}'
wait_for "leave rejected, resubmitted and approved" "get /api/processes/$L1 | jq .ended"
L2=$(post /api/processes/leaves '{"employee":"john","startDate":"2027-02-01","endDate":"2027-02-02"}' | jq -r .id)
wait_for "escalation timer scheduled" "get /api/jobs/timers | jq 'any(.[]; .processInstanceId==\"$L2\")'"
TIMER=$(get /api/jobs/timers | jq -r ".[] | select(.processInstanceId==\"$L2\") | .id")
post "/api/jobs/timers/$TIMER/fire" >/dev/null
wait_for "escalation timer created HR task" "[ -n \"\$(get '/api/tasks?candidateGroup=hr&processInstanceId=$L2' | jq -r '.[0].id // empty')\" ] && echo true"
post "/api/processes/leaves/$L2/cancel" >/dev/null
wait_for "cancel message ended the leave request" "get /api/processes/$L2 | jq .ended"

echo "== Order fulfillment (multi-instance, event gateway, inclusive gateway, call activity, signal, compensation)"
SIGNALS_BEFORE=$(curl -sf "$APP/process-api/history/historic-process-instances?processDefinitionKey=orderShippedNotification" | jq .total)
O1=$(post /api/processes/orders '{"orderId":"ORD-E2E-1","customer":"Alice","items":["book","pen","mug"],"express":true,"giftWrap":true}' | jq -r .id)
wait_for "order waiting for payment (event-based gateway)" "get /api/processes/$O1 | jq '.activeActivities | index(\"paymentReceivedEvent\") != null'"
post "/api/processes/orders/$O1/payment" >/dev/null
wait_for "gift wrap task" "[ -n \"\$(task_of processInstanceId=$O1 giftWrap)\" ] && echo true"
complete "$(wait_task processInstanceId=$O1 giftWrap)" '{"userId":"will"}'
wait_for "shipment waiting for pickup" "post /api/processes/orders/ORD-E2E-1/pickup >/dev/null && echo true"
wait_for "order completed with tracking number" "get /api/processes/$O1 | jq '.ended and .variables.trackingNumber==\"TRK-ORD-E2E-1\"'"
wait_for "orderShipped signal started notification process" "[ \$(curl -sf '$APP/process-api/history/historic-process-instances?processDefinitionKey=orderShippedNotification' | jq .total) -gt $SIGNALS_BEFORE ] && echo true"
O2=$(post /api/processes/orders '{"orderId":"ORD-E2E-2","items":["lamp"]}' | jq -r .id)
wait_for "payment timer scheduled" "get /api/jobs/timers | jq 'any(.[]; .processInstanceId==\"$O2\")'"
post "/api/jobs/timers/$(get /api/jobs/timers | jq -r ".[] | select(.processInstanceId==\"$O2\") | .id")/fire" >/dev/null
wait_for "payment timeout compensated inventory" "get /api/processes/$O2 | jq '.ended and .variables.inventoryReleased==true'"
O3=$(post /api/processes/orders '{"orderId":"ORD-E2E-3","items":["tv"],"failQualityCheck":true}' | jq -r .id)
wait_for "waiting for payment" "get /api/processes/$O3 | jq '.activeActivities | index(\"paymentReceivedEvent\") != null'"
post "/api/processes/orders/$O3/payment" >/dev/null
wait_for "packaging error boundary created repackage task" "[ -n \"\$(task_of processInstanceId=$O3 repackage)\" ] && echo true"
complete "$(wait_task processInstanceId=$O3 repackage)" '{"userId":"will"}'
wait_for "repackaged order shipped" "post /api/processes/orders/ORD-E2E-3/pickup >/dev/null && echo true"

echo "== Async job retries and dead-letter jobs (takes ~30s: R3/PT10S)"
O4=$(post /api/processes/orders '{"orderId":"ORD-E2E-4","items":["sofa"],"simulateCarrierOutage":true}' | jq -r .id)
wait_for "waiting for payment" "get /api/processes/$O4 | jq '.activeActivities | index(\"paymentReceivedEvent\") != null'"
post "/api/processes/orders/$O4/payment" >/dev/null
for _ in $(seq 1 90); do DL=$(get /api/jobs/dead-letter | jq -r '.[] | select(.elementId=="bookCarrier") | .id' | head -1); [ -n "$DL" ] && break; sleep 1; done
[ -n "$DL" ] && ok "carrier job moved to dead-letter after retries" || fail "no dead-letter job"
get "/api/jobs/dead-letter/$DL/stacktrace" | grep -q "Carrier API unavailable" && ok "dead-letter stack trace"
SHIP=$(get /api/jobs/dead-letter | jq -r ".[] | select(.id==\"$DL\") | .processInstanceId")
put "/api/processes/$SHIP/variables" '{"simulateCarrierOutage":false}' >/dev/null
post "/api/jobs/dead-letter/$DL/retry?retries=1" >/dev/null
wait_for "retried job succeeded" "post /api/processes/orders/ORD-E2E-4/pickup >/dev/null && echo true"
wait_for "order ORD-E2E-4 completed" "get /api/processes/$O4 | jq .ended"

echo "== Message start, Event Registry start, signal API, DMN"
C=$(post /api/processes/customers '{"customerName":"Acme"}' | jq -r .id)
check "message start event" "$(get /api/processes/$C | jq -r .definitionKey)" customerOnboarding
BEFORE=$(curl -sf "$APP/process-api/runtime/process-instances?processDefinitionKey=customerRegisteredEvent" | jq .total)
post /api/events/customers '{"customerName":"Globex","segment":"Enterprise"}' >/dev/null
wait_for "event registry started process" "[ \$(curl -sf '$APP/process-api/runtime/process-instances?processDefinitionKey=customerRegisteredEvent' | jq .total) -gt $BEFORE ] && echo true"
check "DMN loanRiskDecision" "$(post /api/decisions/loanRiskDecision/evaluate '{"creditScore":660,"loanAmount":80000}' | jq -r '.[0].riskLevel')" MEDIUM

echo "== Insurance claim case (CMMN + DMN decision task + BPMN process task)"
CASE=$(post /api/cases/claims '{"claimantName":"Alice","policyNumber":"P-1","claimAmount":1000}' | jq -r .id)
complete "$(wait_task caseInstanceId=$CASE registerClaim)" '{"userId":"kate"}'
complete "$(wait_task caseInstanceId=$CASE assessDamage)" '{"userId":"kate","variables":{"claimAmount":1000,"damageSeverity":"Minor"}}'
wait_for "small claim auto-approved and paid" "get /api/cases/$CASE | jq '.state==\"completed\" and (.variables.paymentReference | startswith(\"PAY-\"))'"
CASE2=$(post /api/cases/claims '{"claimantName":"Bob","claimAmount":9000}' | jq -r .id)
complete "$(wait_task caseInstanceId=$CASE2 registerClaim)" '{"userId":"kate"}'
post "/api/cases/$CASE2/plan-items/requestMoreInfo/start" >/dev/null
[ -n "$(wait_task caseInstanceId=$CASE2 requestMoreInfo)" ] && ok "manual activation of repeatable task"
complete "$(wait_task caseInstanceId=$CASE2 assessDamage)" '{"userId":"kate","variables":{"claimAmount":9000,"damageSeverity":"Major"}}'
complete "$(wait_task caseInstanceId=$CASE2 manualReview)" '{"userId":"mary","variables":{"manualDecision":"Approve"}}'
check "manual review keeps case open until info task is done" "$(get /api/cases/$CASE2 | jq -r .state)" active
CASE3=$(post /api/cases/claims '{"claimantName":"Carl","claimAmount":500}' | jq -r .id)
post "/api/cases/$CASE3/plan-items/cancelClaim/trigger" >/dev/null
check "user event listener cancels case" "$(get /api/cases/$CASE3 | jq -r .state)" terminated

echo "== Flowable UI on the same database"
JAR=$(mktemp)
curl -sf -c "$JAR" -X POST "$UI/app/authentication" -d 'j_username=admin&j_password=test&_spring_security_remember_me=true&submit=Login' >/dev/null
check "UI login as admin" "$(curl -sf -b "$JAR" $UI/app/rest/account | jq -r .id)" admin
check "UI sees loanApplication definition" \
  "$(curl -sf -b "$JAR" "$UI/app/rest/process-definitions?latest=true" | jq -r '[.data[].key] | index("loanApplication") != null')" true
curl -sf -c "$JAR" -X POST "$UI/app/authentication" -d 'j_username=mary&j_password=test&_spring_security_remember_me=true&submit=Login' >/dev/null
check "seeded user mary can log into Task app" "$(curl -sf -b "$JAR" $UI/app/rest/account | jq -r .id)" mary
rm -f "$JAR"

echo "All $PASS checks passed"
