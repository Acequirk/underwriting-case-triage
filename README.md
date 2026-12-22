# Underwriting Case Triage

A small case-management system that scores life and health insurance applications, routes each to
the right review queue, tracks service-level (SLA) deadlines and keeps an audit trail of every action.
**All data is synthetic. Rules and weights are invented for this project and are not real underwriting
guidelines or any company's rules.**

![Dashboard](docs/dashboard.png)

## What it does
- **Explainable scoring:** 12 rules each add points with a plain-language reason. Nothing is a black box.
- **Hard rules:** politically exposed person, high-risk country, or very large sum always means senior review, whatever the score.
- **Routing and SLA:** Fast track 24h, Standard 48h, Senior review 72h. The clock starts when documents are complete and a case is "at risk" with 25% of the window left.
- **Controls:** senior-only cases need a senior underwriter; only the assignee can decide; declines, counter-offers and overrides need a written reason; hard-rule cases cannot be overridden downward.
- **Audit trail:** append-only record of who did what and when.

## Design
- `src/main/java/triage/` is framework-free Java 21: `model` (records/enums), `rules` (pure functions), `service` (commands with state checks, one lock), `repository` (interface + in-memory), `web` (thin JDK HTTP adapter).
- `spring-api/` re-exposes the same service through `@RestController`s (see status below).
- `frontend/` is React 19, bundled with esbuild. Pure UI rules live in `src/logic.js` so they can be unit tested.
- The clock is injected, so SLA behaviour is tested without sleeping.

## Status: what is verified
| Part | Status |
|---|---|
| Java core + JDK HTTP API | 70 JUnit tests passed on Java 21 using the Eclipse compiler; 5/5 new HTTP acceptance scenarios passed |
| React dashboard | 24 unit/component tests passed and production bundle built; existing dashboard screenshot from original browser run |
| Spring Boot | Compiled and launched Spring Boot 3.3.5 on Java 21 (Maven-resolved dependencies, Eclipse compiler); all 5 HTTP acceptance scenarios passed on the Spring adapter. Four MockMvc integration tests passed using the JUnit Platform Console. Standard Maven packaging remains to verify. |
| Docker Compose | Reproducible frontend dependency installation, local-only ports, and CI smoke workflow configured; Docker runtime not verified here. |

## Run it (without Spring)
```
mvn test
mvn dependency:copy-dependencies -DincludeScope=runtime
java -cp "target/classes:target/dependency/*" triage.Main  # API on :8080
cd frontend && npm ci && npm run dev          # http://localhost:5173
```
Or with Spring Boot: see [the guide](docs/SPRING_BOOT_GUIDE.md).

## Acceptance testing and traceability

Five synthetic [business requirements and UAT scenarios](docs/UAT_PLAN.md) exercise actual HTTP behaviour: low-risk routing, incomplete-document SLA, hard senior-review controls, required field validation, and the decision/audit lifecycle. Run:

```bash
python3 scripts/uat.py --out docs/uat_results.csv
```

The [observed JDK API results](docs/uat_results.csv) and [observed Spring API results](docs/spring_uat_results.csv) are both 5/5 passed. The runner creates test cases on a disposable local server; no genuine insurance data or stakeholder sign-off is involved. The Spring controller reuses the core JSON validator, reducing divergence between the adapters, and CI is configured to run the Spring tests and Docker smoke checks when the changes are pushed.

## API
`GET /health /rules /queue /reports/summary /cases /cases/{id}` and
`POST /cases /cases/{id}/documents|assign|decision|override`. Errors: 400 invalid input, 404 not found, 409 not allowed in the current state.

## Limitations
In-memory storage (data resets on restart), no real authentication (the "signed in as" switch is a demo), invented weights, single instance. A natural next step is PostgreSQL behind `CaseRepository`.
