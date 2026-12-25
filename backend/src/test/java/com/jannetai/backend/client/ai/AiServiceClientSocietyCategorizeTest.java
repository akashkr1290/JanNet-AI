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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** JanNet Society helpdesk: the backend's call to ai-service's society category endpoint. */
class AiServiceClientSocietyCategorizeTest {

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
    void sendsSnakeCaseBodyWithInternalKeyAndReadsTheAnswer() {
        server.expect(requestTo("http://ai.test/api/v1/ai/society/categorize"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Api-Key", "internal-key"))
                .andExpect(content().json("{\"description\":\"tap leaking\",\"location_type\":\"FLAT\",\"image_base64\":null,"
                        + "\"categories\":[{\"code\":\"PLUMBING\",\"name\":\"Plumbing\"}]}"))
                .andRespond(withSuccess("{\"category\":\"PLUMBING\",\"confidence\":0.91,\"needs_review\":false,"
                        + "\"summary\":\"Kitchen tap leaks\",\"source\":\"GEMINI\",\"fallback_reason\":null,\"extra\":1}",
                        MediaType.APPLICATION_JSON));

        AiSocietyCategorizeResult result = client.categorizeSocietyComplaint(
                new AiSocietyCategorizeRequest("tap leaking", "FLAT", null,
                        List.of(new AiSocietyCategorizeRequest.Category("PLUMBING", "Plumbing"))));

        server.verify();
        assertThat(result.category()).isEqualTo("PLUMBING");
        assertThat(result.confidence()).isEqualTo(0.91);
        assertThat(result.needsReview()).isFalse();
        assertThat(result.summary()).isEqualTo("Kitchen tap leaks");
        assertThat(result.source()).isEqualTo("GEMINI");
    }

    @Test
    void errorEnvelopeBecomesAiServiceCallException() {
        server.expect(requestTo("http://ai.test/api/v1/ai/society/categorize"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error_code\":\"UNAUTHORIZED\",\"message\":\"bad key\",\"details\":null}"));

        assertThatThrownBy(() -> client.categorizeSocietyComplaint(new AiSocietyCategorizeRequest("x", "FLAT", null, List.of())))
                .isInstanceOf(AiServiceCallException.class)
                .satisfies(e -> assertThat(((AiServiceCallException) e).getErrorCode()).isEqualTo("UNAUTHORIZED"));
    }
}
