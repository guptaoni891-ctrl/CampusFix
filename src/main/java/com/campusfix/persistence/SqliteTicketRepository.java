package com.campusfix.persistence;
import com.campusfix.model.*;
import java.nio.file.*;
import java.sql.*;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.*;
public final class SqliteTicketRepository implements TicketRepository {
    private final String jdbcUrl;
    public SqliteTicketRepository(Path file){
        try{
            Files.createDirectories(file.toAbsolutePath().getParent());
            // Driver is supplied by Maven; keep the rest of the app runnable without Maven using file mode.
            Class.forName("org.sqlite.JDBC");
            jdbcUrl="jdbc:sqlite:"+file.toAbsolutePath().normalize();
            try(Connection c=DriverManager.getConnection(jdbcUrl);Statement st=c.createStatement()){
                st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS complaints (
                      id INTEGER PRIMARY KEY, student_id TEXT NOT NULL, title TEXT NOT NULL,
                      description TEXT NOT NULL, location TEXT NOT NULL, category TEXT NOT NULL,
                      severity TEXT NOT NULL, created_at TEXT NOT NULL, status TEXT NOT NULL,
                      technician_id TEXT, updated_at TEXT NOT NULL, attachments TEXT NOT NULL DEFAULT '')
                    """);
                boolean hasAttachments;
                try (ResultSet columns = st.executeQuery("SELECT name FROM pragma_table_info('complaints') WHERE name = 'attachments'")) {
                    hasAttachments = columns.next();
                }
                if (!hasAttachments) {
                    st.executeUpdate("ALTER TABLE complaints ADD COLUMN attachments TEXT NOT NULL DEFAULT ''");
                }
            }
        }catch(Exception e){throw new IllegalStateException("SQLite unavailable: "+e.getMessage(),e);}
    }
    @Override public synchronized List<Complaint> findAll(){
        List<Complaint> result=new ArrayList<>();
        try(Connection c=DriverManager.getConnection(jdbcUrl);PreparedStatement st=c.prepareStatement("SELECT * FROM complaints ORDER BY id DESC");ResultSet rs=st.executeQuery()){
            while (rs.next()) result.add(readComplaint(rs));
        }catch(SQLException e){throw new IllegalStateException("Database read error",e);}
        return List.copyOf(result);
    }

    @Override
    public synchronized Optional<Complaint> findById(int id) {
        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM complaints WHERE id = ?")) {
            statement.setInt(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(readComplaint(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Database read error for complaint #" + id, exception);
        }
    }

    private static Complaint readComplaint(ResultSet row) throws SQLException {
        int id = row.getInt("id");
        try {
            return new Complaint(id, row.getString("student_id"), row.getString("title"),
                row.getString("description"), row.getString("location"), Category.valueOf(row.getString("category")),
                Severity.valueOf(row.getString("severity")), LocalDateTime.parse(row.getString("created_at")),
                Status.valueOf(row.getString("status")), row.getString("technician_id"),
                LocalDateTime.parse(row.getString("updated_at")),
                AttachmentMetadata.decode(id, row.getString("attachments")));
        } catch (DateTimeException | IllegalArgumentException | NullPointerException exception) {
            throw new IllegalStateException("Invalid stored record for complaint #" + id, exception);
        }
    }
    @Override public synchronized int nextId(){
        try(Connection c=DriverManager.getConnection(jdbcUrl);Statement st=c.createStatement();ResultSet rs=st.executeQuery("SELECT COALESCE(MAX(id),1000)+1 FROM complaints")){
            return rs.next()?rs.getInt(1):1001;
        }catch(SQLException e){throw new IllegalStateException("Database ID error",e);}
    }
    @Override public synchronized void save(Complaint t){
        try (Connection connection = DriverManager.getConnection(jdbcUrl)) {
            write(connection, t);
        } catch (SQLException exception) {
            throw new IllegalStateException("Database write error", exception);
        }
    }

    @Override
    public synchronized void saveWithActivity(Complaint ticket, TicketEvent event, TicketEventRepository events) {
        if (!(events instanceof SqliteTicketEventRepository sqliteEvents) || !sqliteEvents.usesDatabase(jdbcUrl)) {
            TicketRepository.super.saveWithActivity(ticket, event, events);
            return;
        }
        saveWithEvent(ticket, event, "Database complaint and activity write error");
    }

    @Override
    public synchronized void saveResolution(Complaint ticket, TicketEvent resolution, TicketEventRepository events) {
        if (!(events instanceof SqliteTicketEventRepository sqliteEvents) || !sqliteEvents.usesDatabase(jdbcUrl)) {
            TicketRepository.super.saveResolution(ticket, resolution, events);
            return;
        }
        saveWithEvent(ticket, resolution, "Database resolution write error");
    }

    @Override
    public synchronized void saveReopening(Complaint resolved, Complaint reopened, TicketEvent reopening,
                                           TicketEventRepository events) {
        if (!(events instanceof SqliteTicketEventRepository sqliteEvents) || !sqliteEvents.usesDatabase(jdbcUrl)) {
            TicketRepository.super.saveReopening(resolved, reopened, reopening, events);
            return;
        }
        saveWithEvent(reopened, reopening, "Database reopening write error");
    }

    private void saveWithEvent(Complaint ticket, TicketEvent event, String errorMessage) {
        try (Connection connection = SqliteTicketEventRepository.openForWrite(jdbcUrl)) {
            connection.setAutoCommit(false);
            try {
                write(connection, ticket);
                SqliteTicketEventRepository.insert(connection, event);
                connection.commit();
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(errorMessage, exception);
        }
    }

    private static void write(Connection connection, Complaint t) throws SQLException {
        String sql="""
            INSERT INTO complaints (id,student_id,title,description,location,category,severity,created_at,status,technician_id,updated_at,attachments)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
            ON CONFLICT(id) DO UPDATE SET title=excluded.title, description=excluded.description,
            location=excluded.location, category=excluded.category, severity=excluded.severity,
            status=excluded.status, technician_id=excluded.technician_id,updated_at=excluded.updated_at
            """;
        try(PreparedStatement st=connection.prepareStatement(sql)){
            st.setInt(1,t.getId());st.setString(2,t.getStudentId());st.setString(3,t.getTitle());
            st.setString(4,t.getDescription());st.setString(5,t.getLocation());
            st.setString(6,t.getCategory().name());st.setString(7,t.getSeverity().name());
            st.setString(8,t.getCreatedAt().toString());st.setString(9,t.getStatus().name());
            st.setString(10,t.getTechnicianId());st.setString(11,t.getUpdatedAt().toString());
            st.setString(12, AttachmentMetadata.encode(t.getAttachments()));
            st.executeUpdate();
        }
    }
    @Override public String mode(){return "SQLite / JDBC";}
}
