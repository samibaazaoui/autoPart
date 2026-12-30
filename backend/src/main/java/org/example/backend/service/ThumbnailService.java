package org.example.backend.service;

import lombok.RequiredArgsConstructor;
import org.example.backend.entity.StoredFile;
import org.example.backend.repository.StoredFileRepository;
import org.example.backend.storage.ImageStorageService;
import org.example.backend.util.ImageCompressor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;

@Service
@RequiredArgsConstructor
public class ThumbnailService {

    private final StoredFileRepository fileRepository;
    private final ImageStorageService storage;

    public byte[] get(String filename) throws IOException {
        String key = "thumb_" + filename;
        var saved = fileRepository.findById(key);
        if (saved.isPresent()) return saved.get().getData();

        synchronized (this) { // une seule fabrication à la fois
            saved = fileRepository.findById(key);
            if (saved.isPresent()) return saved.get().getData();
            try {
                byte[] thumb = ImageCompressor.toThumbnail(
                        Files.readAllBytes(storage.load(filename)));
                fileRepository.save(new StoredFile(key, thumb));
                return thumb;
            } catch (NoSuchFileException e) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image file not found");
            }
        }
    }
}