package com.jannetai.backend.client.ai;

import com.jannetai.backend.config.AiServiceProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** JanNet Society community board: the backend's call to ai-service's post check. */
class AiServiceClientModerationTest {

    private MockRestServiceServer server;
    private AiServiceClient client;

    @BeforeEach
    void setUp() {
        AiServiceProperties properties = new AiServiceProperties();
        properties.setBaseUrl("http://ai.test");
        properties.setApiKey("internal-key");
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        client = new AiServiceClient(restTemplate, properties, new SimpleMeterRegistry());
    }

    @Test
    void sendsTheTextAndReadsTheVerdict() {
        server.expect(requestTo("http://ai.test/api/v1/ai/society/moderate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Api-Key", "internal-key"))
                .andExpect(content().json("{\"text\":\"you idiot\"}"))
                .andRespond(withSuccess("{\"verdict\":\"HOLD\",\"reasons\":[\"ABUSE\"],\"note\":\"Held: abusive words\","
                        + "\"source\":\"RULES\",\"fallback_reason\":null}", MediaType.APPLICATION_JSON));

        AiModerationResult result = client.moderateText("you idiot");

        server.verify();
        assertThat(result.hold()).isTrue();
        assertThat(result.reasons()).containsExactly("ABUSE");
        assertThat(result.note()).isEqualTo("Held: abusive words");
    }

    @Test
    void allowIsNotHold() {
        server.expect(requestTo("http://ai.test/api/v1/ai/society/moderate"))
                .andRespond(withSuccess("{\"verdict\":\"ALLOW\",\"reasons\":[],\"note\":null,\"source\":\"RULES\","
                        + "\"fallback_reason\":null}", MediaType.APPLICATION_JSON));

        assertThat(client.moderateText("hello").hold()).isFalse();
    }

    @Test
    void errorEnvelopeBecomesAiServiceCallException() {
        server.expect(requestTo("http://ai.test/api/v1/ai/society/moderate"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error_code\":\"UNAUTHORIZED\",\"message\":\"bad key\",\"details\":null}"));

        assertThatThrownBy(() -> client.moderateText("hello"))
                .isInstanceOf(AiServiceCallException.class)
                .satisfies(e -> assertThat(((AiServiceCallException) e).getErrorCode()).isEqualTo("UNAUTHORIZED"));
    }
}
