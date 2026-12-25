package com.jannetai.backend.service.geo;

import com.jannetai.backend.dto.geo.LocalBodyRef;
import com.jannetai.backend.entity.Ward;
import com.jannetai.backend.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** A citizen's home area, checked the same way at registration and on My Profile. */
@Component
@RequiredArgsConstructor
public class HomeAreaPolicy {

    private final GeoRepository geoRepository;

    /**
     * The city, town or Gram Panchayat with this LGD code.
     *
     * @param ward the ward chosen with it, or null (normal in villages)
     * @throws ResourceNotFoundException when the code is not in the LGD list
     * @throws IllegalArgumentException  when the ward belongs to another body
     */
    public LocalBodyRef require(int localBodyCode, Ward ward) {
        LocalBodyRef body = geoRepository.localBody(localBodyCode)
                .orElseThrow(() -> new ResourceNotFoundException("Local body not found: " + localBodyCode));
        if (ward != null && ward.getLocalBodyCode() != null && !ward.getLocalBodyCode().equals(body.code())) {
            throw new IllegalArgumentException("The ward is not part of the chosen city, town or Gram Panchayat");
        }
        return body;
    }
}
