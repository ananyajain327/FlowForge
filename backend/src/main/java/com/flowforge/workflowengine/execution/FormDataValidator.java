package com.flowforge.workflowengine.execution;

import com.flowforge.common.exception.BadRequestException;
import com.flowforge.workflow.FormFieldType;
import com.flowforge.workflow.WorkflowFormField;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/**
 * Validates submitted form data against the published workflow form schema.
 * Only validates presence of required fields and basic type constraints.
 * Does not execute any user-supplied logic.
 */
@Component
public class FormDataValidator {

    /**
     * Validate {@code formData} against the published {@code fields} schema.
     *
     * @param fields   List of configured form fields from the published workflow version.
     * @param formData Key-value map submitted by the requester.
     * @throws BadRequestException if any required field is missing or a type constraint fails.
     */
    public void validate(List<WorkflowFormField> fields, Map<String, Object> formData) {
        if (fields == null || fields.isEmpty()) {
            return; // No form configured — nothing to validate
        }

        Map<String, Object> data = formData == null ? Map.of() : formData;

        for (WorkflowFormField field : fields) {
            Object value = data.get(field.getFieldKey());
            boolean blank = value == null || value.toString().isBlank();

            if (field.isRequired() && blank) {
                throw new BadRequestException(
                    "Required form field missing: '" + field.getFieldKey() + "' (" + field.getLabel() + ")");
            }

            if (!blank) {
                validateType(field.getFieldKey(), value, field.getFieldType());
            }
        }
    }

    private void validateType(String fieldKey, Object value, FormFieldType type) {
        if (type == null) return;
        String s = value.toString().trim();

        switch (type) {
            case NUMBER -> {
                try {
                    Double.parseDouble(s);
                } catch (NumberFormatException ex) {
                    throw new BadRequestException(
                        "Field '" + fieldKey + "' must be a valid number, got: " + s);
                }
            }
            case DATE -> {
                try {
                    LocalDate.parse(s);
                } catch (DateTimeParseException ex) {
                    throw new BadRequestException(
                        "Field '" + fieldKey + "' must be a valid ISO date (YYYY-MM-DD), got: " + s);
                }
            }
            case EMAIL -> {
                if (!s.contains("@")) {
                    throw new BadRequestException(
                        "Field '" + fieldKey + "' must be a valid email address");
                }
            }
            case CHECKBOX -> {
                String lower = s.toLowerCase();
                if (!"true".equals(lower) && !"false".equals(lower)
                    && !"1".equals(lower) && !"0".equals(lower)
                    && !"yes".equals(lower) && !"no".equals(lower)) {
                    throw new BadRequestException(
                        "Field '" + fieldKey + "' must be a boolean value (true/false)");
                }
            }
            default -> {
                // TEXT, TEXTAREA, DROPDOWN, RADIO, FILE — string as-is
            }
        }
    }
}
