# Flowable + Spring Boot practice project

A practice playground covering most of the open-source Flowable feature set:
BPMN, CMMN, DMN, Forms, IDM and Event Registry engines embedded in a Spring Boot app,
plus the Flowable UI apps (Modeler, Task, Admin, IDM) on the same PostgreSQL database.

| Component | Version |
|---|---|
| Java | 17 |
| Spring Boot | 2.7.18 |
| Flowable (engines + UI) | 6.8.0 (last release with the open-source UI apps) |
| PostgreSQL | 16 |

## Run it

```bash
docker compose up -d --build      # first build takes a few minutes
./scripts/e2e.sh                  # optional: end-to-end smoke test of every scenario (~1 min, needs curl + jq)
docker compose down               # stop (add -v to wipe the database)
```

| URL | What | Login |
|---|---|---|
| http://localhost:8081/swagger-ui.html | Practice REST API (Swagger) | none |
| http://localhost:8081/process-api/ , `/cmmn-api/`, `/dmn-api/`, `/form-api/`, `/idm-api/`, `/event-registry-api/` | Flowable's own REST APIs | none |
| http://localhost:8080/flowable-ui | Flowable UI: Modeler, Task, Admin, IDM | `admin` / `test` |
| localhost:5432 | PostgreSQL, db `flowable` | `flowable` / `flowable` |

The practice app has no security (as requested). Flowable UI 6.8 always requires its own login.

Startup order: postgres -> practice-app (creates the schema, deploys all models) -> flowable-ui.
The UI container runs with its async executor switched off, so every timer and async job is executed by
practice-app, the only node that has the Java delegates on its classpath.

### Demo users (password `test` for all, usable in the Task app)

| User | Groups |
|---|---|
| john | employees |
| mary | employees, managers, hr |
| sam | employees, underwriters |
| will | employees, warehouse |
| kate | employees, adjusters |
| steve | employees, sales |

`admin` (from Flowable UI) sees everything.

### Run locally without Docker for the app

```bash
docker compose up -d postgres
mvn spring-boot:run               # app on :8081 against localhost:5432
mvn test                          # 24 JUnit tests on H2, no Docker needed
```

## What is where

```
src/main/resources
  processes/   BPMN 2.0 processes (*.bpmn20.xml)
  cases/       CMMN 1.1 case (insuranceClaim.cmmn)
  dmn/         DMN 1.3 decision tables
  forms/       Flowable form definitions (*.form)
  eventregistry/ event definition (customerRegistered.event)
  channels/    inbound channel definition, registered in memory by CustomerChannelRegistrar
src/main/java/com/example/flowablepractice
  config/      engine configurer, global event listener, IDM seed data
  delegate/    JavaDelegates, expression beans, class delegate with field injection
  listener/    task listener, global event logger
  event/       custom Event Registry inbound adapter + channel registrar
  web/         practice REST API (+ mock credit bureau used by the HTTP task)
src/test/java  JUnit tests per engine/process
scripts/e2e.sh curl-based end-to-end test against the compose stack
```

## Feature map

| Feature | Where |
|---|---|
| User tasks, assignee, candidate users/groups, initiator, priority, due date | all processes |
| Service tasks: `delegateExpression`, `expression`, `class` + field injection | loanApplication, orderFulfillment |
| Script task (Groovy) | loanApplication (`extractScore`), leaveRequest (`calculateDays`) |
| HTTP task | loanApplication (`callCreditBureau` -> `/api/mock/credit-bureau`) |
| Business rule task (DMN) | loanApplication (`loanRiskDecision`) |
| Exclusive, parallel, inclusive, event-based gateways | loanApplication, orderFulfillment |
| Timer boundary (interrupting and non-interrupting), timer catch | loanApplication, leaveRequest, orderFulfillment |
| Error end/boundary events, BPMN errors from Java | loanApplication (`INVALID_APPLICATION`), orderFulfillment (`PACKAGING_FAILED`) |
| Message start, message catch, message event sub process | customerOnboarding, orderFulfillment, leaveRequest |
| Signal throw + signal start | orderFulfillment -> orderShippedNotification |
| Compensation | orderFulfillment (`reserveInventory` / `releaseInventory`) |
| Embedded sub process, event sub process, call activity, receive task | orderFulfillment, leaveRequest, shipmentProcess |
| Multi-instance (parallel, collection, completion condition) | orderFulfillment (`pickItems`) |
| Async continuations, failed job retry cycle, dead-letter jobs | orderFulfillment, shipmentProcess (`R3/PT10S`) |
| Execution / task listeners, global event listener | leaveRequest, loanApplication, `GlobalEventLogger` |
| Forms (start forms, task forms, outcome, validation via Form engine) | `forms/*.form` |
| CMMN: stages, milestones, sentries (on/if parts), manual activation, repetition, timer and user event listeners, exit criterion, decision task, process task, auto-complete | insuranceClaim |
| Event Registry: event definition, custom inbound channel adapter, event start | customerRegisteredEvent |
| History, variables, process diagram PNG | `/api/processes/{id}`, `/history`, `/diagram` |

## Walkthrough with curl

