package com.jannetai.backend.service.complaint;

import com.jannetai.backend.client.ai.AiRelevanceResult;
import com.jannetai.backend.client.ai.AiServiceCallException;
import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.config.AiServiceProperties;
import com.jannetai.backend.exception.PhotoNotRelevantException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A photo that shows no civic problem is refused before a complaint exists. */
@ExtendWith(MockitoExtension.class)
class PhotoRelevanceGateTest {

    @Mock private AiServiceClient aiServiceClient;
    @Mock private AiServiceProperties aiServiceProperties;
    private PhotoRelevanceGate gate;

    private static final MockMultipartFile PHOTO =
            new MockMultipartFile("photo", "p.jpg", "image/jpeg", new byte[] {1, 2, 3, 4});

    private static AiRelevanceResult verdict(boolean relevant, String decidedBy) {
        return new AiRelevanceResult(relevant, decidedBy, relevant ? "POTHOLE" : null,
                relevant ? "Road damage" : "A selfie", null,
                relevant ? null : "This photo does not seem to show a public problem.", true);
    }

    @BeforeEach
    void setUp() {
        gate = new PhotoRelevanceGate(aiServiceClient, aiServiceProperties);
        lenient().when(aiServiceProperties.isEnabled()).thenReturn(true);
    }

    @Test
    void notACivicProblemIsRefusedWithTheAiMessage() {
        when(aiServiceClient.checkRelevance(anyString(), any())).thenReturn(verdict(false, "GEMINI"));

        assertThatThrownBy(() -> gate.check(PHOTO, "test"))
                .isInstanceOf(PhotoNotRelevantException.class)
                .hasMessage("This photo does not seem to show a public problem.")
                .satisfies(e -> assertThat(((PhotoNotRelevantException) e).getReason()).isEqualTo("A selfie"));
    }

    @Test
    void refusalWithoutAMessageUsesTheDefaultText() {
        when(aiServiceClient.checkRelevance(anyString(), any()))
                .thenReturn(new AiRelevanceResult(false, "GEMINI", null, null, null, " ", true));
        assertThatThrownBy(() -> gate.check(PHOTO, null)).hasMessage(PhotoRelevanceGate.DEFAULT_MESSAGE);
    }

    @Test
    void aCivicProblemPassesAndReturnsTheHint() {
        when(aiServiceClient.checkRelevance(anyString(), eq("big hole"))).thenReturn(verdict(true, "YOLO"));
        assertThat(gate.check(PHOTO, "big hole")).get()
                .extracting(AiRelevanceResult::category).isEqualTo("POTHOLE");
    }

    @Test
    void anAiOutageNeverBlocksASubmission() {
        when(aiServiceClient.checkRelevance(anyString(), any()))
                .thenThrow(new AiServiceCallException("AI_SERVICE_UNREACHABLE", "down"));
        assertThat(gate.check(PHOTO, null)).isEmpty();
    }

    @Test
    void geminiFallbackIsAcceptedAndNotCached() {
        when(aiServiceClient.checkRelevance(anyString(), any())).thenReturn(verdict(true, "FALLBACK"));
        gate.check(PHOTO, null);
        gate.check(PHOTO, null);
        verify(aiServiceClient, times(2)).checkRelevance(anyString(), any());
        assertThat(gate.cacheSize()).isZero();
    }

    @Test
    void theSamePhotoIsCheckedOnceForPhotoCheckAndSubmit() {
        when(aiServiceClient.checkRelevance(anyString(), any())).thenReturn(verdict(false, "GEMINI"));
        assertThatThrownBy(() -> gate.check(PHOTO, null)).isInstanceOf(PhotoNotRelevantException.class);
        assertThatThrownBy(() -> gate.check(PHOTO, "now with text")).isInstanceOf(PhotoNotRelevantException.class);
        verify(aiServiceClient, times(1)).checkRelevance(anyString(), any());
    }

    @Test
    void cachedAnswerExpires() {
        Instant start = Instant.parse("2026-12-20T10:00:00Z");
        gate.clock = Clock.fixed(start, ZoneOffset.UTC);
        when(aiServiceClient.checkRelevance(anyString(), any())).thenReturn(verdict(true, "GEMINI"));
        gate.check(PHOTO, null);
        gate.clock = Clock.fixed(start.plus(Duration.ofMinutes(16)), ZoneOffset.UTC);
        gate.check(PHOTO, null);
        verify(aiServiceClient, times(2)).checkRelevance(anyString(), any());
    }

    @Test
    void switchedOffOrAiDisabledSkipsTheCheck() {
        gate.enabled = false;
        assertThat(gate.check(PHOTO, null)).isEmpty();
        gate.enabled = true;
        when(aiServiceProperties.isEnabled()).thenReturn(false);
        assertThat(gate.check(PHOTO, null)).isEmpty();
        verify(aiServiceClient, never()).checkRelevance(anyString(), any());
    }

    @Test
    void missingPhotoIsLeftToComplaintService() {
        assertThat(gate.check(null, null)).isEmpty();
        assertThat(gate.check(new MockMultipartFile("photo", new byte[0]), null)).isEmpty();
        verify(aiServiceClient, never()).checkRelevance(anyString(), any());
    }
}
