# Eight minute CampusFix demonstration

Use an isolated demo checkout, a JDK 17 or newer, and a fresh export filename. Run the test suite and launch the app before starting the timer. Every demo account uses `demo123`.

| Time | Presenter | Actions and explanation |
| --- | --- | --- |
| 0:00–1:45 | Member 1 | Sign in as `student`. Show **My complaints** and explain why the service checks ownership. In **New complaint**, enter “Workshop lamp failed”, “Workshop Room 5”, ELECTRICAL, HIGH, and “The workbench lamp does not turn on.” Submit, read the ID, and show OPEN. Explain that this row is one `Complaint` object. |
| 1:45–3:45 | Member 2 | Use **File → Sign out**, then sign in as `admin`. Select the new ID in **All complaints**. Open **Assign technician**, pick `Samir Patel` and confirm. Open **View details** and show the deadline and assignment event. Explain `User` inheritance and why the service checks the administrator role. |
| 3:45–5:45 | Member 3 | Sign out and sign in as `tech`. Select the ticket in **Assigned complaints**. Click **Update status**, then use **View details → Add progress note**. Click **Update status** again and enter “Replaced the lamp and tested it successfully.” Show the ticket in **Completed complaints** and select the resolution event to read its note. |
| 5:45–8:00 | Member 4 | Return as `admin`. Show **Statistics**, then go back to **All complaints** and use **File → Export visible complaints…**. Explain `TicketRepository.save()`, the interchangeable file and SQLite classes, and prepared statements. Restart with the same demo directory and mode and verify the recorded ID and status. |

For a short rehearsal, use the seeded in-progress ticket 1001 assigned to `tech`. For an offline demo, start with `run.bat` and explain the separately tested SQLite backend. For a SQLite demo, use `mvn compile exec:java` with dependencies already available and check the storage status at the bottom of the window.
