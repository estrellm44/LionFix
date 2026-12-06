package assignment;

/**
 * A staff account, combining the users and staff_members tables.
 *
 * @param active    users.active: false for a deactivated account
 * @param available staff_members.available: false when the person cannot take new work
 */
public record StaffMember(
        long userId,
        String name,
        String department,
        boolean available,
        boolean active) {

    public StaffMember {
        name = name == null ? "" : name.trim();
        department = department == null ? "" : department.trim();
    }
}
