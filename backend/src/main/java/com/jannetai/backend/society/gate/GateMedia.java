package com.jannetai.backend.society.gate;

import com.jannetai.backend.storage.ImageValidationService;
import com.jannetai.backend.storage.StorageService;
import com.jannetai.backend.storage.StoredObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.Set;

/**
 * The one optional visitor photo the guard may take: checked by its real bytes
 * and re-encoded without EXIF (ImageValidationService, same as civic photos),
 * stored under {@code society/<society id>/gate/<entry id>/}, shown only
 * through 15-minute links, and deleted with the row after the retention period.
 */
@Component
public class GateMedia {

    private static final Logger log = LoggerFactory.getLogger(GateMedia.class);

    public static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Duration URL_TTL = Duration.ofMinutes(15);

    private final ImageValidationService imageValidationService;
    private final StorageService storageService;

    public GateMedia(ImageValidationService imageValidationService, StorageService storageService) {
        this.imageValidationService = imageValidationService;
        this.storageService = storageService;
    }

    /** The sanitized photo, or null when none was sent (400 for a wrong type or size). */
    public MultipartFile validate(MultipartFile photo) {
        if (photo == null || photo.isEmpty()) {
            return null;
        }
        if (photo.getContentType() == null || !TYPES.contains(photo.getContentType())) {
            throw new IllegalArgumentException("The photo must be JPEG, PNG or WebP");
        }
        if (photo.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("The photo is too large (at most 5 MB)");
        }
        return imageValidationService.validateAndSanitize(photo);
    }

    public StoredObject store(MultipartFile photo, String societyPublicId, String entryPublicId) {
        return storageService.store(photo, "society/" + societyPublicId + "/gate/" + entryPublicId);
    }

    public String url(String storageKey) {
        return storageKey == null ? null : storageService.presignedUrl(storageKey, URL_TTL);
    }

    /** Deletes a photo at the end of the retention period; false (logged) when storage refuses. */
    public boolean delete(String storageKey) {
        try {
            storageService.delete(storageKey);
            return true;
        } catch (RuntimeException e) {
            log.warn("Gate photo {} was not deleted: {}", storageKey, e.getMessage());
            return false;
        }
    }
}
