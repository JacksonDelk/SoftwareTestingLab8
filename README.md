# Student Registration

[![Test pipeline](../../actions/workflows/ci.yml/badge.svg)](../../actions/workflows/ci.yml)

The system under test for the API contract lab and the UI testing lab.
It is a Spring Boot REST API that manages students, courses, and course rosters, with a React web UI.

## What you need

- JDK 17 or newer
- Maven
- Google Chrome, for the UI tests
- Node 20 or newer, for the frontend unit tests and for running the API tests with Newman (`npx` fetches Newman, so there's nothing to install globally)
- Postman, if you want to open or edit the API tests in `api-tests/`

You don't need Node just to run the app. The first build downloads its own copy into `frontend/node`.

## Start the app

From the project root, run:

```bash
mvn spring-boot:run
```

The app is ready when the log says `Started StudentRegDemo`. The first run takes a few minutes, because it builds the web UI.

| What | Where |
| --- | --- |
| Web UI | `http://localhost:8080` |
| API base URL | `http://localhost:8080/api` |
| Swagger UI | `http://localhost:8080/swagger-ui.html` |
| OpenAPI contract (JSON) | `http://localhost:8080/v3/api-docs` |
| OpenAPI contract (YAML) | `http://localhost:8080/v3/api-docs.yaml` |
| H2 database console | `http://localhost:8080/h2-console` (JDBC URL `jdbc:h2:mem:studentdb`, user `sa`, password `password`) |

The web UI's source is in `frontend`. If you want to change it and see it reload live, run `npm run dev` in that folder while the app is running, and open `http://localhost:5173`.  (This will require installing Node, or a more complicated run through Maven:  'mvn frontend:npm -Dfrontend.npm.arguments="run dev"')

## Run the UI tests

Stop the app if it's running, then run:

```bash
mvn verify
```

Maven builds everything, starts the app, runs every test class whose name ends in `IT` (Stands for Integration Test, a maven convention for Failsafe tests), and stops the app. Screenshots of failed tests are saved in `target/ui-screenshots`.  The following options may be added to the mvn verify command:

| Option | Effect |
| --- | --- |
| `-Dheadless=false` | Shows the browser while the tests run |
| `-Dit.test=StudentListSmokeIT` | Runs only one test class |
| `-Dlab.mutant=P1` | Runs the app with a deliberately faulty UI, to check that your tests notice |
| `-Dui.excludedGroups=examples,defect` | Skips tests tagged `examples` or `defect` (the default skips only `examples`) |

The UI tests and their starter kit are in `src/test/java/com/baarsch_bytes/studentRegDemo/ui`.

## Simulated network latency

The app delays every API response by a random 0.1 to 1.5 seconds, so the UI behaves as it would on a real network.
Tests must wait for what they need instead of assuming the page is fast.

## The contract

The live contract is generated from the OpenAPI annotations in the controllers and DTOs.
`contract/openapi.json` and `contract/openapi.yaml` are saved copies of version 1.0.0, which you use as a fixed baseline.

## Test data

The database is in memory. It starts empty, and restarting the app clears it.
Tests should create the data they need, with names that are unique to each run.
Don't assume a particular id, because ids keep increasing until the app restarts.

## Testing pipeline

The pipeline runs on GitHub Actions (`.github/workflows/ci.yml`). It has six stages:

| Stage | Tool | What it checks | Blocks a merge? |
| --- | --- | --- | --- |
| Frontend unit tests | Vitest, Testing Library, jsdom | The React components and the API service modules, with `fetch` mocked. Coverage must stay at or above 85% of lines and functions and 65% of branches. | Yes |
| Backend unit tests | JUnit 5, Mockito, MockMvc, JaCoCo | The services, validator and model with mocked repositories, and the controllers and error handler through MockMvc. Coverage must stay at or above 85% of lines and branches. | Yes |
| API tests | Postman collection run by Newman | The running app over real HTTP: student and course CRUD, enrolment, validation errors, 404 and 409 responses, and the OpenAPI document. | Yes |
| UI end-to-end tests | Selenium, headless Chrome | Real user flows in a browser: add, edit, cancel and delete students; add courses; enrol and remove students. | Yes |
| UI mutation check | Selenium plus the lab's faulty UIs P1 to P6 | Runs every UI test against each deliberately broken UI. The check passes only if at least one test fails for each one. | Yes, in the nightly run |
| Known defects | JUnit and Newman tests tagged `defect` | The open bugs from the Lab 6 report (F-08, F-10, F-11, F-16 to F-19, F-25, F-26). These tests describe correct behaviour, so they fail until each bug is fixed. | No, report only |

### When each stage runs, and why

| Trigger | Stages | Time |
| --- | --- | --- |
| Every push to any branch | Frontend and backend unit tests, with coverage gates | About 2 min |
| Pull request to `main`, and every push to `main` | The unit stages, then API and UI tests | About 5 min |
| Nightly at 07:00 UTC (1 a.m. Central), or **Run workflow** on the Actions tab | Everything above, plus the known-defect report and the UI mutation check | About 10 min |

Pushes that change only Markdown, `report/` or IDE files don't start the pipeline.
A new push to a branch or pull request cancels the run it replaces. Nightly runs are never cancelled.

The schedule trades thoroughness against the developer's time and patience:

- **Unit tests run on every push.** They take seconds, need no server or browser, and almost never fail at random. That makes them the cheapest way to catch a mistake while the change is still fresh. The coverage gate runs with them. Coverage can only drop when code changes, so the moment code changes is the moment to flag it.
- **API and UI tests run when code is about to reach `main`.** They start the whole app, and the UI tests drive Chrome through an app that adds 0.1 to 1.5 seconds of fake latency to every call. Running them on every work-in-progress push would make developers wait about five minutes for each commit, mostly to re-test half-finished work. Running them on the pull request catches every integration problem before it reaches `main`. Running them again on `main` catches anything a merge got wrong.
- **API and UI tests wait for the unit tests.** If a unit test already shows the code is broken, five minutes of browser testing adds nothing, and the failure would be harder to read than the unit test's.
- **The mutation check and the known-defect report run nightly.** The mutation check runs the full UI suite six more times (in parallel, one job per broken UI), which is too slow for every pull request. It also checks the tests rather than the code, and the tests change rarely, so a daily answer is soon enough. The known-defect tests fail by design, so running them on every push would only teach people to ignore red marks. Nightly, they track which Lab 6 bugs are still open. If one starts passing, the dashboard says the bug looks fixed and the test should move into the gating suite.
- **Every stage can also run by hand**, from the Actions tab or with `ci/local-pipeline.sh` (see below).

### Reading the results

Every run gives the results in four places, from quickest to most detailed:

1. **The pass/fail check.** On a pull request, each stage is its own check, so its name tells you which kind of test broke. The **Test dashboard** job turns red if any stage failed, so it is the one check to require in branch protection. The badge at the top of this README shows the result of the latest run.
2. **The job summary** at the top of the workflow run page. It is a table with one row per stage (✅ ❌ ⏭️ ℹ️), giving passed, failed and skipped counts and coverage against each minimum. Below it, **What failed** lists every failing test with the assertion message, so you rarely need the logs. A skipped stage gives the reason, such as "a unit-test stage failed first" or "runs nightly".
3. **Annotations.** Each failing test also appears as an error annotation on the run page and the pull request.
4. **The `test-dashboard` artifact** at the bottom of the run page. Download it, unzip it, and open `index.html`. A banner says pass or fail, and there is one colour-coded card per stage with coverage bars (the black tick marks the minimum). The failing tests come first, and every test is listed by stage, failures first. Links lead to the full JaCoCo, Vitest coverage and Newman HTML reports and to screenshots of failed UI tests. The banner and the browser tab show ✔ or ✘, so the result is visible at a glance.

To publish the latest dashboard from `main` to a web page as well, go to **Settings → Pages**, set **Source** to **GitHub Actions**, then add the repository variable `PUBLISH_DASHBOARD` with the value `true` (**Settings → Secrets and variables → Actions → Variables**).

### Running the pipeline on your machine

```bash
ci/local-pipeline.sh            # the gating stages: unit tests, coverage, API and UI (about 3 min)
ci/local-pipeline.sh --nightly  # adds the known-defect report and the mutation check
```

Then open `results/index.html`. It's the same dashboard CI produces. You can also run each stage on its own:

| Stage | Command |
| --- | --- |
| Frontend unit tests | `cd frontend && npm install && npm test`. Use `npm run test:ci` for the coverage gate and reports, or `npm run test:watch` while you work. |
| Backend unit tests and coverage | `mvn test -Dskip.npm -Dskip.installnodenpm`. The report is in `target/site/jacoco/index.html`. |
| API tests | `mvn package -DskipTests`, then `ci/run-api-tests.sh` (or `ci/run-api-tests.sh defects`) |
| UI tests | `mvn verify -Dskip.unit.tests=true -Dui.excludedGroups=examples,defect` |
| Mutation check | `ci/mutant-check.sh P1 P2 P3 P4 P5 P6` |

### Where things are

| Path | Contents |
| --- | --- |
| `.github/workflows/ci.yml` | The pipeline |
| `ci/` | Scripts the pipeline runs, which work the same way locally: the API test runner, the mutation check, the result collector and the dashboard builder (`report.py`) |
| `frontend/test/` | Frontend unit tests. Coverage minimums are in `frontend/vitest.config.ts`. |
| `src/test/java/.../{controller,service,validation,model}` | Backend unit tests. Coverage minimums are in the `coverage.*.minimum` properties in `pom.xml`. |
| `api-tests/student-reg.postman_collection.json` | API tests. Import it into Postman to edit it. |
| `src/test/java/.../ui` | UI tests, with page objects in `pages/` and `ApiSetup` for creating test data through the API |

To record a new bug as a test without turning the build red, tag the JUnit test `@Tag("defect")`, or put the Postman request in the **Known defects** folder. Once the bug is fixed, remove the tag or move the request, so the test guards against the bug coming back.
