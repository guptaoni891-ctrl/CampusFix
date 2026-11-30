# CampusFix

## Smart Campus Maintenance Complaint Management System

University Java OOP Project Report

Member 1 — [Full name] · [Roll number]

Member 2 — [Full name] · [Roll number]

Member 3 — [Full name] · [Roll number]

Member 4 — [Full name] · [Roll number]

Course and code — [Course name and code]

Semester — [Semester and academic year]

Institution — [Institution and department]

Submission date — 30 November 2026

Demonstration — 4–7 December 2026

<!-- page -->
## Abstract

CampusFix is a Java Swing application for reporting and tracking university maintenance complaints. Students submit requests with a category and priority and can follow their own tickets. Administrators view the campus queue, assign technicians, and export complaint records. Technicians view assigned work, update its status, and provide a resolution note. Standard Swing tabs and tables display the current state, deadlines, and recorded history. The application calculates priority from the selected level and overdue status. The administrator sees basic totals by workflow state. Repository interfaces support versioned local files and optional SQLite through JDBC. The project demonstrates constructors, inheritance, encapsulation, abstraction, polymorphism, event handling, and exception handling. Tests exercise authorization, invalid input, reports, and persistence across repository reopen.

## Introduction and Problem Statement

Maintenance requests can arrive through conversations, email, and informal messages. This makes it difficult to tell who owns the work, whether a report is still open, and how long an issue has waited. Students also need a way to follow progress without access to other students’ tickets. CampusFix brings the report, responsible technician, current status, and recorded history into one desktop application.

## Objectives and Scope

The objectives are to provide a consistent intake process, route jobs to appropriate technicians, make operational priority explainable, and preserve complaint history across restarts. A sortable campus-wide table gives administrators a shared queue for daily work. The classroom implementation is a single-process Java desktop application with local data and public demo accounts. The same scenarios can be demonstrated with only the JDK or with a SQLite JDBC driver on the runtime classpath.

<!-- page -->
## Requirements Analysis

### Functional Requirements

- Students submit a title, description, location, category, and severity. They see their own complaints and can add comments or view history.
- Administrators inspect all tickets, review recommendations, confirm assignment or reassignment, advance valid workflow states, read basic status counts, and export reports.
- Technicians see their assigned tickets and history, record progress on active assignments, and advance or resolve authorized work.
- The system calculates priority and service-level timing, supports table sorting, records workflow events, and reloads saved data.
- CSV reports support visible complaint data, the active table, a deadline summary, and technician workload. Campus-wide summaries require the administrator role.

### Nonfunctional Requirements

The source targets Java 17 and builds with a newer JDK through the included scripts. The standard launch requires no network or external libraries. Common actions must present useful errors and keep the interface responsive. Existing v1 files stay readable. Role boundaries apply at the service layer, and credentials belonging to real people must stay out of source control, reports, and screen captures.

## Use Cases

![Figure 1. CampusFix actors and permitted actions](diagrams/use-case.png)

An assignment connects two workflows. The administrator confirms the technician, and the selected technician can then find the complaint in Assigned complaints. The reporting student keeps visibility throughout the lifecycle.

<!-- page -->
## System Architecture

![Figure 2. Presentation, services, repository interfaces, and storage](diagrams/architecture.png)

`CampusFixApp` selects storage and constructs the services before launching the frame on the Swing event-dispatch thread. The frame creates Swing tabs for the signed-in role. `ComplaintService` owns authorization and state changes. `AnalyticsService` counts complaints by status and calculates detailed export summaries. `ReportService` rechecks authorization and delegates CSV encoding.

The storage interfaces are the substitution points. Both ticket repositories accept the same complaint model, and both durable event repositories return events by complaint ID. Changing the storage implementation leaves the ticket lifecycle and UI contracts the same.

## Complaint Lifecycle

![Figure 3. Workflow and reassignment](diagrams/workflow.png)

A student creates an OPEN complaint. An administrator assigns it, and the administrator or assigned technician can start work and later resolve it. Resolution requires a 10–1,000 character note. Reassignment preserves ASSIGNED or IN_PROGRESS and transfers access to the new technician. RESOLVED is terminal in the current workflow.

