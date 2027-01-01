package com.jannetai.backend.society.office;

import com.jannetai.backend.society.ProofMedia;
import com.jannetai.backend.storage.StorageService;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** A PDF or a photo for a notice or the documents, shown only through short links. */
@Component
public class OfficeFiles {

    static final long MAX_PDF = 10L * 1024 * 1024;
    private static final byte[] PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    public record Stored(String key, boolean pdf) {
    }

    private final ProofMedia photos;
    private final StorageService storageService;

    public OfficeFiles(ProofMedia photos, StorageService storageService) {
        this.photos = photos;
        this.storageService = storageService;
    }

    /** Checked by its real bytes, not by its name. */
    public Stored store(MultipartFile file, String folder) {
        if (!"application/pdf".equals(file.getContentType())) {
            return new Stored(photos.storeIn(file, folder), false);
        }
        if (file.getSize() > MAX_PDF) {
            throw new IllegalArgumentException("The PDF is too large (at most 10 MB)");
        }
        try (InputStream in = file.getInputStream()) {
            if (!Arrays.equals(in.readNBytes(PDF.length), PDF)) {
                throw new IllegalArgumentException("This file is not a PDF");
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("The file could not be read");
        }
        return new Stored(storageService.store(file, folder).storageKey(), true);
    }

    public String url(String key) {
        return photos.url(key);
    }
}
