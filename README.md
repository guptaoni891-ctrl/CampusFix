# CampusFix

CampusFix is a Java Swing desktop application for campus maintenance complaints. Students submit and track complaints, administrators assign work and view statistics, and technicians update assigned jobs and record their resolutions. All three roles use the same priority, status, and deadline colors.

The project targets Java 17 and uses Swing, Java NIO, Java Preferences, and optional JDBC. `Student`, `Technician`, and `Administrator` extend `User` and supply their roles through `getRole()`. `ComplaintService` checks permissions and transitions before changing a `Complaint` or recording a `TicketEvent`. Repository interfaces let the service use either versioned files or SQLite.

## Download and run

Install a **JDK 17 or newer** and use a computer with a graphical desktop. Download and extract the source ZIP, or clone the submission branch.

~~~bash
git clone --branch codex/campusfix-simplification --single-branch https://github.com/guptaoni891-ctrl/CampusFix.git
cd CampusFix
~~~

Open a terminal in the folder containing this README and the run scripts. Set `JAVA_HOME` to that JDK if your terminal defaults to an older Java version. The scripts compile for Java 17 and launch in offline file mode with only the JDK.

**Windows PowerShell**

```powershell
.\run.bat
```

**macOS or Linux**

```bash
bash run.sh
```

The first launch on an empty store seeds six demo complaints. Complaint data is saved in `data/complaints.tsv` and history in `data/events.tsv`. Add `--empty` to the launch command to skip demo seeding for an empty repository.

## Using the workspace

Use the **Theme** selector in the upper right of the login screen or any dashboard to switch between **Light** and **Dark**. CampusFix applies the change immediately and remembers it for your next launch through Java Preferences. Light is the first-launch default.

Sign in to open your complaint queue. Use the left sidebar to switch views. Select a row for details and recorded activity. Students use **New complaint** to submit a ticket. Administrators use **Assign technician** and **Update status**. For technicians, selecting an assigned ticket shows **Start work** and selecting work in progress shows **Resolve complaint**.

In a complaint queue, **Search** matches ID, title, category, and location as you type. The administrator’s **Status** filter works alongside search. Click a column header to sort. **Clear filters** restores the full queue, and the count above the table shows how many complaints are visible. Refresh and theme changes keep the filters and sort order, along with any selection that remains visible.

Right-click a complaint or press **Shift+F10** on its selected row for details, **Copy complaint ID**, and any available workflow or evidence actions. Use **Ctrl+F** to focus search, **Ctrl+N** to open the student complaint form, **F5** to refresh, and **Enter** on a single selected row to open details. **Esc** dismisses dialogs. A student draft stays in place when switching pages and prompts before sign-out or window close.

CampusFix remembers the size, position, and maximized state of the sign-in and workspace windows separately through Java Preferences. If a saved position is outside the available displays, the app opens within the current desktop.

The **Activity timeline** in **View details** shows recorded actions newest first, with timestamps, actors or roles, and any recorded changes or notes. Original photograph counts appear on the creation entry. Repair notes and photograph counts appear on their resolution entries. Older complaints can have incomplete or empty activity.

In **New complaint**, students can use **Photographic Evidence** to attach up to three JPG, JPEG, or PNG images at 5 MB each. Click a thumbnail to preview it or **Remove** to take it out before submitting. Photographs are optional. The reporting student, administrators, and the assigned technician can open the thumbnails in **View details**.

If CampusFix finds a potential duplicate, **Cancel Submission** keeps the draft and selected photographs in the form. **Continue Anyway** saves a separate complaint. The warning describes the issue in general terms and shows its current status. For their own complaint, students also see the reference, location and category, and can select **View Complaint** before returning to the draft.

When resolving in-progress work, the assigned technician or an administrator enters the required **Resolution note**. They can also enter an optional **Repair note** and preview or remove up to three repair photos before saving. The same JPG, JPEG, PNG, and 5 MB limits apply. **View details** shows before-repair evidence and after-repair evidence grouped by completion time, with any repair notes. Use **Previous** and **Next** or **Alt+Left** and **Alt+Right** to browse a group of photographs. **Full preview** displays the decoded image at its available resolution.

### Review a resolution

The reporting student can open **View details** on a resolved complaint and choose **Confirm Resolution** to give a rating from 1 to 5 and an optional comment. Feedback is optional and accepted once per resolution cycle. **Reopen Complaint** requires a short reason and is available whether or not the student already confirmed the repair.

A reopened complaint returns to **Assigned** with its current technician, or to **Open** if it has no technician. Administrators can assign or reassign it through the usual workflow. The table and details mark the active complaint as **Reopened** until the next resolution. The activity history shows the reopening reason, student, and time. The reporting student and administrators can read the ratings and comments there.

The complaint keeps its original creation date and SLA deadline. While reopened, it can become overdue against that deadline. After another repair, SLA compliance uses that cycle’s recorded completion time. Previous completions, ratings, comments, and photos stay in history.

### Complaint storage and exports

CampusFix copies both kinds of photos to `data/attachments/<complaint-id>/` using generated filenames. It keeps original photo metadata with the complaint and repair photo metadata with the corresponding resolution event. Existing photos are classified as original evidence. Missing or unreadable images are marked unavailable. Image decoding is limited to 100 megapixels and 32,768 pixels per side.

