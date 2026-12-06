package triage;

import java.time.Instant;
import java.util.Objects;

/**
 * The fields of a report the classifier needs. When the Spring Boot entity
 * exists, convert it to this record before calling the classifier.
 *
 * @param category the category to compare when looking for duplicates
 * @param status   one of Submitted, Pending, Assigned, In Progress, Resolved, Closed
 */
public record Issue(
        long id,
        String description,
        String additionalComments,
        String building,
        String category,
        String status,
        Instant createdAt) {

    public Issue {
        description = description == null ? "" : description;
        additionalComments = additionalComments == null ? "" : additionalComments;
        building = building == null ? "" : building;
        category = category == null ? "" : category;
        status = status == null ? "Submitted" : status;
        Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    /** Resolved and closed reports are no longer candidates for duplicates. */
    public boolean isOpen() {
        return !status.equals("Resolved") && !status.equals("Closed");
    }
}
