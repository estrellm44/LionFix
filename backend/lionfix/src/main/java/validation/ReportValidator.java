package validation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Server-side checks for a new report (spec UC-01 A1 and A2, restriction R-4,
 * tests T-01 to T-03 and T-29).
 *
 * The browser checks the form too, but that is only a convenience: anyone can
 * call the API directly, so the server must make these checks itself.
 *
 * Validation only reports problems. It never changes or stores anything, so
 * a failed report leaves nothing behind (spec: "On failure, nothing is stored").
 */
public final class ReportValidator {

    /** Same limit as the attachments table: 10 x 1024 x 1024 bytes. */
    public static final long MAX_PHOTO_BYTES = 10L * 1024 * 1024;

    // Text limits are not in the spec; these are generous defaults.
    public static final int MAX_DESCRIPTION = 200;
    public static final int MAX_BUILDING = 100;
    public static final int MAX_LOCATION = 200;
    public static final int MAX_COMMENTS = 2000;

    /**
     * A student's clock and the server's can differ slightly, and the form
     * only has minute precision, so a time this close to now is accepted.
     */
    public static final Duration CLOCK_TOLERANCE = Duration.ofMinutes(5);

    private static final String JPEG = "image/jpeg";
    private static final String PNG = "image/png";

    private final Set<String> categories;
    private final Set<String> campuses;
    private final Clock clock;

    /**
     * @param categories allowed category names (the categories table)
     * @param campuses   allowed campus names
     *
     * Names are compared ignoring case and punctuation, so "main-campus",
     * "Main campus" and "Main Campus" all match.
     */
    public ReportValidator(Set<String> categories, Set<String> campuses, Clock clock) {
        this.categories = keys(categories);
        this.campuses = keys(campuses);
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /** The categories and campus from schema.sql, using the real clock. */
    public static ReportValidator withDefaults() {
        return new ReportValidator(
                Set.of("Maintenance", "Technology", "Safety", "Other"),
                Set.of("Main Campus"),
                Clock.systemUTC());
    }

    /** Check every field and return all problems at once. */
    public ValidationResult validate(NewReport report) {
        Objects.requireNonNull(report, "report must not be null");

        List<FieldError> errors = new ArrayList<>();

        checkText(errors, "description", "Description", report.description(), MAX_DESCRIPTION, true);
        checkChoice(errors, "category", "Category", report.category(), categories);
        checkChoice(errors, "campus", "Campus", report.campus(), campuses);
        checkText(errors, "building", "Building", report.building(), MAX_BUILDING, true);
        checkText(errors, "specificLocation", "Specific location",
                report.specificLocation(), MAX_LOCATION, true);
        checkTime(errors, report.timeObserved());
        checkText(errors, "comments", "Additional comments",
                report.comments(), MAX_COMMENTS, false);

        if (report.photo() != null) {
            String problem = photoProblem(report.photo());
            if (problem != null) {
                errors.add(new FieldError("photo", problem));
            }
        }

        return new ValidationResult(errors);
    }

    private static void checkText(List<FieldError> errors, String field, String label,
                                  String value, int maxLength, boolean required) {
        if (value.isEmpty()) {
            if (required) {
                errors.add(new FieldError(field, label + " is required."));
            }
        } else if (value.length() > maxLength) {
            errors.add(new FieldError(field,
                    label + " must be " + maxLength + " characters or fewer."));
        }
    }

    private static void checkChoice(List<FieldError> errors, String field, String label,
                                    String value, Set<String> allowed) {
        if (value.isEmpty()) {
            errors.add(new FieldError(field, label + " is required."));
        } else if (!allowed.contains(key(value))) {
            errors.add(new FieldError(field, "Please choose a valid " + label.toLowerCase(Locale.ROOT) + "."));
        }
    }

    private void checkTime(List<FieldError> errors, Instant timeObserved) {
        if (timeObserved == null) {
            errors.add(new FieldError("timeObserved", "Time observed is required."));
        } else if (timeObserved.isAfter(clock.instant().plus(CLOCK_TOLERANCE))) {
            errors.add(new FieldError("timeObserved", "Time observed cannot be in the future."));
        }
    }

    // Returns the first problem with the photo, or null if it is acceptable.
    private static String photoProblem(Photo photo) {
        if (photo.sizeBytes() <= 0) {
            return "The photo file is empty.";
        }
        if (photo.sizeBytes() > MAX_PHOTO_BYTES) {
            return "The photo must be 10 MB or smaller.";
        }

        String type = photo.contentType().toLowerCase(Locale.ROOT);
        if (!type.equals(JPEG) && !type.equals(PNG)) {
            return "The photo must be a JPG or PNG.";
        }
        if (!hasImageExtension(photo.filename())) {
            return "The photo must be a JPG or PNG.";
        }

        // A file can claim to be an image without being one, so also check
        // the file's own opening bytes against the type it declared.
        if (photo.header() != null && !type.equals(detectType(photo.header()))) {
            return "The photo must be a JPG or PNG.";
        }
        return null;
    }

    private static boolean hasImageExtension(String filename) {
        String name = filename.toLowerCase(Locale.ROOT);
        return name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png");
    }

    // Returns "image/jpeg", "image/png", or null if the bytes match neither.
    private static String detectType(byte[] header) {
        if (startsWith(header, 0xFF, 0xD8, 0xFF)) {
            return JPEG;
        }
        if (startsWith(header, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return PNG;
        }
        return null;
    }

    private static boolean startsWith(byte[] data, int... expected) {
        if (data.length < expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((data[i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    // "main-campus", "Main campus" and "Main Campus" all become "main campus".
    private static String key(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static Set<String> keys(Set<String> names) {
        Set<String> result = new HashSet<>();
        for (String name : names) {
            result.add(key(name));
        }
        return result;
    }
}
