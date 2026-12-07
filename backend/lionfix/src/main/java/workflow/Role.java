package workflow;

import java.util.Locale;

/** The three account types in the users table. */
public enum Role {
    STUDENT("Student"),
    STAFF("Staff"),
    ADMINISTRATOR("Administrator");

    private final String displayName;

    Role(String displayName) {
        this.displayName = displayName;
    }

    /** The text stored in the database ("Student", "Staff", "Administrator"). */
    public String displayName() {
        return displayName;
    }

    /** Accepts "Staff", "STAFF" or "staff". */
    public static Role fromText(String text) {
        if (text == null) {
            throw new IllegalArgumentException("role must not be null");
        }
        String key = text.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        for (Role role : values()) {
            if (role.name().equals(key)) {
                return role;
            }
        }
        throw new IllegalArgumentException("Unknown role: " + text);
    }
}
