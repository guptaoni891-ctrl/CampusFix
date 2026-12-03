# CampusFix submission verification

Verified on 2 December 2026 on Windows 11 with Eclipse Temurin JDK 21.0.13. Both launchers for the tests compiled the main and test sources with `--release 17`. The tests used temporary stores and synthetic data.

| Check | Result |
|---|---|
| `test.bat` | Passed compilation and the complete offline `SmokeTest`. |
| `bash test.sh` in Git Bash | Passed compilation and the complete offline `SmokeTest`. |
| `SmokeTest` with SQLite JDBC 3.46.1.3 and SLF4J 2.0.16 | Passed all JDBC checks, including legacy migration, transactional rollback, foreign keys, timestamp validation, analytics parity, and reload of evidence and feedback after reopening. |
| `CaptureScreens` | Passed the live Swing workflow for all three roles, including duplicate warning privacy, draft preservation, reassignment visibility, photos, repair, feedback, reopening, CSV export, search, sorting, row actions, light and dark themes, and placement after relaunch. |

Maven execution, native macOS and Linux execution, a JDK 17 runtime, and performance benchmarking were outside this verification. The offline scripts skip driver-dependent checks. The separate JDBC run passed those checks.

## Report checks

The academic Word report and the PDF exported from it contain 26 A4 pages, a 125-word abstract, and a table of contents with 29 verified page references. The main text uses Times New Roman at 12 pt, the headings use bold Times New Roman at 14 pt, and the line spacing is 1.15. Every exported page was inspected. The 17 selectable Java excerpts were compared line by line with the current source. The report includes six diagrams, 13 genuine Swing screenshots, and 16 test cases drawn from the executed suites. The screenshot harness uses a fixed clock, synthetic complaints, and illustrative lamp images for its attachment controls.

The confirmed cover details and title, author, and subject metadata were checked in both formats.

The GitHub PDF preserves the report body and omits student names and university IDs from the cover and metadata. The full PDF is provided for LMS submission.

## Final submission checks, 3 December 2026

On Windows 11 with Temurin JDK 21.0.13, `test.bat` and `bash test.sh` in Git Bash passed the offline suite. Maven 3.9.11 ran `mvn test` successfully, including the SQLite workflow, migration, rollback, and reload checks. The Swing acceptance harness passed student submission, administrator assignment and export, technician resolution, evidence previews, duplicate warnings, feedback and reopening, themes, and keyboard controls using synthetic data.
