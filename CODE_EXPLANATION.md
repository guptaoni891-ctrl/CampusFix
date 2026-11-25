# CampusFix source guide

Read `CampusFixApp` first, then `CampusFixFrame`, `ComplaintService`, `Complaint`, and one repository. Those five files trace a submission from the window to storage. Names below correspond to Java files under `src/main/java/com/campusfix`. Record components have matching accessors and are initialized by the record constructor.

## Entry point and model

| File and type | State and construction | Methods and relationships |
| --- | --- | --- |
| `CampusFixApp.java` | Utility class with a private constructor | `main()` wires concrete stores to interface references, seeds demo data, then creates the frame on the Swing thread. |
| `User.java` | Abstract class with private ID, name and username. The protected constructor sets them. | Getters expose identity. `getRole()` is abstract. `getDisplayName()` calls the subtype’s override. |
| `Student.java` | Constructor forwards identity to `User`. | Overrides `getRole()` with `STUDENT`. An ownership check matches its ID to the complaint. |
| `Administrator.java` | Constructor forwards identity to `User`. | Overrides `getRole()` with `ADMIN`. The service permits assignment and broader access. |
| `Technician.java` | Extends `User` and adds a private specialty. | `getSpecialty()` supports recommendations. `getRole()` and `toString()` supply the role and combo-box label. |
| `Complaint.java` | Constructor initializes ID, reporter ID, content, category, severity, timestamps, status and assignee ID. | Getters read fields. `assignTo()` changes the assignee and moves an open ticket to assigned. `moveTo()` applies a service-approved status. `copy()` produces a separate object for callers. |
| `TicketEvent.java` | Immutable event ID, complaint ID, actor ID, type, timestamp and note. Constructor checks IDs and required fields. | Getters expose values. The complaint ID links an event to its ticket. |
| `Category.java`, `Severity.java` | Enums describe the allowed categories and priority levels. No custom fields or constructors. | `values()` fills the form and `valueOf()` reads stored names. |
| `Status.java`, `Role.java` | Enums represent four workflow states and three roles. No custom fields or constructors. | Named constants are compared in the service. Status names also travel through persistence and the table. |
| `TicketEventType.java` | Enum for creation, assignment, reassignment, status change, comments, progress and resolution. | Stores a stable event kind and distinguishes resolution evidence from other activity. |

## Services

| File and type | State and construction | Methods and relationships |
| --- | --- | --- |
| `ComplaintService.java` | Constructor injects complaint and event repositories, directory and scorer. A clock-aware overload supports deterministic tests. | `visibleTo()`, `get()`, and `eventsFor()` enforce visibility. `create()`, `assign()`, `changeStatus()`, `addComment()`, and `addProgressNote()` validate and persist work. `slaFor()` and `priorityFor()` delegate calculations. |
| `UserDirectory.java` | Holds an immutable list of demo accounts. Constructor accepts a supplied list for tests. | `login()` validates the demo password and looks up the username. `byId()` resolves IDs and `technicians()` returns technician objects. |
| `DemoSeeder.java` | Utility class. | `seedIfEmpty()` creates samples through the same service as the UI. |
| `ValidationException.java` | An unchecked exception whose constructor accepts an explanation. | Service throws it for invalid fields, role restrictions and workflow rules. Swing shows the message. |
| `PriorityScorer.java` | Interface with no state or constructor. | `score()` is the calculation contract. Default `assess()` provides an explained result for alternate scorers. |
| `WeightedPriorityScorer.java` | Uses a `SlaPolicy` from its constructor. | `assess()` selects 20, 40, 60 or 90 points and adds 10 when unfinished work is past deadline. `score()` extracts the number. The service and CSV share this rule. |
| `PriorityAssessment.java` | Immutable score, component fields and explanation. | Accessors supply report values. `compareTo()` compares the score. Category and age components stay zero in the current rule. |
| `SlaPolicy.java`, `StandardSlaPolicy.java` | Interface and default stateless implementation. | `targetFor()` maps priority to a duration. `dueSoonWindowFor()` supplies warning windows retained for assessment and reporting. |
| `SlaService.java` | Constructor receives policy and clock. | `deadlineFor()` adds the target to creation time. `assess()` compares that deadline with the clock or recorded resolution time. |
| `SlaAssessment.java`, `SlaStatus.java` | Record with deadline, remaining duration, status and recorded resolution time. Enum names the outcomes. | Record accessors and display helpers pass a consistent result to the UI and CSV. Unknown resolution history is represented explicitly. |
| `TechnicianRecommendationService.java` | Constructor receives repository, directory and matcher. | `recommendationsFor()` counts unresolved assignments in a map. It sorts matches first, lower workload second, and ID last. The administrator confirms a selection. |
| `SpecializationMatcher.java`, `KeywordSpecializationMatcher.java` | Interface and implementation with a category-to-keywords map. | `matchScore()` checks the technician’s specialty text against the category. `explanation()` describes a match or fallback. |
| `TechnicianRecommendation.java` | Record with technician, workload, match score, and explanation. | Accessors supply the ranked option. `isSpecialtyMatch()` indicates whether a match was found. |
| `ComplaintQueryService.java` | Constructor receives the complaint service. | `query()` starts with authorized records. `apply()` filters, sorts, and copies them for reports. The desktop table uses ordinary header sorting. |
| `ComplaintFilter.java`, `ComplaintSort.java` | Record of optional filters and enum of orderings. | Filter constructor rejects reversed date ranges. `none()` describes an unfiltered query. The enum names fields the query service can sort on. |
| `AnalyticsService.java` | Constructor receives complaint service, query service and directory. | `countByStatus()` powers the Statistics tab. `analyze()` builds detailed figures for CSV summaries from authorized records. |
| `AnalyticsSnapshot.java`, `TechnicianPerformance.java` | Immutable records with aggregate counts, measured durations and SLA outcomes, or technician workload and completion data. | Accessors let exporters read the result. `AnalyticsSnapshot.count()` returns a count by workflow status. |
| `ReportService.java`, `ReportType.java` | Service is constructed with complaint, query and analytics services. Enum identifies complaint and summary reports. | `exportVisibleSelection()` rechecks access and keeps displayed order. `export()` handles report kinds and restricts summaries to an administrator. |
| `TicketListener.java` | Functional interface retained for callers of the service API. | `onTicketChanged()` can receive a copy of an updated ticket. The current frame refreshes explicitly after actions. |

