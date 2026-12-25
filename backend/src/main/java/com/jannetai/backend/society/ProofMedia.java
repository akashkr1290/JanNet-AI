package com.jannetai.backend.society;

import com.jannetai.backend.storage.ImageValidationService;
import com.jannetai.backend.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.Set;

/**
 * The photo of a resident's proof: checked by its real bytes and re-encoded
 * without EXIF (ImageValidationService), stored under
 * {@code society/<society id>/proof/<membership id>/}, shown only through
 * 5-minute links, and deleted when the request is decided.
 */
@Component
public class ProofMedia {

    private static final Logger log = LoggerFactory.getLogger(ProofMedia.class);

    public static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Duration URL_TTL = Duration.ofMinutes(5);

    private final ImageValidationService imageValidationService;
    private final StorageService storageService;

    public ProofMedia(ImageValidationService imageValidationService, StorageService storageService) {
        this.imageValidationService = imageValidationService;
        this.storageService = storageService;
    }

    /** Checks and stores the photo (400 for a missing file, a wrong type or size); returns its storage key. */
    public String store(MultipartFile photo, String societyPublicId, String membershipPublicId) {
        if (photo == null || photo.isEmpty()) {
            throw new IllegalArgumentException("Add a photo of the proof");
        }
        return storeIn(photo, "society/" + societyPublicId + "/proof/" + membershipPublicId);
    }

    /** Checks and stores a photo in a folder of the society; returns its storage key. */
    public String storeIn(MultipartFile photo, String folder) {
        if (photo.getContentType() == null || !TYPES.contains(photo.getContentType())) {
            throw new IllegalArgumentException("The photo must be JPEG, PNG or WebP");
        }
        if (photo.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("The photo is too large (at most 5 MB)");
        }
        return storageService.store(imageValidationService.validateAndSanitize(photo), folder).storageKey();
    }

    public String url(String storageKey) {
        return storageService.presignedUrl(storageKey, URL_TTL);
    }

    /** False (logged) when storage refuses; ProofSweepJob then tries again. */
    public boolean delete(String storageKey) {
        try {
            storageService.delete(storageKey);
            return true;
        } catch (RuntimeException e) {
            log.warn("Proof {} was not deleted: {}", storageKey, e.getMessage());
            return false;
        }
    }
}
