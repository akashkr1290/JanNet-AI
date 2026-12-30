package com.jannetai.backend.service.notification;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PushGatewayClientTest {

    @Test
    void onlyAnSosRingsWithTheAlarm() {
        assertThat(PushGatewayClient.channel("Demo Greens: SOS")).isEqualTo("sos");
        assertThat(PushGatewayClient.channel("Demo Greens: SOS closed")).isEqualTo("messages");
        assertThat(PushGatewayClient.channel(null)).isEqualTo("messages");
    }
}
