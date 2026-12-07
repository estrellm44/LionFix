package workflow;

import java.util.Locale;

/** The six statuses in the issue_reports table, in lifecycle order. */
public enum IssueStatus {
    SUBMITTED("Submitted"),
    PENDING("Pending"),
    ASSIGNED("Assigned"),
    IN_PROGRESS("In Progress"),
    RESOLVED("Resolved"),
    CLOSED("Closed");

    private final String displayName;

    IssueStatus(String displayName) {
        this.displayName = displayName;
    }

    /** The text stored in the database and shown in the UI ("In Progress"). */
    public String displayName() {
        return displayName;
    }

    /** Accepts "In Progress", "IN_PROGRESS" or "in progress". */
    public static IssueStatus fromText(String text) {
        if (text == null) {
            throw new IllegalArgumentException("status must not be null");
        }
        String key = text.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        for (IssueStatus status : values()) {
            if (status.name().equals(key)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown status: " + text);
    }
}
