package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.storage.ImageValidationService;
import com.jannetai.backend.storage.StorageService;
import com.jannetai.backend.storage.StoredObject;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;

/**
 * Helpdesk photos: checked by their real bytes and re-encoded without EXIF
 * (ImageValidationService, same as civic photos), stored under
 * {@code society/<society id>/helpdesk/<complaint id>/} and shown through
 * short-lived URLs only.
 */
@Component
public class HelpdeskMedia {

    public static final int MAX_PHOTOS = 3;
    /** All photos of one upload together (the app shrinks photos before sending). */
    public static final long MAX_TOTAL_BYTES = 10L * 1024 * 1024;
    private static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Duration URL_TTL = Duration.ofMinutes(15);

    private final ImageValidationService imageValidationService;
    private final StorageService storageService;

    public HelpdeskMedia(ImageValidationService imageValidationService, StorageService storageService) {
        this.imageValidationService = imageValidationService;
        this.storageService = storageService;
    }

    /** Checks count, type and size, then returns the sanitized photos (400 on any problem). */
    public List<MultipartFile> validate(List<MultipartFile> photos, boolean required) {
        List<MultipartFile> present = new ArrayList<>();
        if (photos != null) {
            for (MultipartFile photo : photos) {
                if (photo != null && !photo.isEmpty()) {
                    present.add(photo);
                }
            }
        }
        if (required && present.isEmpty()) {
            throw new IllegalArgumentException("Add at least one photo");
        }
        if (present.size() > MAX_PHOTOS) {
            throw new IllegalArgumentException("At most " + MAX_PHOTOS + " photos");
        }
        long total = 0;
        List<MultipartFile> clean = new ArrayList<>(present.size());
        for (MultipartFile photo : present) {
            if (photo.getContentType() == null || !TYPES.contains(photo.getContentType())) {
                throw new IllegalArgumentException("Photos must be JPEG, PNG or WebP");
            }
            total += photo.getSize();
            if (total > MAX_TOTAL_BYTES) {
                throw new IllegalArgumentException("Photos are too large (at most 10 MB together)");
            }
            clean.add(imageValidationService.validateAndSanitize(photo));
        }
        return clean;
    }

    public StoredObject store(MultipartFile photo, String societyPublicId, String complaintPublicId) {
        return storageService.store(photo, "society/" + societyPublicId + "/helpdesk/" + complaintPublicId);
    }

    public String url(String storageKey) {
        return storageService.presignedUrl(storageKey, URL_TTL);
    }

    /** Base64 of a photo for ai-service, or null. */
    public static String base64(MultipartFile photo) {
        if (photo == null) {
            return null;
        }
        try {
            return Base64.getEncoder().encodeToString(photo.getBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read photo", e);
        }
    }
}