In **All complaints**, use **Export CSV…** to save **All complaints**, **Filtered complaints**, or **Selected complaints**. Use Ctrl-click or Shift-click to select multiple rows. Export becomes available after the queue applies pending search and status changes. Filtered and selected exports follow the table’s sort order. The save dialog suggests `CampusFix_Complaints_YYYY-MM-DD.csv` using the local date and asks before replacing an existing file. Student and technician queue exports use the displayed rows. The status bar identifies the active store.

Complaint CSVs include complaint details, assignment, calculated priority and SLA, and recorded completion and resolution minutes when available. The attachment count covers original and repair photos. Administrators see the latest recorded feedback rating and the recorded reopening count. Missing history produces blank values where the result is unknown. The export omits student IDs, credentials, photo filenames and paths, and the photos themselves. Files use UTF-8, preserve multiline fields, and protect formula-like text for spreadsheet use.

### Administrator statistics

Open **Statistics** in the administrator sidebar. Choose **All time**, **Last 7 days**, **Last 30 days**, or **Last 90 days**. The shorter periods include today and the preceding 6, 29, or 89 calendar dates. Every metric, chart, table, and summary CSV uses complaints **created** in the selected period. The dashboard evaluates their current state when refreshed.

- **Active** includes Open, Assigned, and In progress. **Overdue active** counts those past their original SLA deadline. **Resolution rate** is the current Resolved count divided by the total, multiplied by 100.
- **Average resolution time** is the mean elapsed time from original creation to the recorded completion of the current resolved cycle. After a reopening, the complaint contributes again once it is resolved and that cycle has a valid completion. Earlier completions stay in history.
- **SLA compliance** divides on-time completions by completions with a valid timestamp and an applicable SLA deadline, then multiplies by 100. A completion exactly at the deadline qualifies. Rates and averages show **N/A** when their denominators are zero.
- **Average student rating** averages all submitted ratings for the selected complaints, including ratings from earlier resolution cycles. **Reopened** counts each complaint with recorded reopening activity once, regardless of its current status.

Horizontal bars show category and status counts. Technician workload uses current active assignments in the selected cohort. The submissions table lists calendar dates with recorded submissions and their daily counts. **Refresh** reloads the report, and the deadline and technician CSV buttons export summaries for the selected period.

`AnalyticsService` tallies enum values in `EnumMap` and uses `TreeMap.merge` to accumulate chronologically ordered daily counts. `Collectors.groupingBy` groups assigned complaints by technician ID. `Duration.between` measures each valid completion interval, and the service sums the intervals before dividing by their count. Swing renders the resulting snapshot after the background calculation finishes.

### How duplicate detection works

CampusFix first looks for open, assigned, or in-progress complaints in the same category and at the same location. Location comparison ignores capitalization, surrounding whitespace, and differences in punctuation used between words. The detector combines each complaint's title and description and counts each normalized word once. Jaccard similarity divides the number of shared words by the number of distinct words across both complaints. For example, six shared words out of nine gives a similarity of about 0.67. Empty word sets have zero similarity when compared with each other.

The highest score at or above 0.55 triggers the warning. The application uses the lower reference number to break a tie. The score measures word overlap. The threshold can be adjusted when constructing `DuplicateComplaintDetector`. Different wording or room names can hide a real duplicate, and two issues in the same area can share enough words to trigger a warning.

## Demo accounts

All demo accounts use the password `demo123`.

| Role | Username |
|---|---|
| Administrator | `admin` |
| Student | `student` or `student2` |
| Technician | `tech` or `tech2` |

These are coursework demo accounts. Use fictional complaint data.

1. Sign in as **student**, select **New complaint**, and submit a fictional maintenance issue.
2. Sign out, sign in as **admin**, and assign the new complaint to **Samir Patel**. Open **Statistics** to see the demo data.
3. Sign out, sign in as **tech**, and select the assigned complaint. Click **Start work**, then **Resolve complaint**, and enter a resolution note.
4. Sign back in as **student** and open **View details** to see the activity timeline and confirm or reopen the resolution.

## Optional SQLite mode

With Maven and JDK 17 or newer, run `mvn compile exec:java`. Maven supplies the SQLite JDBC driver. Check for **SQLite / JDBC** in the workspace status bar. SQLite uses `data/campusfix.db` and the app falls back to local files if SQLite is unavailable. Each mode has its own data store.

SQLite saves each complaint creation, assignment, status change, resolution, or reopening with its history event in one transaction. File mode replaces the complaint and history files separately and reports partial saves. A failed reopening history write triggers an attempt to restore the resolved state. A failed resolution history write leaves the saved status and discards unrecorded repair copies. Feedback uses the event store in both modes. The file stores still read v1 records, and SQLite adds columns to older schemas as needed.

## Run the tests

On Windows use `.\test.bat`. On macOS or Linux use `bash test.sh`. For SQLite integration checks, use `mvn test`. The tests use temporary stores.

See the [verification record](reports/REPORT_VERIFICATION.md) for the tested workflows and environments.

## Limitations

CampusFix is a single-instance desktop application with configured demo accounts. Students and administrators see updates when they sign in or refresh their queue. User-facing notifications, institutional sign-in, and synchronization across computers are outside the application’s scope. File records are Base64-encoded and both stores keep images as local files. Use synthetic data for demonstrations and submission screenshots.

## Submission materials

- [Academic report for GitHub](reports/CampusFix_Final_Project_Report_Public.pdf)
- [UML, architecture, and database diagrams](reports/diagrams)
- [Verification record](reports/REPORT_VERIFICATION.md)

The complete academic report with student details is submitted separately through the university LMS.
