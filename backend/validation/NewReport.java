package validation;

import java.time.Instant;

/**
 * The fields of POST /api/issues (spec section 3.1.5). Text fields are
 * trimmed on creation and missing text becomes "", so later code can use the
 * values as they are.
 *
 * @param timeObserved when the student saw the problem; null if missing
 * @param photo        the optional photo; null if none was attached
 */
public record NewReport(
        String description,
        String category,
        String campus,
        String building,
        String specificLocation,
        Instant timeObserved,
        String comments,
        Photo photo) {

    public NewReport {
        description = clean(description);
        category = clean(category);
        campus = clean(campus);
        building = clean(building);
        specificLocation = clean(specificLocation);
        comments = clean(comments);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
