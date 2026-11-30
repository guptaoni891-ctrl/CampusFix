# CampusFix — Smart Campus Maintenance Complaint Management System

**Java OOP coursework | Four-person team | Submission deadline: 30 November 2026**

A desktop campus maintenance tracker built with Java Swing. Students create and track complaints, administrators prioritize and assign jobs, and technicians advance work orders to resolution. Includes a real database access implementation (SQLite/JDBC), an offline file-storage fallback, CSV export, UML diagrams, example records, and a print-ready report.

## Start quickly (requires JDK 17+)

On **Windows**, open this folder in Terminal / PowerShell and run:

```powershell
.\run.bat
```

On **macOS or Linux**, run:

```bash
./run.sh
```

These scripts compile and launch the **fully working offline file-storage mode** with no external libraries. The first launch automatically creates six sample tickets in `data/complaints.tsv`. Complaint activity is stored separately in `data/events.tsv`, preserving compatibility with existing 12-field `v1` complaint records. In this mode, all new changes survive restarts.

To run the **SQLite database edition**, install Maven and use a JDK 17 or later. Maven needs network access for dependencies on the first run unless they are already cached.

```bash
mvn compile exec:java
```

Maven adds Xerial SQLite JDBC 3.46.1.3 and SLF4J 2.0.16. Check for **SQLite** in the workspace status bar. If either SQLite repository fails to initialize, the app logs the failure and uses the local file repositories. The SQLite data lives in `data/campusfix.db`, while offline data uses separate files. The two modes do not synchronize.

For an isolated SQLite demonstration, use a separate copy of the checkout or run the compiled entry point from an empty working directory with an absolute classpath. Use `--empty` to skip sample seeding. To run with cached JARs and without Maven, first compile via the offline test script, then put `out`, `sqlite-jdbc-3.46.1.3.jar`, `slf4j-api-2.0.16.jar`, and `slf4j-nop-2.0.16.jar` on the classpath (`;` on Windows, `:` on Unix), and run `com.campusfix.CampusFixApp` without `--file`. Set paths for your own checkout and dependency cache.

From an IDE, open `pom.xml` as a Maven project and run `com.campusfix.CampusFixApp`.

> No JDK installation is bundled. The scripts prefer the JDK configured by `JAVA_HOME`, then fall back to `java` and `javac` on `PATH`. Ensure the selected JDK is version 17 or later. On Windows, run these commands from the project directory rather than double-clicking the `java` file.

## Demo sign-in

| Role | Username | Password |
| --- | --- | --- |
| Administrator | `admin` | `demo123` |
| Student 1 | `student` | `demo123` |
| Student 2 | `student2` | `demo123` |
| Technician 1 | `tech` | `demo123` |
| Technician 2 | `tech2` | `demo123` |

**Important:** These are intentionally simple **demonstration-only** accounts defined in `UserDirectory`. CampusFix v1 does not implement production-grade authentication or multi-user network synchronization. Do not store private real-world information in this classroom build.

## Core features

- Students submit complaints with a category and priority, then see their own statuses and history.
- Administrators assign or reassign work, move tickets through valid statuses, and count complaints by status.
- Technicians see active and completed tickets in separate tabs and provide a resolution note before completing work.
- All roles use standard Swing tabs and sortable tables. The details dialog shows the deadline and a chronological history table.
- Complaint CSV exports follow the active table’s order. Administrators can also export deadline and technician summaries.
- Local v1 files and optional SQLite/JDBC persist complaint state and activity.

## Java concepts demonstrated

| Concept | Implementation |
| --- | --- |
| Inheritance / polymorphism | Abstract `User` and three derived role classes |
| Encapsulation | Private model fields with controlled mutation |
| Interfaces | `TicketRepository`, `TicketEventRepository`, `PriorityScorer`, `SlaPolicy`, `SpecializationMatcher`, `TicketListener` |
| Exceptions | `ValidationException`, persistence exception wrapping |
| Collections | `ArrayList`, `EnumMap`, `TreeMap`, `PriorityQueue`, streams and comparators |
| GUI and events | `JFrame`, `JTable`, Swing dialogs, listeners |
| File handling | `FileTicketRepository`, `FileTicketEventRepository`, `CsvExporter` |
| JDBC and SQLite | Ticket and event repositories, prepared statements, additive schema creation |

## Source organization

```text
src/main/java/com/campusfix/
├── CampusFixApp.java
├── model/          # User hierarchy, complaints, ticket events, enums
├── service/        # Workflow, authorization, querying, analytics, reporting, priority/SLA strategies
├── persistence/    # Ticket/event repositories for file and SQLite modes
├── ui/             # Swing frame, complaint table, and history dialog
└── util/           # CSV exporter
src/test/java/com/campusfix/
├── SmokeTest.java  # Automated functional tests
├── TicketEventTest.java  # Activity, authorization, compatibility, persistence tests
├── OperationalIntelligenceTest.java  # Priority, SLA, recommendations, reassignment regression
├── AnalyticsReportingTest.java  # Aggregations, filters, sorting, authorization, safe CSV reports
└── CaptureScreens.java  # Real-GUI screenshot capture utility
```

