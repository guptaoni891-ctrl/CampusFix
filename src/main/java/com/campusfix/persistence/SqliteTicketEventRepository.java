package com.campusfix.persistence;

import com.campusfix.model.ComplaintAttachment.EvidenceType;
import com.campusfix.model.TicketEvent;
import com.campusfix.model.TicketEventType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Additive SQLite persistence for complaint activity. */
public final class SqliteTicketEventRepository implements TicketEventRepository {
    private final String jdbcUrl;

    public SqliteTicketEventRepository(Path file) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Class.forName("org.sqlite.JDBC");
            jdbcUrl = "jdbc:sqlite:" + file.toAbsolutePath().normalize();
            try (Connection connection = DriverManager.getConnection(jdbcUrl);
                 Statement statement = connection.createStatement()) {
                connection.setAutoCommit(false);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS complaint_events (
                      event_id INTEGER PRIMARY KEY,
                      complaint_id INTEGER NOT NULL,
                      actor_id TEXT NOT NULL,
                      event_type TEXT NOT NULL,
                      event_timestamp TEXT NOT NULL,
                      note TEXT,
                      repair_note TEXT,
                      repair_attachments TEXT NOT NULL DEFAULT '',
                      rating INTEGER,
                      FOREIGN KEY (complaint_id) REFERENCES complaints(id))
                    """);
                if (!hasColumn(statement, "repair_note")) {
                    statement.executeUpdate("ALTER TABLE complaint_events ADD COLUMN repair_note TEXT");
                }
                if (!hasColumn(statement, "repair_attachments")) {
                    statement.executeUpdate("ALTER TABLE complaint_events ADD COLUMN repair_attachments TEXT NOT NULL DEFAULT ''");
                }
                if (!hasColumn(statement, "rating")) {
                    statement.executeUpdate("ALTER TABLE complaint_events ADD COLUMN rating INTEGER");
                }
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_complaint_events_ticket_time
                    ON complaint_events(complaint_id, event_timestamp, event_id)
                    """);
                connection.commit();
            }
        } catch (Exception exception) {
            throw new IllegalStateException("SQLite event storage unavailable: " + exception.getMessage(), exception);
        }
    }

    private static boolean hasColumn(Statement statement, String name) throws SQLException {
        try (ResultSet columns = statement.executeQuery("PRAGMA table_info(complaint_events)")) {
            while (columns.next()) {
                if (name.equals(columns.getString("name"))) return true;
            }
        }
        return false;
    }

    boolean usesDatabase(String databaseUrl) {
        return jdbcUrl.equals(databaseUrl);
    }

    @Override
    public synchronized List<TicketEvent> findByComplaintId(int complaintId) {
        String sql = """
            SELECT event_id, complaint_id, actor_id, event_type, event_timestamp, note, repair_note, repair_attachments, rating
            FROM complaint_events
            WHERE complaint_id = ?
            ORDER BY event_timestamp ASC, event_id ASC
            """;
        List<TicketEvent> result = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, complaintId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    int rating = rows.getInt("rating");
                    Integer optionalRating = rows.wasNull() ? null : rating;
                    result.add(new TicketEvent(
                        rows.getLong("event_id"), rows.getInt("complaint_id"), rows.getString("actor_id"),
                        TicketEventType.valueOf(rows.getString("event_type")),
                        LocalDateTime.parse(rows.getString("event_timestamp")), rows.getString("note"),
                        rows.getString("repair_note"),
                        AttachmentMetadata.decode(complaintId, rows.getString("repair_attachments"), EvidenceType.AFTER),
                        optionalRating));
                }
            }
        } catch (SQLException | DateTimeException | IllegalArgumentException | NullPointerException exception) {
            throw new IllegalStateException("Database ticket-event read error for complaint #" + complaintId, exception);
        }
        return List.copyOf(result);
    }

    @Override
    public synchronized long nextId() {
        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("SELECT COALESCE(MAX(event_id), 0) + 1 FROM complaint_events")) {
            return row.next() ? row.getLong(1) : 1L;
        } catch (SQLException exception) {
            throw new IllegalStateException("Database ticket-event ID error", exception);
        }
    }

    @Override
    public synchronized void save(TicketEvent event) {
        try (Connection connection = openForWrite(jdbcUrl)) {
            insert(connection, event);
        } catch (SQLException exception) {
            throw new IllegalStateException("Database ticket-event write error", exception);
        }
    }

    static Connection openForWrite(String jdbcUrl) throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            return connection;
        } catch (SQLException failure) {
            try {
                connection.close();
            } catch (SQLException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    static void insert(Connection connection, TicketEvent event) throws SQLException {
        String sql = """
            INSERT INTO complaint_events
              (event_id, complaint_id, actor_id, event_type, event_timestamp, note, repair_note, repair_attachments, rating)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, event.getEventId());
            statement.setInt(2, event.getComplaintId());
            statement.setString(3, event.getActorId());
            statement.setString(4, event.getEventType().name());
            statement.setString(5, event.getTimestamp().toString());
            statement.setString(6, event.getNote());
            statement.setString(7, event.getRepairNote());
            statement.setString(8, AttachmentMetadata.encode(event.getRepairPhotographs()));
            statement.setObject(9, event.getRating(), java.sql.Types.INTEGER);
            statement.executeUpdate();
        }
    }
}
