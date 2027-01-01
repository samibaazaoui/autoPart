package org.example.backend.service;

import lombok.RequiredArgsConstructor;
import org.example.backend.dto.PieceImageResponse;
import org.example.backend.entity.Piece;
import org.example.backend.entity.PieceImage;
import org.example.backend.entity.User;
import org.example.backend.repository.PieceImageRepository;
import org.example.backend.repository.PieceRepository;
import org.example.backend.repository.UserRepository;
import org.example.backend.storage.ImageStorageService;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class PieceImageService {

    private final PieceRepository pieceRepository;
    private final PieceImageRepository imageRepository;
    private final UserRepository userRepository;
    private final ImageStorageService imageStorageService;

    public List<PieceImageResponse> addImages(UUID pieceId, List<MultipartFile> files, String email) {
        Piece piece = findOwnedPiece(pieceId, email);

        if (files == null || files.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one image is required");
        }
        if (files.size() > 10) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Maximum 10 images per upload");
        }

        List<PieceImage> savedImages = new ArrayList<>();
        List<String> storedFiles = new ArrayList<>();

        try {
            for (MultipartFile file : files) {
                String filename = imageStorageService.store(file);
                storedFiles.add(filename);

                PieceImage image = PieceImage.builder()
                        .imageUrl(filename)
                        .originalFilename(file.getOriginalFilename())
                        .contentType(contentType(filename, file))
                        .piece(piece)
                        .build();

                savedImages.add(imageRepository.save(image));
            }
            return savedImages.stream().map(this::toResponse).toList();

        } catch (Exception exception) {
            for (String filename : storedFiles) {
                try {
                    imageStorageService.delete(filename);
                } catch (IOException ignored) {
                    // à journaliser
                }
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to upload images", exception);
        }
    }

    public PieceImageResponse replaceImage(UUID pieceId, UUID imageId, MultipartFile file, String email) {
        PieceImage image = findOwnedImage(pieceId, imageId, email);

        String newFilename;
        try {
            newFilename = imageStorageService.store(file);
        } catch (IOException | IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Unable to upload replacement image", exception);
        }

        String oldFilename = image.getImageUrl();
        image.setImageUrl(newFilename);
        image.setOriginalFilename(file.getOriginalFilename());
        image.setContentType(contentType(newFilename, file));

        PieceImageResponse response = toResponse(imageRepository.save(image));

        try {
            imageStorageService.delete(oldFilename);
        } catch (IOException exception) {
            // à journaliser
        }
        return response;
    }

    public void deleteImage(UUID pieceId, UUID imageId, String email) {
        PieceImage image = findOwnedImage(pieceId, imageId, email);

        try {
            imageStorageService.delete(image.getImageUrl());
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to delete image");
        }
        imageRepository.delete(image);
    }

    @Transactional(readOnly = true)
    public Resource getImageFile(UUID pieceId, UUID imageId, String email) {
        PieceImage image = findOwnedImage(pieceId, imageId, email);

        try {
            Resource resource = new UrlResource(
                    imageStorageService.load(image.getImageUrl()).toUri());

            if (!resource.exists() || !resource.isReadable()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image file not found");
            }
            return resource;

        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to read image");
        }
    }

    @Transactional(readOnly = true)
    public String getImageFilename(UUID pieceId, UUID imageId, String email) {
        return findOwnedImage(pieceId, imageId, email).getImageUrl();
    }

    private String contentType(String filename, MultipartFile file) {
        return MediaTypeFactory.getMediaType(filename)
                .map(MediaType::toString)
                .orElse(file.getContentType());
    }

    private PieceImageResponse toResponse(PieceImage image) {
        return new PieceImageResponse(
                image.getId(),
                "/api/pieces/" + image.getPiece().getId() + "/images/" + image.getId() + "/file",
                image.getOriginalFilename(),
                image.getContentType()
        );
    }

    private PieceImage findOwnedImage(UUID pieceId, UUID imageId, String email) {
        Piece piece = findOwnedPiece(pieceId, email);
        return imageRepository.findByIdAndPiece_Id(imageId, piece.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Image not found"));
    }

    private Piece findOwnedPiece(UUID pieceId, String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        return pieceRepository.findByIdAndUser_Id(pieceId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Piece not found"));
    }
}