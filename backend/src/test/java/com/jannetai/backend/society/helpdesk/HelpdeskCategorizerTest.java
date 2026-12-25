package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.client.ai.AiServiceCallException;
import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.client.ai.AiSocietyCategorizeRequest;
import com.jannetai.backend.client.ai.AiSocietyCategorizeResult;
import com.jannetai.backend.config.AiServiceProperties;
import com.jannetai.backend.society.helpdesk.dto.HelpdeskCategoryResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HelpdeskCategorizerTest {

    private static final List<HelpdeskCategoryResponse> CATEGORIES = List.of(
            new HelpdeskCategoryResponse("PLUMBING", "Plumbing", 24), new HelpdeskCategoryResponse("LIFT", "Lift", 8),
            new HelpdeskCategoryResponse("C_1", "Pest control", 48), new HelpdeskCategoryResponse("OTHER", "Other", 72));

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
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("tap leaking", "FLAT", null, CATEGORIES);
        assertThat(outcome.sure()).isTrue();
        assertThat(outcome.categoryCode()).isEqualTo("PLUMBING");
        assertThat(outcome.confidence()).hasToString("0.912");
        assertThat(outcome.summary()).isEqualTo("Tap leaks");
    }

    @Test
    void aCategoryTheSocietyAddedIsSentAndUsed() {
        when(client.categorizeSocietyComplaint(any())).thenReturn(
                new AiSocietyCategorizeResult("C_1", 0.9, false, "Cockroaches in kitchen", "GEMINI", null));
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("cockroaches", "FLAT", null, CATEGORIES);
        assertThat(outcome.categoryCode()).isEqualTo("C_1");
        ArgumentCaptor<AiSocietyCategorizeRequest> sent = ArgumentCaptor.forClass(AiSocietyCategorizeRequest.class);
        verify(client).categorizeSocietyComplaint(sent.capture());
        assertThat(sent.getValue().categories()).contains(new AiSocietyCategorizeRequest.Category("C_1", "Pest control"))
                .hasSize(4);
    }

    @Test
    void unsureAnswerKeepsTheGuessButWaitsForTheTeam() {
        when(client.categorizeSocietyComplaint(any())).thenReturn(
                new AiSocietyCategorizeResult("LIFT", 0.4, true, null, "KEYWORDS", "timeout"));
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("lift", "COMMON", null, CATEGORIES);
        assertThat(outcome.sure()).isFalse();
        assertThat(outcome.aiCategory()).isEqualTo("LIFT");
        assertThat(outcome.fallbackReason()).isEqualTo("timeout");
    }

    @Test
    void categoryThisSocietyDoesNotHaveIsNotUsed() {
        when(client.categorizeSocietyComplaint(any())).thenReturn(
                new AiSocietyCategorizeResult("PARKING", 0.95, false, null, "GEMINI", null));
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("car parked", "COMMON", null, CATEGORIES);
        assertThat(outcome.sure()).isFalse();
        assertThat(outcome.aiCategory()).isNull();
        assertThat(outcome.fallbackReason()).isEqualTo("UNKNOWN_CATEGORY");
    }

    @Test
    void aiServiceDownNeverBlocksFiling() {
        when(client.categorizeSocietyComplaint(any())).thenThrow(
                new AiServiceCallException("AI_SERVICE_UNREACHABLE", "down", null));
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("tap", "FLAT", null, CATEGORIES);
        assertThat(outcome.sure()).isFalse();
        assertThat(outcome.fallbackReason()).isEqualTo("AI_SERVICE_UNREACHABLE");
    }

    @Test
    void aiTurnedOffSkipsTheCall() {
        properties.setEnabled(false);
        HelpdeskCategorizer.Outcome outcome = categorizer.categorize("tap", "FLAT", null, CATEGORIES);
        assertThat(outcome.fallbackReason()).isEqualTo("AI_DISABLED");
        verifyNoInteractions(client);
    }
}
