package com.jannetai.backend.service.notification;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailPageTest {

    @Test
    void aCodeOnItsOwnLineIsShownBigAndTextIsEscaped() {
        String html = EmailPage.html("Your <code>", "Hello Ravi & Sita\nsecond line\n\n364417\n\nFlat 1203 is yours.");
        assertThat(html).contains("letter-spacing:8px;color:#0A3FAE\">364417</div>", "Ravi &amp; Sita<br>second line",
                "Your &lt;code&gt;", "Flat 1203 is yours.", "cid:" + EmailPage.LOGO).doesNotContain("Your <code>");
    }

    @Test
    void aWebAddressBecomesALinkWithoutTheFullStop() {
        assertThat(EmailPage.html("Hi", "Open https://example.org/a?b=1&c=2."))
                .contains("<a href=\"https://example.org/a?b=1&amp;c=2\" style=\"color:#0F4FD8\">https://example.org/a?b=1&amp;c=2</a>.");
    }
}