## Storage and CSV

| File and type | State and construction | Methods and relationships |
| --- | --- | --- |
| `TicketRepository.java` | Interface for complaint storage. | `findAll()`, `nextId()`, `save()`, and `mode()` let the service work with either backend. |
| `TicketEventRepository.java` | Separate interface for event storage. | `findByComplaintId()`, `nextId()`, and `save()` keep an append-only history separate from mutable ticket state. |
| `FileTicketRepository.java` | File path and ID-keyed complaint map. Constructor loads rows. | `findAll()` returns copies. `save()` writes a complete v1 replacement and refreshes the map after moving it into place. |
| `FileTicketEventRepository.java` | File path and event map. Constructor loads and validates stored events. | `findByComplaintId()` returns ordered history. `save()` checks for duplicate IDs and writes a seven-field v1 replacement. |
| `SqliteTicketRepository.java` | Constructor builds a JDBC URL and initializes the complaints table. | `findAll()` maps SQL rows back to objects. `nextId()` reads the current maximum. `save()` inserts or updates by ID with bound parameters. |
| `SqliteTicketEventRepository.java` | Constructor establishes the same database path and creates the event table and index. | Reads by complaint ID and order. Inserts one event at a time through JDBC. |
| `InMemoryTicketEventRepository.java` | Stores events in a map for callers of the lightweight service constructor. | Implements the same event interface in memory. Its lifetime is the running process. |
| `CsvExporter.java` | Utility class with a timestamp formatter. | Complaint and summary export methods write UTF-8 CSV, protect formula-like text, quote multi-line fields, and create a new file. |

## Swing

| File and type | State and construction | Methods and relationships |
| --- | --- | --- |
| `CampusFixFrame.java` | A `JFrame` holding services, the signed-in user, tabs, tables and a busy flag. | `showLogin()` and `showWorkspace()` build the forms. `assign()`, `advance()`, and `export()` collect input and call services. `runTask()` uses `SwingWorker` to keep the window responsive. |
| `ComplaintTablePanel.java` | A `JPanel` with a row snapshot, standard `JTable`, table model and buttons. | `showRows()` replaces the snapshot. `action()` converts the view row into the model row before operating on a sorted table. `visibleIds()` returns the displayed order for CSV. |
| `ComplaintDetailDialog.java` | Utility class with a `Details` record containing a complaint, deadline result and event list. | `show()` displays the history table and returns a note from the reader if entered. The frame saves it through the service. |

## Verification entry points

`SmokeTest.main()` runs basic workflow and storage checks, then invokes `TicketEventTest.run()`, `OperationalIntelligenceTest.run()`, and `AnalyticsReportingTest.run()`. `CaptureScreens.main()` opens real Swing windows with a temporary store and exercises the workflow before saving screenshots. None of these tests needs the project’s production data.
