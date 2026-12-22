# Spring Boot and Docker verification guide

The updated Java core passed 70 JUnit tests and the React frontend passed 24 tests. Five synthetic HTTP acceptance scenarios passed against the local JDK server. Spring Boot now shares the strict JSON validator with the JDK adapter, with four integration tests added. The Spring adapter was compiled with the Eclipse Java compiler, started with Maven-resolved dependencies on Java 21, and passed all five real HTTP acceptance scenarios and all four MockMvc integration tests. Standard Maven packaging and Docker execution still need verification on a machine with the complete JDK and Docker. CI is configured to verify both on push.

**Rule for your CV:** list Spring Boot after step 3 works on your machine and Docker only after step 6 works,
and only claim what you can explain in an interview.

## Step 0: tools
Java 21 (`java -version`), Maven 3.9+ (`mvn -v`), Node 22 (`node -v`), Docker Desktop (for step 6).

## Step 1: understand the core first (don't skip)
Read in this order: `model/` (records and enums), `rules/RuleBook.java` (the 12 rules),
`service/TriageService.java` (every command checks state and writes an audit event),
then the tests. You should be able to answer: *why is a hard rule different from a high score?
why does the SLA clock start when documents arrive? why must a decline have a reason?*

## Step 2: prove the core builds with Maven
```
mvn test            # expect 70 tests passing
mvn install         # puts triage-core into your local Maven repo (the Spring module needs it)
```
If a dependency version is rejected, adjust `pom.xml`.

## Step 3: run the Spring Boot API
```
cd spring-api
mvn spring-boot:run
curl localhost:8080/health      # {"status":"ok"}
curl localhost:8080/queue
```
Run the integration tests first with `mvn test`; this also checks strict validation and workflow routing.
Read `CaseController` and `TriageApplication`: the core has no Spring annotations, and the
beans are created in `TriageApplication`. Be ready to explain that choice (testability, no framework lock-in).

## Step 4: run the dashboard against it
```
cd frontend
npm install
npm run dev        # http://localhost:5173
```
It should look the same as with the JDK server, because both expose the same routes.

## Step 5: add Spring tests (a good extension)
The supplied `CaseControllerTest` contains four passing MockMvc tests for missing/malformed fields, full workflow/audit, document completeness and senior-review controls. Run `mvn -f spring-api/pom.xml test` from the repository root. Run the same acceptance tests against Spring with `python3 scripts/uat.py --out docs/spring_uat_results.csv`.

## Step 6: Docker
```
docker compose up --build      # then http://localhost:5173
```
Run the acceptance runner against it and check the web page. Compose binds both services to localhost and the frontend build uses `npm ci`. The CI smoke job performs the compose build, health check and API acceptance scenarios.

## Step 7: put it on GitHub
Review changes, run CI, capture a fresh screenshot if the dashboard UI changes, and keep the
README's "Limitations" section honest.

## Being honest about how it was made
This project was built with AI assistance. If asked, say so, and be ready to walk through any file
and change something live. Interviewers care far more about whether you understand it than whether
you typed it.
