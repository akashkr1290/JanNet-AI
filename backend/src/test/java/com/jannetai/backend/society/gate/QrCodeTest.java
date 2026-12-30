package com.jannetai.backend.society.gate;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QrCodeTest {

    @Test
    void sizeFollowsTheLengthOfTheText() {
        assertThat(QrCode.squares("482913").length).isEqualTo(21);
        assertThat(QrCode.squares("MYNIVJAN:482913").length).isEqualTo(25);
        assertThat(QrCode.squares("MYNIVJAN-P:ABCDEFGHJKLMNPQR").length).isEqualTo(29);
        assertThatThrownBy(() -> QrCode.squares("x".repeat(43))).isInstanceOf(IllegalArgumentException.class);
    }

    /** Compared once with a QR code reader (docs/SOCIETY_GUARD.md); any change of a square shows here. */
    @Test
    void theSquaresAreThoseAReaderUnderstood() {
        StringBuilder rows = new StringBuilder();
        for (boolean[] row : QrCode.squares("MYNIVJAN:482913")) {
            for (boolean dark : row) {
                rows.append(dark ? '1' : '0');
            }
        }
        assertThat(Integer.toHexString(rows.toString().hashCode())).isEqualTo("7ba609c");
    }

    @Test
    void theSvgHasAWhiteBorder() throws Exception {
        String svg = QrCode.svg("MYNIVJAN:482913", "QR code");
        assertThat(svg).startsWith("<svg").contains("viewBox=\"0 0 33 33\"").contains("fill=\"#fff\"").endsWith("</svg>");
        String out = System.getenv("QR_OUT"); // to look at them or read them with another program
        if (out != null) {
            for (String text : new String[]{"482913", "MYNIVJAN:482913", "MYNIVJAN:000000", "MYNIVJAN:999999",
                    "MYNIVJAN-P:ABCDEFGHJKLMNPQR", "MYNIVJAN-P:ZZZZZZZZ22222222"}) {
                Files.writeString(Path.of(out, text.replace(':', '_') + ".svg"), QrCode.svg(text, "QR code"));
            }
        }
    }
}