<!-- page -->
## UML Class Diagram

![Figure 4. Role inheritance and selected application dependencies](diagrams/class-diagram.png)

`Complaint` stores student and technician IDs. `TicketEvent` refers to the complaint and actor by ID, so events remain meaningful after reassignment. The repository interfaces express access contracts. `WeightedPriorityScorer` implements `PriorityScorer`, and `StandardSlaPolicy` supplies the default SLA durations and warning windows.

<!-- page -->
## Java Modules and OOP Implementation

### Classes Objects and Encapsulation

`Complaint` models a ticket with private state and controlled mutation methods. Repositories return separate complaint instances or copies so changing a displayed object does not immediately change stored state. `TicketEvent` stores an event ID, complaint ID, actor ID, type, time, and an optional note. Classes represent domain concepts while objects carry the state of individual requests.

### Abstraction Inheritance and Polymorphism

Abstract `User` holds shared identity. `Student`, `Administrator`, and `Technician` override `getRole()`, and the technician subtype adds a specialty. Callers can hold a reference typed as `User` and use the concrete role at runtime. The repository interfaces support the same kind of substitution for storage. The service can call `save` with a file repository or a JDBC repository behind the interface.

### Exceptions and Collections

`ValidationException` signals invalid input, access denial, and invalid status transitions. File and JDBC exceptions are wrapped with operation context and retain their causes. When a ticket saves and its event fails, the service reports the partial success. `EnumMap` stores category, severity, and status counts, `TreeMap` groups dates, and comparators order candidates and ticket results. The service serializes mutation operations within one application instance.

### File Handling and JDBC

The file repositories use UTF-8 Base64 for fields in tab-separated v1 records. Complaints have twelve fields and events have seven. This preserves line breaks and delimiters in user text. A complete temporary sibling is written before replacement. The SQLite repositories use the Xerial driver, initialize `complaints` and `complaint_events`, and index event lookup by ticket and time. They bind values in prepared statements, using SQLite upsert for ticket state and separate inserts for events. Try-with-resources closes connections, statements, and result sets. [2–4]

<!-- page -->
## Priority and Service Levels

`WeightedPriorityScorer` gives LOW, MEDIUM, HIGH, and CRITICAL tickets 20, 40, 60, and 90 points respectively. An unresolved ticket receives 10 more points after its deadline. This preserves the order of the selected priority levels while moving overdue work above other complaints at the same level. The table displays the selected label. The CSV includes the numeric score and its explanation.

`SlaService` adds 4, 24, 72, or 168 calendar hours for CRITICAL, HIGH, MEDIUM, or LOW. Their warning windows are 1, 4, 12, and 24 hours. The complaint table shows the deadline and marks overdue work. The details dialog displays the associated deadline state. For resolved tickets, a persisted resolution event is required for compliance. A timestamp before creation is excluded, as are missing historical events.

## Technician Recommendations and Activity

`TechnicianRecommendationService` ranks a category-to-specialty match first, fewer active assignments second, and technician ID last. The default matcher uses declared text specialties. A fallback can still be recommended by workload when a match is unavailable. The assignment dialog lists candidates in that order and lets the administrator select and confirm a technician.

Ticket events capture creation, assignment and reassignment, status changes, comments, progress notes, and resolution. Event retrieval orders by timestamp and event ID. `ComplaintDetailDialog` combines those persistent events with the current complaint. Older tickets can have incomplete history and no reliable resolution time.

## Analytics and Reporting

The Statistics tab counts each workflow state and the total in the administrator’s visible snapshot. The File menu exports complaint rows in their displayed order and offers deadline and technician summaries for administrators. Report calculations exclude unknown resolution outcomes from compliance denominators. The writer quotes commas, quotes, and newlines and protects formula-like text. Each export creates a new file and checks visibility before writing selected rows.

<!-- page -->
## Swing Interface and Student Views

`CampusFixFrame` uses a menu bar, tabbed navigation, standard buttons and bordered forms. `ComplaintTablePanel` pairs a sortable `JTable` with a read-only table model. The frame loads records and exports in the background, then updates Swing on the event-dispatch thread. Priority, status, and deadline labels use the same colors across all three roles. [1]

