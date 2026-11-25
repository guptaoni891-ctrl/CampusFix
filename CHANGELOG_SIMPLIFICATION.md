# CampusFix simplification changelog

## Baseline audit

The Windows suite passed on `main` at `afb35f3`. The backup branch `codex/campusfix-before-simplification` points to that revision. Changes are on `codex/campusfix-simplification`.

The project already used a Swing frame over model, service, repository and CSV layers. `User` and its subclasses demonstrate inheritance and overriding. Repository interfaces show interchangeable storage. The service owns role and workflow checks. The JDK-only launch needs no external dependencies. The existing Maven configuration supplies Xerial JDBC and SLF4J for SQLite mode. Versioned file rows and the two SQLite tables store complaint state and events separately.

The main complexity was the presentation. Its 18 UI files included a custom sidebar, chart components, summary cards, status graphics, renderers and a multi-criteria filter panel. Priority ranking combined category, age, deadline and workflow even though users already selected a priority.

## Changes and reasons

| Area | Change | Reason |
| --- | --- | --- |
| Workspace | Replaced the dashboard and decorative UI classes with a frame, a reusable table and a history dialog. Navigation uses a standard menu bar and tabs. | Forms, tables and dialogs are easier to follow in a classroom demo. |
| Administrator view | Replaced charts and the technician performance page with a status-count tab and a standard assignment dialog. | Counts cover the main questions. Detailed deadline and technician CSV summaries remain available. |
| Filtering | Removed the desktop multi-criteria filter panel. Standard table headers sort the current queue. | The interface has fewer controls. The existing query API remains available to service callers. |
| History | Replaced the timeline and progress rail with a read-only event table and full-note area. | Readers can see the underlying events without custom graphics. |
| Priority | Replaced four weighted components with the selected level and ten points for unfinished work past its deadline. | The selected priority stays dominant. Stored severity names require no migration. |
| Deadlines | The table shows a date and marks overdue work. The details dialog shows the deadline result. | The main view answers when work is due. Historical outcomes and summary exports reuse the same policy. |
| Recommendations | Ordinary loops count active assignments and build the options. Ordering remains specialty, workload and ID. | The ranking is easy to trace. The administrator confirms the assignment. |
| Service boundary | The frame refreshes explicitly after successful actions. A worker handles storage reads, writes and exports. | The execution path is easier to explain. The existing service and repository interfaces remain available. |
| Permissions and storage | Preserved role checks, transitions, resolution notes, stored event history, both v1 formats, SQLite schema, and CSV safeguards. | These behaviors protect records and demonstrate the assessed Java concepts. |
| Verification and coursework | Added priority boundary cases and expanded the GUI harness. Updated the diagrams, report and demo script. Added a source guide, execution flow, OOP concept map and 67 viva answers. | Each teaching example and screen matches the working version. |

## Verification and limitations

The Windows and Git Bash suites passed. The cached JDBC driver verified SQLite schema initialization, workflow, history after reopening and parity with file-backed analytics. The Swing harness signed in to all three roles, rejected a blank submission, submitted and assigned a complaint, resolved it, exported CSV, and reopened a file-backed workspace. It captured nine current screens. Maven was unavailable. The production complaint file matched its baseline SHA-256 and the production event and database files were absent.

CampusFix remains a single-process classroom application with demo credentials. Separate complaint and event writes can partially succeed, and some legacy tickets lack resolution events.
