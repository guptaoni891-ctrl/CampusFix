package com.campusfix.persistence;
import com.campusfix.model.Complaint;
import com.campusfix.model.TicketEvent;
import java.util.List;
import java.util.Optional;
public interface TicketRepository {
    List<Complaint> findAll();
    default Optional<Complaint> findById(int id) {
        return findAll().stream().filter(ticket -> ticket.getId() == id).findFirst();
    }

    int nextId();
    void save(Complaint ticket);

    /** Saves the complaint and activity using the stores' available transaction boundary. */
    default void saveWithActivity(Complaint ticket, TicketEvent event, TicketEventRepository events) {
        save(ticket);
        try {
            events.save(event);
        } catch (IllegalStateException exception) {
            throw new PartialSaveException("Complaint #" + ticket.getId()
                + " was saved, but its activity event could not be recorded. " + exception.getMessage(), exception);
        }
    }

    default void saveResolution(Complaint ticket, TicketEvent resolution, TicketEventRepository events) {
        saveWithActivity(ticket, resolution, events);
    }

    /** Restores the resolved state if the separate activity write fails. */
    default void saveReopening(Complaint resolved, Complaint reopened, TicketEvent reopening,
                               TicketEventRepository events) {
        save(reopened);
        try {
            events.save(reopening);
        } catch (IllegalStateException eventFailure) {
            try {
                save(resolved);
            } catch (IllegalStateException rollbackFailure) {
                eventFailure.addSuppressed(rollbackFailure);
                throw new PartialSaveException("Complaint #" + reopened.getId()
                    + " was reopened, but its activity event could not be recorded and its prior state could not be restored.",
                    eventFailure);
            }
            throw new IllegalStateException("Could not record the reopening of complaint #" + reopened.getId()
                + ". Its resolved state was restored.", eventFailure);
        }
    }

    final class PartialSaveException extends IllegalStateException {
        public PartialSaveException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    String mode();
}
