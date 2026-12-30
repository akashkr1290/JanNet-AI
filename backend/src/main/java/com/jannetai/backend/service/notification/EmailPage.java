package com.jannetai.backend.service.notification;

import org.springframework.web.util.HtmlUtils;

import java.util.regex.Pattern;

/**
 * The look of every MyNivjan e-mail, made from its plain text: the logo and
 * name on top, the subject as heading, one paragraph for each block of text. A
 * line with only a code (4 to 8 digits) becomes a big box, a web address a
 * link. Tables and inline styles, because mail programs ignore most of CSS.
 */
final class EmailPage {

    /** Content id of the logo that EmailGatewayClient puts into the message. */
    static final String LOGO = "mynivjan-logo";

    private static final Pattern CODE = Pattern.compile("[0-9]{4,8}");
    private static final Pattern LINK = Pattern.compile("https?://[^\\s<>\"]*[^\\s<>\".,;:)]");
    private static final String FONT = "font-family:Roboto,'Segoe UI',Helvetica,Arial,sans-serif;";

    private EmailPage() {
    }

    static String html(String subject, String body) {
        StringBuilder rows = new StringBuilder();
        for (String block : body.strip().split("\\n\\s*\\n")) {
            String text = block.strip();
            if (CODE.matcher(text).matches()) {
                rows.append("<tr><td align=\"center\" style=\"padding:8px 32px 20px\"><div style=\"").append(FONT)
                        .append("background:#EAF1FF;border:1px solid #C3D3F0;border-radius:12px;padding:18px 8px;font-size:36px;")
                        .append("line-height:44px;font-weight:700;letter-spacing:8px;color:#0A3FAE\">").append(text)
                        .append("</div></td></tr>\n");
                continue;
            }
            String safe = HtmlUtils.htmlEscape(text, "UTF-8").replace("\n", "<br>");
            safe = LINK.matcher(safe).replaceAll("<a href=\"$0\" style=\"color:#0F4FD8\">$0</a>");
            rows.append("<tr><td style=\"").append(FONT)
                    .append("padding:0 32px 16px;font-size:16px;line-height:25px;color:#33466F\">").append(safe)
                    .append("</td></tr>\n");
        }
        return """
                <!doctype html>
                <html lang="en">
                <head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>%1$s</title></head>
                <body style="margin:0;padding:0;background:#EAF1FF">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#EAF1FF"><tr><td align="center" style="padding:28px 12px">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:520px;background:#ffffff;border:1px solid #D3DFF5;border-radius:16px">
                <tr><td style="padding:24px 32px 20px;border-bottom:1px solid #D3DFF5">
                <table role="presentation" cellpadding="0" cellspacing="0"><tr>
                <td><img src="cid:%2$s" width="44" height="44" alt="" style="display:block;border:0"></td>
                <td style="%3$spadding-left:12px;font-size:22px;font-weight:700;color:#0B2A6B">MyNivjan</td>
                </tr></table></td></tr>
                <tr><td style="%3$spadding:26px 32px 12px;font-size:21px;line-height:28px;font-weight:700;color:#0B1B3F">%1$s</td></tr>
                %4$s<tr><td style="%3$spadding:16px 32px 24px;border-top:1px solid #D3DFF5;font-size:13px;line-height:20px;color:#475A82">MyNivjan, for your city and your housing society.<br>This message was sent automatically. We never ask for your password or a code by phone or e-mail.</td></tr>
                </table></td></tr></table>
                </body>
                </html>
                """.formatted(HtmlUtils.htmlEscape(subject, "UTF-8"), LOGO, FONT, rows);
    }
}
