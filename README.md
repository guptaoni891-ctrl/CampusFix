# CampusFix

CampusFix is a Java Swing desktop application for campus maintenance complaints. Students submit and track complaints, administrators assign work and view statistics, and technicians update assigned jobs and record their resolutions. All three roles use the same priority, status, and deadline colors.

## Download and run

If you already have the simplified checkout, open a terminal in its project folder. For a fresh checkout, use this branch of the GitHub repository.

```bash
git clone --branch codex/campusfix-simplification https://github.com/guptaoni891-ctrl/CampusFix.git
cd CampusFix
```

Install a **JDK 17 or newer**. Set `JAVA_HOME` to that JDK if your terminal defaults to an older Java version. The scripts compile for Java 17 and launch in offline file mode.

**Windows PowerShell**

```powershell
.\run.bat
```

**macOS or Linux**

```bash
bash run.sh
```

The first launch seeds six demo complaints. Complaint data is saved in `data/complaints.tsv` and history in `data/events.tsv`. Add `--empty` to the launch command to skip demo seeding for an empty repository.

## Demo accounts

All demo accounts use the password `demo123`.

| Role | Username |
|---|---|
| Administrator | `admin` |
| Student | `student` or `student2` |
| Technician | `tech` or `tech2` |

These are coursework demo accounts. Use fictional complaint data.

## Optional SQLite mode

With Maven and JDK 17 or newer, run `mvn compile exec:java`. Maven supplies the SQLite JDBC driver. Check for **SQLite / JDBC** in the workspace status bar. SQLite uses `data/campusfix.db` and the app falls back to local files if SQLite is unavailable. Each mode has its own data store.

## Run the tests

On Windows use `.\test.bat`. On macOS or Linux use `bash test.sh`. For SQLite integration checks, use `mvn test`. The tests use temporary stores.

## Submission materials

- [Printable report](docs/CampusFix_Final_Report.pdf) and [editable report](docs/CampusFix_Final_Report.docx)
- [UML and architecture diagrams](docs/diagrams)
- [Application screenshots](docs/screenshots/simplified)

Fill in the team and course details in the editable report before exporting your submission PDF.
