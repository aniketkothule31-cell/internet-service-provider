# ISP Manager – Web layer, Billing & Payments feature, Selenium/TestNG automation

The original project is a Java **Swing** desktop app (`src/`, NetBeans) on a MySQL database `isp`.
Selenium can only drive web pages, so this module adds a small **web UI on top of the same MySQL database**
(core Java only: `com.sun.net.httpserver`, JDBC – no frameworks). The Swing app is unchanged and still works.

## What was added
| Part | Where |
|------|-------|
| Web app (login, dashboard, customers, plans, employees, complaints) | `src/main/java/com/isp/web/` |
| **New feature: Billing & Payments** (record payment, default = plan cost, history, search, dashboard revenue) | `App.java` (`/payments`), `Dao.java`, table `payment` in `schema.sql` |
| MySQL schema (original tables + `payment`), created automatically on start | `src/main/resources/schema.sql` |
| Selenium **Page Object Model** | `src/test/java/com/isp/automation/pages/` |
| **TestNG** tests (49 executions, data-driven) | `src/test/java/com/isp/automation/tests/` |
| Manual test cases mapped to automated tests | `ManualTestCases.md` |

## Run the web app (uses your real `isp` database)
Requirements: JDK 17+, Maven, MySQL running with user `root` and empty password (same as the Swing app).
```
cd isp-web-automation
mvn compile exec:java            # http://localhost:8080   login: admin / admin
```
Different DB credentials: `mvn exec:java -Disp.db.url=jdbc:mysql://localhost:3306/isp -Disp.db.user=root -Disp.db.pass=secret`
(the first start creates the new `payment` table; existing tables/data are not touched).

## Run the automated tests
Requirements: the above + Google Chrome (Selenium Manager downloads the matching driver automatically).
```
mvn test                         # headless Chrome, full suite
mvn test -Dgroups=smoke          # only smoke tests
mvn test -Dheadless=false        # watch the browser
mvn test -Disp.db.pass=secret    # MySQL password
```
Tests use their **own database `isp_test`** (dropped and recreated every run). `DbHelper` refuses to wipe any
database whose name does not contain "test", so your real data is safe. Failed tests save a screenshot to `target/screenshots/`.

## Design in one minute
* `BasePage` – waits, typing, clicking, nav bar. One page class per screen (`LoginPage`, `PlansPage`, ...);
  page methods return the next page object, tests contain only assertions.
* `BaseTest` – starts the app + a fresh browser, `DbHelper` seeds data and verifies what the UI wrote into MySQL.
* Tests are grouped `smoke` / `regression` (see `testng.xml`).
