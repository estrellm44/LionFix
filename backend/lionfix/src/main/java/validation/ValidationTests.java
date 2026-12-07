package validation;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

/**
 * Dependency-free tests: run the main method (or the Run button in VS Code).
 * It prints each result and exits with code 1 if anything fails.
 * Covers spec test cases T-01, T-02, T-03 and T-29.
 */
public final class ValidationTests {

    private static int passed = 0;
    private static int failed = 0;

    private static final Instant NOW = Instant.parse("2026-12-04T12:00:00Z");

    private static final ReportValidator VALIDATOR = new ReportValidator(
            Set.of("Maintenance", "Technology", "Safety", "Other"),
            Set.of("Main Campus"),
            Clock.fixed(NOW, ZoneOffset.UTC));

    private static final byte[] JPEG_BYTES = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0};
    private static final byte[] PNG_BYTES = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] PDF_BYTES = {0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x34};

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    // A complete, valid report that each test then changes one thing about.
    private static NewReport report(String description, String location, Instant time, Photo photo) {
        return new NewReport(description, "Maintenance", "Main Campus", "Library",
                location, time, "The entrance is hard to see after dark.", photo);
    }

    private static NewReport valid() {
        return report("Broken light at the library entrance", "Front entrance",
                NOW.minusSeconds(3600), null);
    }

    private static Photo photo(String name, String type, long size, byte[] header) {
        return new Photo(name, type, size, header);
    }

    private static ValidationResult withPhoto(Photo photo) {
        return VALIDATOR.validate(report("Broken light", "Front entrance", NOW.minusSeconds(60), photo));
    }

    private static boolean photoRejected(Photo photo) {
        ValidationResult result = withPhoto(photo);
        return !result.valid() && result.errorsByField().containsKey("photo");
    }

    public static void main(String[] args) {

        // T-01: a complete report passes.
        check("T-01 complete report with a 2 MB JPG is valid",
                withPhoto(photo("light.jpg", "image/jpeg", 2L * 1024 * 1024, JPEG_BYTES)).valid());
        check("a report with no photo and no comments is valid",
                VALIDATOR.validate(new NewReport("Broken light", "Safety", "Main Campus",
                        "Library", "Front entrance", NOW.minusSeconds(60), null, null)).valid());
        check("valid() report has no errors", VALIDATOR.validate(valid()).errors().isEmpty());

        // T-02: required fields.
        ValidationResult noDescription = VALIDATOR.validate(
                report("", "Front entrance", NOW.minusSeconds(60), null));
        check("T-02 empty description is rejected beside its field",
                noDescription.errorsByField().containsKey("description")
                        && noDescription.errors().size() == 1);

        ValidationResult noLocation = VALIDATOR.validate(
                report("Broken light", "", NOW.minusSeconds(60), null));
        check("T-02 empty specific location is rejected beside its field",
                noLocation.errorsByField().containsKey("specificLocation"));

        check("whitespace-only text counts as empty",
                VALIDATOR.validate(report("   ", "Front entrance", NOW.minusSeconds(60), null))
                        .errorsByField().containsKey("description"));

        // T-29: every problem is reported at once.
        ValidationResult many = VALIDATOR.validate(
                new NewReport("", "", "", "", "", null, "", null));
        check("T-29 every missing required field is reported together",
                many.errors().size() == 6
                        && many.errorsByField().keySet().containsAll(Set.of(
                        "description", "category", "campus", "building",
                        "specificLocation", "timeObserved")));
        check("comments are optional", !many.errorsByField().containsKey("comments"));

        // T-03: photo rules.
        check("T-03 PDF is rejected",
                photoRejected(photo("notes.pdf", "application/pdf", 1000, PDF_BYTES)));
        check("T-03 PNG larger than 10 MB is rejected",
                photoRejected(photo("big.png", "image/png", 10L * 1024 * 1024 + 1, PNG_BYTES)));
        check("a photo of exactly 10 MB is accepted",
                withPhoto(photo("max.png", "image/png", 10L * 1024 * 1024, PNG_BYTES)).valid());
        check("an empty photo file is rejected",
                photoRejected(photo("empty.jpg", "image/jpeg", 0, JPEG_BYTES)));
        check("a PNG is accepted",
                withPhoto(photo("a.png", "image/png", 5000, PNG_BYTES)).valid());
        check("a GIF is rejected",
                photoRejected(photo("a.gif", "image/gif", 5000, null)));
        check("a wrong file extension is rejected",
                photoRejected(photo("a.gif", "image/png", 5000, PNG_BYTES)));
        check("file contents must match the declared type (PDF named .jpg)",
                photoRejected(photo("fake.jpg", "image/jpeg", 5000, PDF_BYTES)));
        check("file contents must match the declared type (JPEG sent as PNG)",
                photoRejected(photo("a.png", "image/png", 5000, JPEG_BYTES)));
        check("file type and extension ignore capital letters",
                withPhoto(photo("PHOTO.JPG", "IMAGE/JPEG", 5000, JPEG_BYTES)).valid());
        check("a missing header skips only the contents check",
                withPhoto(photo("a.jpg", "image/jpeg", 5000, null)).valid());
        check("the photo message is a readable sentence",
                withPhoto(photo("notes.pdf", "application/pdf", 1000, PDF_BYTES))
                        .errorsByField().get("photo").contains("JPG or PNG"));

        // Category and campus.
        check("unknown category is rejected",
                VALIDATOR.validate(new NewReport("Broken light", "Plumbing", "Main Campus",
                        "Library", "Front entrance", NOW.minusSeconds(60), "", null))
                        .errorsByField().containsKey("category"));
        check("category ignores capital letters",
                VALIDATOR.validate(new NewReport("Broken light", "maintenance", "Main Campus",
                        "Library", "Front entrance", NOW.minusSeconds(60), "", null)).valid());
        check("campus accepts the form value 'main-campus'",
                VALIDATOR.validate(new NewReport("Broken light", "Safety", "main-campus",
                        "Library", "Front entrance", NOW.minusSeconds(60), "", null)).valid());
        check("campus accepts 'Main campus' from the sample data",
                VALIDATOR.validate(new NewReport("Broken light", "Safety", "Main campus",
                        "Library", "Front entrance", NOW.minusSeconds(60), "", null)).valid());
        check("unknown campus is rejected",
                VALIDATOR.validate(new NewReport("Broken light", "Safety", "North Campus",
                        "Library", "Front entrance", NOW.minusSeconds(60), "", null))
                        .errorsByField().containsKey("campus"));

        // Time observed.
        check("a time in the past is accepted",
                VALIDATOR.validate(report("Broken light", "Front entrance",
                        NOW.minusSeconds(86400), null)).valid());
        check("a time well in the future is rejected",
                VALIDATOR.validate(report("Broken light", "Front entrance",
                        NOW.plusSeconds(3600), null)).errorsByField().containsKey("timeObserved"));
        check("a time 2 minutes ahead is tolerated (clock difference)",
                VALIDATOR.validate(report("Broken light", "Front entrance",
                        NOW.plusSeconds(120), null)).valid());
        check("a time 10 minutes ahead is rejected",
                VALIDATOR.validate(report("Broken light", "Front entrance",
                        NOW.plusSeconds(600), null)).errorsByField().containsKey("timeObserved"));

        // Length limits.
        check("a description over the limit is rejected",
                VALIDATOR.validate(report("x".repeat(ReportValidator.MAX_DESCRIPTION + 1),
                        "Front entrance", NOW.minusSeconds(60), null))
                        .errorsByField().containsKey("description"));
        check("a description at the limit is accepted",
                VALIDATOR.validate(report("x".repeat(ReportValidator.MAX_DESCRIPTION),
                        "Front entrance", NOW.minusSeconds(60), null)).valid());
        check("comments over the limit are rejected",
                VALIDATOR.validate(new NewReport("Broken light", "Safety", "Main Campus",
                        "Library", "Front entrance", NOW.minusSeconds(60),
                        "x".repeat(ReportValidator.MAX_COMMENTS + 1), null))
                        .errorsByField().containsKey("comments"));

        // NewReport and results.
        NewReport trimmed = new NewReport("  Broken light  ", " Safety ", "Main Campus",
                " Library ", " Front entrance ", NOW, null, null);
        check("NewReport trims text and turns missing text into an empty string",
                trimmed.description().equals("Broken light")
                        && trimmed.building().equals("Library")
                        && trimmed.comments().isEmpty());
        check("errorsByField keeps one message per field",
                many.errorsByField().size() == many.errors().size());

        boolean threw = false;
        try {
            VALIDATOR.validate(null);
        } catch (NullPointerException expected) {
            threw = true;
        }
        check("validate(null) is rejected", threw);

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
