
package org.example.backend.service;

import org.example.backend.dto.PieceImageResponse;
import org.example.backend.entity.Piece;
import org.example.backend.entity.PieceImage;
import org.example.backend.entity.User;
import org.example.backend.repository.PieceImageRepository;
import org.example.backend.repository.PieceRepository;
import org.example.backend.repository.UserRepository;
import org.example.backend.storage.ImageStorageService;

import lombok.RequiredArgsConstructor;

import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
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

    // ADD MULTIPLE IMAGES
    public List<PieceImageResponse> addImages(
            UUID pieceId,
            List<MultipartFile> files,
            String email
    ) {

        Piece piece = findOwnedPiece(pieceId, email);

        if (files == null || files.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "At least one image is required"
            );
        }

        if (files.size() > 10) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Maximum 10 images per upload"
            );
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
                        .contentType(file.getContentType())
                        .piece(piece)
                        .build();

                savedImages.add(imageRepository.save(image));
            }

            return savedImages.stream()
                    .map(this::toResponse)
                    .toList();

        } catch (Exception exception) {

            for (String filename : storedFiles) {
                try {
                    imageStorageService.delete(filename);
                } catch (IOException ignored) {
                    // Log cleanup failure in production
                }
            }

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unable to upload images",
                    exception
            );
        }
    }

    // REPLACE IMAGE
    public PieceImageResponse replaceImage(
            UUID pieceId,
            UUID imageId,
            MultipartFile file,
            String email
    ) {

        Piece piece = findOwnedPiece(pieceId, email);

        PieceImage image = imageRepository
                .findByIdAndPiece_Id(imageId, piece.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Image not found"
                ));

        String newFilename;

        try {
            newFilename = imageStorageService.store(file);
        } catch (IOException | IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unable to upload replacement image",
                    exception
            );
        }

        String oldFilename = image.getImageUrl();

        image.setImageUrl(newFilename);
        image.setOriginalFilename(file.getOriginalFilename());
        image.setContentType(file.getContentType());

        PieceImageResponse response = toResponse(
                imageRepository.save(image)
        );

        try {
            imageStorageService.delete(oldFilename);
        } catch (IOException exception) {
            // Log for later cleanup
        }

        return response;
    }

    // DELETE IMAGE
    public void deleteImage(
            UUID pieceId,
            UUID imageId,
            String email
    ) {

        Piece piece = findOwnedPiece(pieceId, email);

        PieceImage image = imageRepository
                .findByIdAndPiece_Id(imageId, piece.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Image not found"
                ));

        try {
            imageStorageService.delete(image.getImageUrl());
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to delete image"
            );
        }

        imageRepository.delete(image);
    }

    // GET IMAGE FILE
    @Transactional(readOnly = true)
    public Resource getImageFile(
            UUID pieceId,
            UUID imageId,
            String email
    ) {

        Piece piece = findOwnedPiece(pieceId, email);

        PieceImage image = imageRepository
                .findByIdAndPiece_Id(imageId, piece.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Image not found"
                ));

        try {
            Resource resource = new UrlResource(
                    imageStorageService.load(image.getImageUrl()).toUri()
            );

            if (!resource.exists() || !resource.isReadable()) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Image file not found"
                );
            }

            return resource;

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read image"
            );
        }
    }

    // GET IMAGE METADATA
    private PieceImageResponse toResponse(PieceImage image) {

        return new PieceImageResponse(
                image.getId(),
                "/api/pieces/" + image.getPiece().getId()
                        + "/images/" + image.getId() + "/file",
                image.getOriginalFilename(),
                image.getContentType()
        );
    }

    // CHECK OWNER
    private Piece findOwnedPiece(UUID pieceId, String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));

        return pieceRepository.findByIdAndUser_Id(
                        pieceId,
                        user.getId()
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Piece not found"
                ));
    }
    @Transactional(readOnly = true)
    public String getImageFilename(UUID pieceId, UUID imageId, String email) {
        Piece piece = findOwnedPiece(pieceId, email);
        return imageRepository
                .findByIdAndPiece_Id(imageId, piece.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Image not found"))
                .getImageUrl();
    }
}
