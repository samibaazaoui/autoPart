package org.example.backend.storage;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.example.backend.entity.StoredFile;
import org.example.backend.repository.StoredFileRepository;
import org.example.backend.util.ImageGate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class ImageStorageService implements ApplicationRunner {

    private static final int MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
    private static final int MAX_STORED_BYTES = 500 * 1024;

    private static final Set<String> ALLOWED_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp"
    );

    private final Path storagePath;
    private final StoredFileRepository fileRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public ImageStorageService(
            @Value("${app.upload.dir:uploads/pieces}") String directory,
            StoredFileRepository fileRepository
    ) throws IOException {
        this.fileRepository = fileRepository;
        this.storagePath = Paths.get(directory).toAbsolutePath().normalize();
        Files.createDirectories(storagePath);
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        List<Path> files;
        try (Stream<Path> stream = Files.list(storagePath)) {
            files = stream.filter(Files::isRegularFile).toList();
        }

        int imported = 0;
        for (Path file : files) {
            String filename = file.getFileName().toString();
            if (!fileRepository.existsById(filename)) {
                fileRepository.save(new StoredFile(filename, Files.readAllBytes(file)));
                imported++;
            }
        }
        System.out.println("Images importees dans la base : " + imported);
    }

    @Transactional
    public String store(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Empty image");
        }
        String type = file.getContentType();
        if (type == null || !ALLOWED_TYPES.contains(type)) {
            throw new IllegalArgumentException("Only JPEG, PNG and WEBP images are allowed");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("Image size must not exceed 5 MB");
        }

        byte[] original = file.getBytes();
        byte[] data = original;

        // Le WEBP est gardé tel quel
        if (!"image/webp".equals(type)) {
            data = ImageGate.compress(original, MAX_STORED_BYTES);
        }

        String extension;
        if (data != original) {
            extension = ".jpg";
        } else {
            extension = switch (type) {
                case "image/png" -> ".png";
                case "image/webp" -> ".webp";
                default -> ".jpg";
            };
        }

        String filename = UUID.randomUUID() + extension;
        Files.write(load(filename), data);

        StoredFile saved = fileRepository.save(new StoredFile(filename, data));
        entityManager.flush();
        entityManager.detach(saved);

        return filename;
    }

    public Path load(String filename) {
        Path file = resolve(filename);

        if (!Files.exists(file)) {
            fileRepository.findById(filename).ifPresent(stored -> {
                try {
                    Files.write(file, stored.getData());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        return file;
    }

    public void delete(String filename) throws IOException {
        Path file = resolve(filename);
        fileRepository.deleteById(filename);
        fileRepository.deleteById("thumb_" + filename);
        Files.deleteIfExists(file);
    }

    private Path resolve(String filename) {
        Path file = storagePath.resolve(filename).normalize();
        if (!file.startsWith(storagePath)) {
            throw new SecurityException("Invalid file path");
        }
        return file;
    }
}