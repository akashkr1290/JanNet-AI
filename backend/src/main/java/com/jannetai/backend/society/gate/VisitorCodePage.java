package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.gate.GateStore.PassRow;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;

/**
 * The page a resident sends to a guest: the entry code as a QR code and in
 * digits. No login: the address holds the random id of the code, and whoever
 * was sent the message has the code anyway. Works only while the code does.
 */
@Component
public class VisitorCodePage {

    public static final String PUBLIC_PATH = "/api/v1/public/visitor-codes/";
    /** What the QR code says; the app of the guard reads the digits. */
    static final String QR_PREFIX = "MYNIVJAN:";

    private final SocietyRepository societies;
    private final SocietyJdbc societyJdbc;
    private final GateStore store;

    public VisitorCodePage(SocietyRepository societies, SocietyJdbc societyJdbc, GateStore store) {
        this.societies = societies;
        this.societyJdbc = societyJdbc;
        this.store = store;
    }

    public String open(String societyPublicId, String passPublicId) {
        Society society = societies.findByPublicId(societyPublicId).filter(s -> s.getStatus() == SocietyStatus.ACTIVE)
                .orElseThrow(VisitorCodePage::gone);
        PassRow pass = store.findPass(societyJdbc.forDatabase(society.getDbName()), passPublicId)
                .filter(p -> "ACTIVE".equals(p.status()) && LocalDateTime.now().isBefore(p.validUntil()))
                .orElseThrow(VisitorCodePage::gone);
        return build(society.getName(), pass);
    }

    static String build(String societyName, PassRow p) {
        return """
                <!doctype html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="robots" content="noindex, nofollow">
                <title>Entry code, %1$s</title>
                <style>*{box-sizing:border-box}body{margin:0;background:#EAF1FF;color:#0B1B3F;font:17px/1.45 Roboto,system-ui,sans-serif}
                main{max-width:420px;margin:0 auto;padding:24px 16px;text-align:center}h1{font-size:23px;line-height:1.25;margin:0}
                .card{background:#fff;border-radius:16px;padding:20px;margin:18px 0}svg{width:100%%;max-width:260px;height:auto}
                .code{font-size:38px;font-weight:700;letter-spacing:6px}p{margin:6px 0;color:#33466F}</style>
                </head>
                <body><main>
                <h1>%1$s, %2$s</h1>
                <p>Entry code for %3$s</p>
                <div class="card">%4$s<div class="code">%5$s %6$s</div></div>
                <p>Show this to the guard at the gate.</p>
                <p>%7$s to %8$s, %9$s</p>
                </main></body>
                </html>
                """.formatted(HtmlUtils.htmlEscape(societyName), HtmlUtils.htmlEscape(p.unitLabel()),
                HtmlUtils.htmlEscape(p.guestName()), QrCode.svg(QR_PREFIX + p.code(), "QR code"),
                p.code().substring(0, 3), p.code().substring(3), VisitorPassService.shown(p.validFrom()),
                VisitorPassService.shown(p.validUntil()), p.regular() ? "works every time" : "one entry");
    }

    private static ResponseStatusException gone() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,
                "This entry code is used, cancelled or over. Ask for a new one.");
    }
}
