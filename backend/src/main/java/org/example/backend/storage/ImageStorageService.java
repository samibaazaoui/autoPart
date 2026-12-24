
package org.example.backend.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.util.Set;
import java.util.UUID;

@Service
public class ImageStorageService {

    private final Path storagePath;

    private static final Set<String> ALLOWED_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/jpg"
    );

    public ImageStorageService(
            @Value("${app.upload.dir:uploads/pieces}") String directory
    ) throws IOException {

        this.storagePath = Paths.get(directory)
                .toAbsolutePath()
                .normalize();

        Files.createDirectories(storagePath);
    }

    public String store(MultipartFile file) throws IOException {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Empty image");
        }

        if (!ALLOWED_TYPES.contains(file.getContentType())) {
            throw new IllegalArgumentException(
                    "Only JPEG, PNG and WEBP images are allowed"
            );
        }

        if (file.getSize() > 5 * 1024 * 1024) {
            throw new IllegalArgumentException(
                    "Image size must not exceed 5 MB"
            );
        }

        String extension = switch (file.getContentType()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> throw new IllegalArgumentException(
                    "Unsupported image type"
            );
        };

        String filename = UUID.randomUUID() + extension;

        Path destination = storagePath.resolve(filename).normalize();

        if (!destination.startsWith(storagePath)) {
            throw new SecurityException("Invalid file path");
        }

        Files.copy(
                file.getInputStream(),
                destination,
                StandardCopyOption.REPLACE_EXISTING
        );

        return filename;
    }

    public Path load(String filename) {
        Path file = storagePath.resolve(filename).normalize();

        if (!file.startsWith(storagePath)) {
            throw new SecurityException("Invalid file path");
        }

        return file;
    }

    public void delete(String filename) throws IOException {
        Files.deleteIfExists(load(filename));
    }
}

