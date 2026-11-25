# CampusFix viva questions

## Java fundamentals

1. **What starts the app?** `CampusFixApp.main(String[] args)` builds repositories and services, then schedules Swing window creation.
2. **What is a class? What is an object?** `Complaint` defines ticket state and behavior. A complaint with ID 1007 is one object of that class.
3. **What does a constructor do?** It initializes a new object. `ComplaintService` receives a repository, event repository, user directory and scorer before it can process an action.
4. **Why is the entry point static?** The JVM can call `main()` without first creating a `CampusFixApp` object.
5. **How is text equality checked?** `UserDirectory.login()` compares the username with `equalsIgnoreCase` and the demo password with `equals`.
6. **What does final mean on a field?** It allows one assignment to the field. A final reference does not make the object it points at immutable.
7. **What is an enum in this project?** `Status` defines `OPEN`, `ASSIGNED`, `IN_PROGRESS` and `RESOLVED`. A ticket uses one of these typed values.
8. **Why use LocalDateTime?** Creation, updates, events and deadlines can be calculated and compared using Java’s date/time types.
9. **What is a record?** A Java value carrier with generated accessors and a constructor. `SlaAssessment` groups a deadline, result and related timing data.
10. **Why compile with --release 17?** It targets Java 17 language features, API and bytecode even when the build runs on JDK 21.

## OOP and architecture

11. **Which class is abstract?** `User` defines shared identity and requires each concrete subtype to supply `getRole()`.
12. **Which types inherit User?** `Student`, `Administrator` and `Technician`. `Technician` adds a specialty.
13. **What is method overriding?** A subtype supplies its implementation of a method. `Technician.getRole()` returns `Role.TECHNICIAN`.
14. **When does dynamic dispatch occur?** If a `User` reference holds a `Technician`, calling `getRole()` invokes the technician implementation.
15. **What is method overloading?** Methods have the same name but different parameters. `ComplaintService.changeStatus()` has variants with and without a resolution note.
16. **Where is encapsulation used?** `Complaint` makes fields private. `assignTo()` and `moveTo()` update modeled state while callers use getters.
17. **Where is an object intentionally immutable?** `TicketEvent` stores final fields initialized by its constructor and exposes getters without mutators.
18. **Why return a copy of a complaint?** A caller can look at or change a copy without silently changing the repository’s in-memory value.
19. **What does TicketRepository abstract away?** It hides whether `findAll()`, `nextId()` and `save()` work with a local file or SQL.
20. **How do the repositories show polymorphism?** `ComplaintService` holds a `TicketRepository` reference. The selected implementation handles each method call.
21. **Why have a separate event repository?** The current state changes. The event history grows as separate records with their own IDs and timestamps.
22. **What is constructor injection here?** The caller supplies the actual repository, event repository and scorer to `ComplaintService`.
23. **Why inject a Clock?** Tests can fix a time and predict the exact deadline and remaining time.
24. **Where is composition used?** The frame contains services and Swing widgets. The complaint service contains repository references and helpers.
25. **Why separate the UI and service?** The window collects input. The service enforces the same rules whether invoked by Swing, the demo seeder or a test.

## Workflow and collections

26. **How does submission begin?** A student supplies title, description, location, category and priority. `ComplaintService.create()` validates the fields and creates an `OPEN` ticket.
27. **Who may assign work?** An administrator may assign eligible tickets to a technician registered in `UserDirectory`.
28. **Can a student view another student’s ticket?** The service compares the ticket’s student ID with the signed-in student ID and rejects a mismatch.
29. **How does a technician see a ticket?** Their ID must match the current assignee ID. This applies to both the list and direct history access.
30. **What happens when work is reassigned?** The service stores the new assignee and adds a reassignment event. An in-progress ticket stays in progress.
31. **What are the permitted transitions?** Creation gives OPEN, assignment gives ASSIGNED, and authorized updates advance to IN_PROGRESS then RESOLVED.
32. **Can a technician resolve an assigned ticket immediately?** The transition rules require IN_PROGRESS first. Resolution also requires a valid note.
33. **Where does the technician’s final note go?** It is stored in the `TICKET_RESOLVED` event and can be read in the history table.
34. **Can students add comments?** Yes. `addComment()` first checks that they can view the ticket.
35. **Which collection holds complaint rows in the file repository?** A `LinkedHashMap` uses the complaint ID as the key and keeps a predictable iteration order.
36. **How are status totals calculated?** `AnalyticsService.countByStatus()` starts a count for each `Status` and increments it once per visible complaint.
37. **How is priority calculated?** The selected levels contribute 20, 40, 60 or 90 points. An unresolved ticket gets 10 more when past its deadline.
38. **What happens at the exact deadline?** `now.isAfter(deadline)` is false, so the score receives no late bonus at that instant.
39. **How is a deadline calculated?** `SlaService.deadlineFor()` adds the configured duration to the creation time. Critical, high, medium and low get 4, 24, 72 and 168 hours.
40. **How are technicians ordered?** The service counts active assignments in a map. It sorts by specialty match, lower workload and then technician ID.
41. **How are older resolved tickets handled?** A ticket without a trustworthy resolution event has an unknown outcome for deadline reporting.
42. **What does the Statistics tab show?** Counts for each workflow status and the total in the administrator’s visible snapshot.

