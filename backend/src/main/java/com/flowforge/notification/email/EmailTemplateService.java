package com.flowforge.notification.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

@Service
public class EmailTemplateService {

    @Value("${flowforge.frontend.base-url:http://127.0.0.1:5500}")
    private String frontendBaseUrl;

    public record RenderedEmail(String subject, String htmlBody, String textBody) {
    }

    public RenderedEmail render(
        String templateName,
        String subject,
        String recipientName,
        String title,
        String message,
        String actionUrl,
        String actionLabel
    ) {
        String safeName = (recipientName == null || recipientName.isBlank()) ? "there" : recipientName.trim();
        String fullUrl = resolveUrl(actionUrl);
        String ctaLabel = (actionLabel == null || actionLabel.isBlank()) ? "Open FlowForge" : actionLabel;
        String accent = resolveAccentColor(templateName);

        String html = """
            <!DOCTYPE html>
            <html lang="en">
            <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1.0"></head>
            <body style="margin:0;padding:0;background:#f1f5f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#0f172a;">
              <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="padding:24px 12px;">
                <tr>
                  <td align="center">
                    <table role="presentation" width="600" cellspacing="0" cellpadding="0" style="max-width:600px;width:100%%;background:#ffffff;border-radius:12px;overflow:hidden;border:1px solid #e2e8f0;">
                      <tr>
                        <td style="background:#0f172a;padding:18px 24px;">
                          <span style="color:#ffffff;font-size:18px;font-weight:700;letter-spacing:-0.01em;">FlowForge</span>
                          <span style="display:inline-block;margin-left:8px;padding:2px 8px;border-radius:999px;background:%s;color:#ffffff;font-size:11px;font-weight:600;">%s</span>
                        </td>
                      </tr>
                      <tr>
                        <td style="padding:24px;">
                          <p style="margin:0 0 12px;font-size:14px;color:#475569;">Hi %s,</p>
                          <h1 style="margin:0 0 12px;font-size:20px;line-height:1.3;color:#0f172a;">%s</h1>
                          <p style="margin:0 0 20px;font-size:15px;line-height:1.6;color:#334155;">%s</p>
                          %s
                        </td>
                      </tr>
                      <tr>
                        <td style="background:#f8fafc;padding:14px 24px;border-top:1px solid #e2e8f0;font-size:12px;color:#64748b;">
                          This is an automated notification from FlowForge Workflow Automation. Manage your notification preferences in your account settings.
                        </td>
                      </tr>
                    </table>
                  </td>
                </tr>
              </table>
            </body>
            </html>
            """.formatted(
            accent,
            HtmlUtils.htmlEscape(templateName == null ? "NOTIFICATION" : templateName),
            HtmlUtils.htmlEscape(safeName),
            HtmlUtils.htmlEscape(title == null ? subject : title),
            HtmlUtils.htmlEscape(message == null ? "" : message),
            fullUrl == null
                ? ""
                : """
                  <a href="%s" style="display:inline-block;background:%s;color:#ffffff;text-decoration:none;padding:10px 18px;border-radius:8px;font-weight:600;font-size:14px;">%s</a>
                  """.formatted(HtmlUtils.htmlEscape(fullUrl), accent, HtmlUtils.htmlEscape(ctaLabel))
        );

        StringBuilder text = new StringBuilder();
        text.append("Hi ").append(safeName).append(",\n\n");
        if (title != null && !title.isBlank()) {
            text.append(title).append("\n");
        }
        if (message != null && !message.isBlank()) {
            text.append(message).append("\n\n");
        }
        if (fullUrl != null) {
            text.append(ctaLabel).append(": ").append(fullUrl).append("\n\n");
        }
        text.append("-- FlowForge");

        return new RenderedEmail(subject, html, text.toString());
    }

    private String resolveUrl(String actionUrl) {
        if (actionUrl == null || actionUrl.isBlank()) {
            return null;
        }
        if (actionUrl.startsWith("http://") || actionUrl.startsWith("https://")) {
            return actionUrl;
        }
        String base = frontendBaseUrl.endsWith("/") ? frontendBaseUrl.substring(0, frontendBaseUrl.length() - 1) : frontendBaseUrl;
        String path = actionUrl.startsWith("/") ? actionUrl : "/" + actionUrl;
        return base + path;
    }

    private String resolveAccentColor(String templateName) {
        if (templateName == null) {
            return "#0d9488";
        }
        return switch (templateName) {
            case "SLA_WARNING" -> "#d97706";
            case "SLA_BREACH", "ESCALATION", "REQUEST_REJECTED" -> "#dc2626";
            case "CORRECTIONS_REQUESTED" -> "#ea580c";
            default -> "#0d9488";
        };
    }
}
