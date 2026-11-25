# OOP concept map

Paths below are relative to `src/main/java/com/campusfix`.

| Concept | File and class | Method or member | What it does |
| --- | --- | --- | --- |
| Classes and objects | `model/Complaint.java`, `Complaint` | `Complaint(...)` | Each submitted ticket is a separate instance with its own ID, location and current status. |
| Constructors | `service/ComplaintService.java`, `ComplaintService` | `ComplaintService(repository, eventRepository, directory, scorer)` | Supplies working dependencies before the service can manage a ticket. |
| Inheritance | `model/Student.java`, `Administrator.java`, `Technician.java` | Subclass constructors call `super(...)` | Reuses the common identity fields and getters in `User`. |
| Encapsulation | `model/Complaint.java`, `Complaint` | Private `status`; `getStatus()`, `moveTo()`, `copy()` | Controls mutation through methods and lets repositories return a copy. |
| Abstraction | `model/User.java`, `User` | `getRole()` | Defines the shared account contract and leaves each role to its subtype. |
| Polymorphism | `service/ComplaintService.java`, `ComplaintService` | `create()` calls `repository.save()` | The same call goes to a file or SQLite implementation. |
| Interfaces | `persistence/TicketRepository.java`, `TicketRepository` | `findAll()`, `nextId()`, `save()`, `mode()` | Defines what a complaint store must support without exposing its representation. |
| Method overriding | `model/Technician.java`, `Technician` | `getRole()` | Supplies `Role.TECHNICIAN` when a caller handles the object as a `User`. |
| Exception handling | `service/ComplaintService.java`, `ComplaintService` and `ui/CampusFixFrame.java` | `changeStatus()`, `runTask()` | Throws a clear validation error and displays it after the worker completes. |
| File handling | `persistence/FileTicketRepository.java`, `FileTicketRepository` | `load()`, `save()` | Decodes v1 rows, writes a temporary replacement, and moves it into place. |
| Collections | `service/AnalyticsService.java`, `AnalyticsService` | `countByStatus()` | Uses a map with one key per status and counts a list of authorized complaints. |
| Swing GUI | `ui/CampusFixFrame.java`, `CampusFixFrame` | `showLogin()`, `showWorkspace()` | Builds a login form, menu, tabs, and role-specific controls. |
| Event handling | `ui/CampusFixFrame.java`, `CampusFixFrame` | `complaintForm()` | Registers a button action listener that reads the fields and starts a save. |
| JDBC and SQLite | `persistence/SqliteTicketRepository.java`, `SqliteTicketRepository` | Constructor, `findAll()`, `save()` | Initializes the complaints table, reads a `ResultSet`, and writes using bound parameters. |
