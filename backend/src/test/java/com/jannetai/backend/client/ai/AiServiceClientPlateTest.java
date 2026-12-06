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

/** JanNet Society gate: the backend's call to ai-service's number plate endpoint. */
class AiServiceClientPlateTest {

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
    void sendsThePhotoWithTheInternalKeyAndReadsThePlate() {
        server.expect(requestTo("http://ai.test/api/v1/ai/society/plate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Api-Key", "internal-key"))
                .andExpect(content().json("{\"image_base64\":\"AAAA\"}"))
                .andRespond(withSuccess("{\"status\":\"FOUND\",\"plate\":\"UP32AB1234\",\"display\":\"UP 32 AB 1234\","
                        + "\"confidence\":0.9,\"source\":\"OCR\",\"raw_text\":\"UP 32 AB 1234\"}", MediaType.APPLICATION_JSON));

        AiPlateReadResult result = client.readNumberPlate("AAAA");

        server.verify();
        assertThat(result.found()).isTrue();
        assertThat(result.plate()).isEqualTo("UP32AB1234");
        assertThat(result.display()).isEqualTo("UP 32 AB 1234");
        assertThat(result.rawText()).isEqualTo("UP 32 AB 1234");
    }

    @Test
    void noPlateIsAnAnswerNotAnError() {
        server.expect(requestTo("http://ai.test/api/v1/ai/society/plate"))
                .andRespond(withSuccess("{\"status\":\"NO_PLATE\",\"plate\":null,\"display\":null,\"confidence\":0,"
                        + "\"source\":\"NONE\",\"raw_text\":null}", MediaType.APPLICATION_JSON));

        assertThat(client.readNumberPlate("AAAA").found()).isFalse();
    }

    @Test
    void errorEnvelopeBecomesAiServiceCallException() {
        server.expect(requestTo("http://ai.test/api/v1/ai/society/plate"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error_code\":\"INVALID_REQUEST\",\"message\":\"bad image\",\"details\":null}"));

        assertThatThrownBy(() -> client.readNumberPlate("AAAA"))
                .isInstanceOf(AiServiceCallException.class)
                .satisfies(e -> assertThat(((AiServiceCallException) e).getErrorCode()).isEqualTo("INVALID_REQUEST"));
    }
}
