package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.client.ai.AiServiceCallException;
import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.client.ai.AiSocietyCategorizeResult;
import com.jannetai.backend.config.AiServiceProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HelpdeskCategorizerTest {

    private static final Set<String> CODES = Set.of("PLUMBING", "ELECTRICAL", "LIFT", "OTHER");

    @Mock private AiServiceClient client;
    private AiServiceProperties properties;
    private HelpdeskCategorizer categorizer;

    @BeforeEach
    void setUp() {
        properties = new AiServiceProperties();
        categorizer = new HelpdeskCategorizer(client, properties);
    }

    @Test
    void sureAnswerRoutesTheComplaint() {
        when(client.categorizeSocietyComplaint(any())).thenReturn(
                new AiSocietyCategorizeResult("plumbing", 0.9123, false, "Tap leaks", "GEMINI", null));
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("tap leaking", "FLAT", null, CODES);
        assertThat(outcome.sure()).isTrue();
        assertThat(outcome.categoryCode()).isEqualTo("PLUMBING");
        assertThat(outcome.confidence()).hasToString("0.912");
        assertThat(outcome.summary()).isEqualTo("Tap leaks");
    }

    @Test
    void unsureAnswerKeepsTheGuessButWaitsForTheTeam() {
        when(client.categorizeSocietyComplaint(any())).thenReturn(
                new AiSocietyCategorizeResult("LIFT", 0.4, true, null, "KEYWORDS", "timeout"));
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("lift", "COMMON", null, CODES);
        assertThat(outcome.sure()).isFalse();
        assertThat(outcome.aiCategory()).isEqualTo("LIFT");
        assertThat(outcome.fallbackReason()).isEqualTo("timeout");
    }

    @Test
    void categoryThisSocietyDoesNotHaveIsNotUsed() {
        when(client.categorizeSocietyComplaint(any())).thenReturn(
                new AiSocietyCategorizeResult("PARKING", 0.95, false, null, "GEMINI", null));
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("car parked", "COMMON", null, CODES);
        assertThat(outcome.sure()).isFalse();
        assertThat(outcome.aiCategory()).isNull();
        assertThat(outcome.fallbackReason()).isEqualTo("UNKNOWN_CATEGORY");
    }

    @Test
    void aiServiceDownNeverBlocksFiling() {
        when(client.categorizeSocietyComplaint(any())).thenThrow(
                new AiServiceCallException("AI_SERVICE_UNREACHABLE", "down", null));
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("tap", "FLAT", null, CODES);
        assertThat(outcome.sure()).isFalse();
        assertThat(outcome.fallbackReason()).isEqualTo("AI_SERVICE_UNREACHABLE");
    }

    @Test
    void aiTurnedOffSkipsTheCall() {
        properties.setEnabled(false);
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("tap", "FLAT", null, CODES);
        assertThat(outcome.fallbackReason()).isEqualTo("AI_DISABLED");
        verifyNoInteractions(client);
    }
}