## Swing and exceptions

43. **What are the main Swing containers?** `CampusFixFrame` is a `JFrame`. It holds panels and a `JTabbedPane` to switch between role views.
44. **How does a button react to a click?** An `ActionListener` registered with `addActionListener()` reads input and calls a frame method.
45. **What is the event-dispatch thread?** Swing’s thread for input handling and component updates. The entry point schedules window creation on it.
46. **Why use SwingWorker?** `doInBackground()` runs repository access, saves or exports. `done()` updates the GUI or presents an error.
47. **What does the table model do?** It exposes the row count, column names and cell values to `JTable`, leaving rendering to Swing.
48. **Why convert a JTable row index?** After a column sort, a visible row can correspond to another position in the underlying model.
49. **Why does the service validate if the button is hidden?** A method could be called directly. Authorization belongs with the operation.
50. **What is ValidationException?** An unchecked exception with a readable message for invalid input, access or workflow.
51. **What is ExecutionException here?** It wraps a failure from a background worker. The UI displays its underlying cause.
52. **What does try-with-resources accomplish?** It closes readers, writers, JDBC connections and statements on success and failure.

## Files, SQL and verification

53. **What data is stored in offline mode?** Complaint state is in `complaints.tsv` and ticket activity is in `events.tsv`.
54. **Why Base64 encode fields?** It preserves text with tabs, newlines and other characters while each stored field remains a single TSV token.
55. **What does the v1 marker mean?** The row uses the expected layout. Complaints have 12 fields and events have seven, including the version.
56. **How does file mode reduce data-loss risk?** It writes a temporary sibling file, closes it, and replaces the destination with a complete copy.
57. **Can saving a complaint and its event partly succeed?** Yes. The separate saves can fail between writes, and `ComplaintService` reports when only the complaint was saved.
58. **What is SQLite?** An embedded SQL database that stores its data in a local file. This app connects to it through the Xerial JDBC driver.
59. **What does a JDBC prepared statement do?** It takes an SQL template and binds the ticket’s values separately before executing it.
60. **How are existing SQL records updated?** The complaint save uses an INSERT with `ON CONFLICT(id) DO UPDATE` to maintain the state at the same ID.
61. **What is a ResultSet?** A cursor over the query’s rows. The code loops through it and reconstructs Java objects.
62. **What do the two SQLite tables store?** `complaints` keeps current state, and `complaint_events` stores separate history rows addressed by complaint ID.
63. **How do we know data survives reopening?** The integration test creates and changes a ticket, reconstructs both SQLite repositories, then checks the resolved state and event order.
64. **What protects CSV exports?** The exporter quotes fields, doubles quotes and neutralizes formula prefixes. It creates a new file and the report service rechecks visibility.
65. **How do we run the tests?** `test.bat` or `test.sh` builds all Java sources and runs `SmokeTest`. With the driver on the classpath, the suite also runs SQLite checks.
66. **Why do the tests create temporary repositories?** The tests can write, reload and clean up fixtures safely without touching submissions in the project’s data directory.
67. **What is a realistic limitation?** The app uses local demo accounts and is designed for a single running application. Multi-process ID allocation and cross-store transactions would need more design.

## Read these examples aloud

The selected table row is a view index. Convert it before looking up a ticket. From `ComplaintTablePanel.action()`:

```java
int row = table.getSelectedRow();
if (row >= 0) onClick.accept(rows.get(table.convertRowIndexToModel(row)).complaint());
```

A deadline bonus applies to unfinished work after the deadline. From `WeightedPriorityScorer.assess()`:

```java
int bonus = 0;
if (complaint.getStatus() != Status.RESOLVED && now.isAfter(deadline)) bonus = 10;
int total = severityPoints + bonus;
```
