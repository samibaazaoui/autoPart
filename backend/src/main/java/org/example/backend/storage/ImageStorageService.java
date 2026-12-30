package org.example.backend.storage;

import org.example.backend.entity.StoredFile;
import org.example.backend.repository.StoredFileRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class ImageStorageService implements ApplicationRunner {

    private final Path storagePath;
    private final StoredFileRepository fileRepository;

    private static final Set<String> ALLOWED_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/jpg"
    );

    public ImageStorageService(
            @Value("${app.upload.dir:uploads/pieces}") String directory,
            StoredFileRepository fileRepository
    ) throws IOException {

        this.fileRepository = fileRepository;
        this.storagePath = Paths.get(directory)
                .toAbsolutePath()
                .normalize();

        Files.createDirectories(storagePath);
    }

    // Au démarrage : copie dans la base les images du disque qui n'y sont pas encore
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
        byte[] data = file.getBytes();

        Files.write(load(filename), data);
        fileRepository.save(new StoredFile(filename, data));

        return filename;
    }

    public Path load(String filename) {
        Path file = storagePath.resolve(filename).normalize();

        if (!file.startsWith(storagePath)) {
            throw new SecurityException("Invalid file path");
        }

        // Fichier effacé par Render : on le recrée depuis la base
        if (!Files.exists(file)) {
            fileRepository.findById(filename).ifPresent(stored -> {
                try {
                    Files.write(file, stored.getData());
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
        }

        return file;
    }

    public void delete(String filename) throws IOException {
        Path file = storagePath.resolve(filename).normalize();

        if (!file.startsWith(storagePath)) {
            throw new SecurityException("Invalid file path");
        }

        fileRepository.deleteById(filename);
        fileRepository.deleteById("thumb_" + filename);
        Files.deleteIfExists(file);
    }
}