```bash
APP=http://localhost:8081

# Loan: "risky" in the name -> score 520 (HIGH), "average" -> 660 (MEDIUM), anything else -> 760 (LOW)
curl -s -XPOST $APP/api/processes/loans -H 'Content-Type: application/json' \
  -d '{"applicantName":"Average Joe","loanAmount":80000,"requestedBy":"john"}'
curl -s "$APP/api/tasks?candidateUser=sam"                       # underwriter task
curl -s -XPOST $APP/api/tasks/<taskId>/complete-form -H 'Content-Type: application/json' \
  -d '{"userId":"sam","variables":{"decision":"Approve","reviewComment":"ok"}}'
curl -s $APP/api/processes/<processInstanceId>                   # status + variables
curl -s $APP/api/processes/<processInstanceId>/history           # activity history
curl -s $APP/api/processes/<processInstanceId>/diagram -o loan.png

# Leave: reject -> initiator adjusts -> resubmit; or cancel via message
curl -s -XPOST $APP/api/processes/leaves -H 'Content-Type: application/json' \
  -d '{"employee":"john","startDate":"2027-01-04","endDate":"2027-01-08"}'
curl -s -XPOST $APP/api/tasks/<taskId>/complete -H 'Content-Type: application/json' \
  -d '{"userId":"mary","variables":{"decision":"Reject"}}'
curl -s -XPOST $APP/api/processes/leaves/<processInstanceId>/cancel

# Timers: don't wait 10 minutes, fire them
curl -s $APP/api/jobs/timers
curl -s -XPOST $APP/api/jobs/timers/<jobId>/fire

# Order: pay, (gift wrap), pickup; or let the payment timer fire -> compensation
curl -s -XPOST $APP/api/processes/orders -H 'Content-Type: application/json' \
  -d '{"orderId":"ORD-1","items":["book","pen"],"express":true,"giftWrap":true}'
curl -s -XPOST $APP/api/processes/orders/<processInstanceId>/payment
curl -s -XPOST $APP/api/processes/orders/ORD-1/pickup

# Dead-letter: carrier fails 3 times (10 s apart), then lands in the dead-letter table
curl -s -XPOST $APP/api/processes/orders -H 'Content-Type: application/json' \
  -d '{"orderId":"ORD-2","items":["sofa"],"simulateCarrierOutage":true}'
curl -s -XPOST $APP/api/processes/orders/<processInstanceId>/payment
curl -s $APP/api/jobs/dead-letter
curl -s $APP/api/jobs/dead-letter/<jobId>/stacktrace
curl -s -XPUT $APP/api/processes/<shipmentProcessInstanceId>/variables -H 'Content-Type: application/json' \
  -d '{"simulateCarrierOutage":false}'
curl -s -XPOST "$APP/api/jobs/dead-letter/<jobId>/retry?retries=1"

# Message start / signal / Event Registry / DMN
curl -s -XPOST $APP/api/processes/customers -H 'Content-Type: application/json' -d '{"customerName":"Acme"}'
curl -s -XPOST $APP/api/processes/signals/orderShipped -H 'Content-Type: application/json' -d '{"orderId":"manual"}'
curl -s -XPOST $APP/api/events/customers -H 'Content-Type: application/json' -d '{"customerName":"Globex","segment":"Enterprise"}'
curl -s -XPOST "$APP/api/decisions/loanRiskDecision/evaluate?audit=true" -H 'Content-Type: application/json' \
  -d '{"creditScore":660,"loanAmount":80000}'

# CMMN claim: < 5000 auto-approved and paid by a BPMN process; >= 5000 manual review; "Total loss" rejected
curl -s -XPOST $APP/api/cases/claims -H 'Content-Type: application/json' \
  -d '{"claimantName":"Alice","policyNumber":"P-1","claimAmount":1000}'
curl -s "$APP/api/tasks?caseInstanceId=<caseInstanceId>"
curl -s -XPOST $APP/api/tasks/<taskId>/complete -H 'Content-Type: application/json' \
  -d '{"userId":"kate","variables":{"claimAmount":1000,"damageSeverity":"Minor"}}'
curl -s -XPOST $APP/api/cases/<caseInstanceId>/plan-items/requestMoreInfo/start   # manual activation
curl -s -XPOST $APP/api/cases/<caseInstanceId>/plan-items/cancelClaim/trigger     # user event listener
curl -s $APP/api/cases/<caseInstanceId>                                           # state, plan items, variables
```

## Flowable UI exercises

- **Task app**: log in as `mary`/`test` -> Tasks -> claim and complete a leave approval with its form.
  Start a "Leave Request" from the Processes tab as `john` to see the start form.
- **Admin app** (`admin`): browse deployments, process/case instances, jobs, dead-letter jobs, decision tables.
- **Modeler**: Import -> upload any file from `src/main/resources/processes`, `cases`, `dmn` or `forms`
  and inspect/edit it. To run an edited model, export it into the matching folder and restart practice-app,
  or publish it as an app from the Modeler (Java delegates are only available inside practice-app, which
  executes all async jobs).

## Notes

- Send task: Flowable 6.8 only supports `mail`/`camel`/`mule`/web-service send tasks, so notifications
  are modelled as service tasks.
- The `customerChannel` channel is registered in memory (not deployed) because Flowable UI shares the
  database and cannot resolve the `${customerEventAdapter}` bean; a deployed definition would stop it from starting.
- Timers are short-ish (10-30 min); use `/api/jobs/timers/{id}/fire` instead of waiting.
- Security scan: Spring Boot 2.7 / Spring 5.3 are end-of-life in open source, so Trivy reports HIGH/CRITICAL CVEs
  in the Spring, Jackson and Tomcat dependencies. Tomcat, PostgreSQL JDBC and Logback are pinned to patched
  versions in `pom.xml`; the rest need Spring Boot 3, which the Flowable 6.8 UI apps don't support.
  Fine for local practice, but don't expose this stack to the internet.
