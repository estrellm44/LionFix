package validation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every problem found in a report. An empty list means the report is valid. */
public record ValidationResult(List<FieldError> errors) {

    public ValidationResult {
        errors = List.copyOf(errors);
    }

    public boolean valid() {
        return errors.isEmpty();
    }

    /**
     * Field name to message, ready to send as the body of a 400 response.
     * Each field has at most one error.
     */
    public Map<String, String> errorsByField() {
        Map<String, String> map = new LinkedHashMap<>();
        for (FieldError error : errors) {
            map.put(error.field(), error.message());
        }
        return map;
    }
}
