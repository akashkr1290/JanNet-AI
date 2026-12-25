package com.jannetai.backend.controller;

import com.jannetai.backend.service.geo.AdminAreaService;
import com.jannetai.backend.service.geo.AreaResolver;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Open to everyone, so it must stay on our own data. */
class PublicAreaControllerTest {

    private final AdminAreaService areas = mock(AdminAreaService.class);
    private final AreaResolver resolver = mock(AreaResolver.class);
    private final PublicAreaController controller = new PublicAreaController(areas, resolver);

    @Test
    void pincodeNeverAsksTheMapProvider() {
        controller.pincode("201001");
        verify(areas).pincodeFromOwnData("201001");
        verify(areas, never()).pincode(any());
    }

    @Test
    void pointIsResolvedWithoutAMapAddress() {
        controller.locate(28.67, 77.42);
        verify(resolver).resolve(28.67, 77.42, null);
    }

    @Test
    void pointOutsideIndiaIsRefused() {
        assertThatThrownBy(() -> controller.locate(51.5, -0.12)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(resolver);
    }
}
