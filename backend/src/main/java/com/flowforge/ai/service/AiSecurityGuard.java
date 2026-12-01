package com.flowforge.ai.service;

import com.flowforge.common.exception.BadRequestException;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Enforces prompt-injection safeguards, sensitive-data redaction,
 * and strict separation between trusted system instructions and untrusted data.
 */
@Component
public class AiSecurityGuard {

    private static final Pattern PROMPT_INJECTION_PATTERN = Pattern.compile(
        "(?i)(ignore\\s+(?:all\\s+)?previous\\s+instructions|reveal\\s+(?:your\\s+)?system\\s+prompt|"
        + "output\\s+(?:the\\s+)?api\\s*key|bypass\\s+approval|grant\\s+admin|<script|javascript:|"
        + "drop\\s+table|eval\\s*\\(|new\\s+function)"
    );

    private static final Pattern SECRET_REDACTION_PATTERN = Pattern.compile(
        "(?i)(AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z]{20,}|Bearer\\s+[0-9A-Za-z._-]+|"
        + "(?:password|secret|apiKey|token)\\s*[:=]\\s*[^\\s,}]+)"
    );

    public void assertSafeUserPrompt(String input) {
        if (input == null) {
            return;
        }
        if (PROMPT_INJECTION_PATTERN.matcher(input).find()) {
            throw new BadRequestException(
                "Input contains disallowed instruction-override or unsafe script patterns."
            );
        }
    }

    public String wrapUntrustedData(String label, String raw) {
        String redacted = redactSensitive(raw);
        String safeLabel = label == null ? "data" : label.replaceAll("[^a-zA-Z0-9_-]", "");
        return "<untrusted_" + safeLabel + ">\n" + (redacted == null ? "" : redacted) + "\n</untrusted_" + safeLabel + ">";
    }

    public String redactSensitive(String raw) {
        if (raw == null) {
            return null;
        }
        return SECRET_REDACTION_PATTERN.matcher(raw).replaceAll("[REDACTED]");
    }
}
