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

/** The backend's call to ai-service /relevance (is the photo a civic problem?). */
class AiServiceClientRelevanceTest {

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
    void sendsPhotoAndDescriptionAndReadsTheVerdict() {
        server.expect(requestTo("http://ai.test/api/v1/ai/relevance"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Api-Key", "internal-key"))
                .andExpect(content().json("{\"image_base64\":\"QUJD\",\"description\":\"hole near school\"}"))
                .andRespond(withSuccess("{\"relevant\":false,\"decided_by\":\"GEMINI\",\"category\":null,"
                        + "\"reason\":\"A selfie\",\"fallback_reason\":null,\"message\":\"Take a photo of the problem\","
                        + "\"gemini_used\":true,\"elapsed_ms\":812.4,\"yolo_class\":null}", MediaType.APPLICATION_JSON));

        AiRelevanceResult result = client.checkRelevance("QUJD", "hole near school");

        server.verify();
        assertThat(result.relevant()).isFalse();
        assertThat(result.decidedBy()).isEqualTo("GEMINI");
        assertThat(result.reason()).isEqualTo("A selfie");
        assertThat(result.message()).isEqualTo("Take a photo of the problem");
        assertThat(result.geminiUsed()).isTrue();
    }

    @Test
    void blankDescriptionIsNotSent() {
        server.expect(requestTo("http://ai.test/api/v1/ai/relevance"))
                .andExpect(content().json("{\"image_base64\":\"QUJD\"}", true))
                .andRespond(withSuccess("{\"relevant\":true,\"decided_by\":\"FALLBACK\",\"gemini_used\":false}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.checkRelevance("QUJD", "  ").relevant()).isTrue();
        server.verify();
    }

    @Test
    void errorEnvelopeBecomesAiServiceCallException() {
        server.expect(requestTo("http://ai.test/api/v1/ai/relevance"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error_code\":\"UNPROCESSABLE_IMAGE\",\"message\":\"not an image\",\"details\":null}"));

        assertThatThrownBy(() -> client.checkRelevance("QUJD", null))
                .isInstanceOf(AiServiceCallException.class)
                .satisfies(e -> assertThat(((AiServiceCallException) e).getErrorCode()).isEqualTo("UNPROCESSABLE_IMAGE"));
    }
}