![Figure 5. Sign-in screen with blank fields](screenshots/simplified/01-login.png)

![Figure 6. Student table scoped to the signed-in demo account](screenshots/simplified/02-student-complaints.png)

<!-- page -->
## Complaint Intake and Administration

The complaint form collects the information required by the service. An administrator opens a complaint, assigns a technician from a standard dialog, or checks the status counts in a separate tab.

![Figure 7. Structured complaint creation form](screenshots/simplified/03-new-complaint.png)

![Figure 8. Administrator complaint queue](screenshots/simplified/04-administrator-complaints.png)

<!-- page -->
## Complaint Details and Technician Workflow

The details dialog shows the current status, selected priority, deadline, and history. The technician can switch between assigned complaints and completed complaints.

![Figure 9. Complaint details with a history table](screenshots/simplified/05-complaint-history.png)

![Figure 10. Assigned technician complaints](screenshots/simplified/08-technician-complaints.png)

<!-- page -->
## Assignment and Basic Statistics

The administrator selects a technician in the assignment dialog. The Statistics tab lists counts by status. All screenshots show the running application with isolated demo records.

![Figure 11. Technician assignment dialog](screenshots/simplified/06-assignment.png)

![Figure 12. Administrator statistics tab](screenshots/simplified/07-statistics.png)

<!-- page -->
## Testing and Results

### Method

The suite uses deterministic clocks for algorithm expectations and synthetic temporary repositories. `SmokeTest` invokes the history, operational logic, and reporting suites. Persistence tests construct new repository instances from the same temporary files or database. The Swing harness opens a real window, performs the three-role workflow with temporary records, and captures the resulting views.

### Verified Results

- Windows `test.bat` and Git Bash `bash test.sh` passed with JDK 21 and `--release 17`.
- File-backed checks passed for the three role workflows, rejected logins and unauthorized operations, reassignment, mandatory resolution notes, v1 compatibility, malformed events, and reopening saved records.
- Priority, SLA, recommendations, combined filtering, sorting, analytics, and CSV checks passed. Export tests verify protected text, scoped row order, and refusal to overwrite a file.
- Direct JDBC checks passed with Xerial 3.46.1.3 and SLF4J 2.0.16. A fresh SQLite file initialized both schemas. After creating, assigning, reassigning, and resolving a ticket, fresh repository instances recovered its final state and chronological history. The SQLite analytics fixture matched the file-backed expectations.
- The Swing harness submitted, assigned and resolved a new complaint, exported CSV through the menu, reopened a fresh file-backed workspace, and captured nine views. It also checked indicator colors, selected rows, and readable labels at the minimum window width.
- Maven execution was unavailable on the verification host. The offline scripts intentionally omit the optional driver and the JDBC-enabled run exercises it explicitly.

<!-- page -->
## Limitations

The repository targets one local application instance. The shared demo password, local data files, and role model suit coursework. Ticket and event writes are separate operations in both storage modes. A saved transition may therefore have an incomplete history if the following event write fails. Report exports use local calendar timestamps. SLAs run through nights and weekends, and older records may lack resolution evidence. The project has not been load-tested for concurrent independent processes.

## Conclusion and Future Work

CampusFix demonstrates Java OOP across the full maintenance lifecycle and offers two verified persistence implementations. Future work could add institutional sign-in, a transaction boundary for ticket and activity writes, configurable business-hour SLAs, and broader performance and GUI regression coverage.

## References

1. Oracle, Java SE 17 API, SwingWorker. https://docs.oracle.com/en/java/javase/17/docs/api/java.desktop/javax/swing/SwingWorker.html
2. Oracle, Java SE 17 API, PreparedStatement. https://docs.oracle.com/en/java/javase/17/docs/api/java.sql/java/sql/PreparedStatement.html
3. Xerial, SQLite JDBC driver. https://github.com/xerial/sqlite-jdbc
4. SQLite Documentation, UPSERT. https://www.sqlite.org/lang_upsert.html
5. CampusFix source and tests accompanying this report, under src/main/java and src/test/java.
