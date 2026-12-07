package validation;

/**
 * A problem with one field. The field name matches the JSON name in the API
 * (for example "specificLocation"), so the client can show the message beside
 * that field (spec UC-01 A1).
 */
public record FieldError(String field, String message) {
}