## Test

Linux / macOS:

```bash
./test.sh
```

Windows:

```powershell
.\test.bat
```

With Maven and its dependencies available, `mvn test` is configured to run the same `SmokeTest` entry point with the test classpath. A direct JDBC test uses `java -ea -cp "<compiled output and dependency JARs>" com.campusfix.SmokeTest`. Tests create and reopen isolated repositories or temporary databases.

The test suite validates login, inheritance, permissions, invalid inputs, ticket creation and assignment, state transitions, comments, progress and resolution notes, chronological event retrieval, malformed-event failures, persistence reloads, legacy `v1` compatibility, priority levels and deadline boundaries, SLA deadlines and resolved compliance, specialty/workload recommendations, safe in-progress reassignment, analytics aggregation, empty datasets, missing resolution history, combined filters, date boundaries, sorting, technician metrics, report authorization, CSV escaping, and spreadsheet-injection protection. SQLite event and analytics consistency tests run automatically when the JDBC driver is on the test classpath; the offline scripts explicitly report them as `NOT VERIFIED` otherwise.

## Deadline and reporting rules

Complaint tables and details use the same colors in every role. Priority runs from green (LOW) through amber (MEDIUM) and orange (HIGH) to red (CRITICAL). Statuses use amber (OPEN), blue (ASSIGNED), purple (IN_PROGRESS), and green (RESOLVED). Deadline labels use green for on track or met, amber for due soon, red for overdue or late, and grey when the resolution outcome is unknown. Each indicator includes text, and selected table rows use Swing's normal highlight.

The Statistics tab counts tickets by status. A deadline is calculated by adding 4 hours for CRITICAL, 24 for HIGH, 72 for MEDIUM, and 168 for LOW. Priority ranking uses 20, 40, 60, and 90 points for LOW through CRITICAL. Unresolved overdue work gets 10 extra points. Missing resolution events remain unknown in deadline summaries.

The assignment dialog orders technicians by category-specialty match, then active workload, then ID. The administrator confirms a choice. Reassignment preserves IN_PROGRESS and transfers access to the new assignee.

Use **File → Export visible complaints…** to export the active table in its current order. The service rechecks access. Use a fresh filename. The writer quotes multiline fields and protects formula-like text. The two administrator summary exports use campus-wide data.

Each file repository writes a complete temporary sibling before replacement. Complaint state and activity are separate writes in both storage modes. If the second write fails, the service reports that the complaint changed and the activity could not be recorded.

## Submission materials

- [Editable report](docs/CampusFix_Final_Report.docx), [printable report](docs/CampusFix_Final_Report.pdf), and [report source](docs/CampusFix_Final_Report.md).
- [Final diagrams](docs/diagrams), [diagram source](docs/build_diagrams.py), and [live Swing screenshots](docs/screenshots/simplified). Earlier report files and screenshots outside this set are historical versions.
- [Eight-minute demo](DEMO_SCRIPT.md), [viva questions](VIVA_QUESTIONS.md), [contribution guide](CONTRIBUTING.md), and [submission checklist](FINAL_SUBMISSION_CHECKLIST.md).

The report uses Times New Roman, 12-point body text, 14-point headings, and 1.15 spacing. Fill in the team details in the editable report before exporting the personalized PDF and printing. The Swing capture command after compilation is `java -cp out com.campusfix.CaptureScreens`. It needs a graphical session and uses temporary demo data.

- [Source guide](CODE_EXPLANATION.md), [application flow](APPLICATION_FLOW.md), [concept map](OOP_CONCEPT_MAP.md), and [simplification changelog](CHANGELOG_SIMPLIFICATION.md).

## Before LMS submission

- [ ] Add all four team names, roll numbers, course code, and semester to the report cover.
- [ ] Add your team members' actual contributions and verify claims.
- [ ] Confirm project starts on the laptop you will bring to demo day.
- [ ] Run the tests and take any additional screenshots you want to include.
- [ ] Create a **real** GitHub repository and upload this source (do not submit a made-up URL).
- [ ] Upload the finished PDF report plus full code archive or GitHub link by **30 Nov 2026**.
- [ ] Bring a printed copy of the report for the **4–7 Dec 2026** demo; all four members attend.

### Future improvements

Real sign-up with hashed passwords, institutional authentication, REST API, concurrent multi-file transactions, notification emails, attachments, structured technician skill records instead of free-text keyword matching, configurable SLA administration screens, monthly/weekly trend bucketing for multi-year datasets, and JDBC integration in a dependency-enabled CI build.
