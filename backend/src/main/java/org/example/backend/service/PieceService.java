
package org.example.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.backend.dto.*;
import tools.jackson.databind.json.JsonMapper;
import org.example.backend.entity.Piece;
import org.example.backend.entity.PieceAnalysis;
import org.example.backend.entity.User;
import org.example.backend.repository.PieceAnalysisRepository;
import org.example.backend.repository.PieceRepository;
import org.example.backend.repository.UserRepository;
import org.example.backend.storage.ImageStorageService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class PieceService {

    private final PieceRepository pieceRepository;
    private final UserRepository userRepository;
    private final ImageStorageService imageStorageService;
    private final PieceAnalysisRepository analysisRepository;
    private final JsonMapper objectMapper;    // CREATE PIECE
    public PieceResponse create(PieceRequest request, String email) {

        User user = findUser(email);

        String ref = request.ref().trim();

        if (pieceRepository.existsByUser_IdAndRef(user.getId(), ref)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Reference already exists"
            );
        }

        Piece piece = Piece.builder()
                .ref(ref)
                .nom(request.nom().trim())
                .marque(request.marque().trim())
                .modele(request.modele().trim())
                .description(request.description())
                .user(user)
                .build();

        return toResponse(pieceRepository.save(piece));
    }

    // GET ALL PIECES OF CURRENT USER
    @Transactional(readOnly = true)
    public List<PieceResponse> getMyPieces(
            String email,
            String marque,
            String modele,
            String q
    ) {
        User user = findUser(email);

        return pieceRepository.searchOwnedPieces(
                        user.getId(),
                        normalizeFilter(marque),
                        normalizeFilter(modele),
                        normalizeFilter(q)
                ).stream()
                .map(this::toResponse)
                .toList();
    }

    private String normalizeFilter(String value) {
        return value == null || value.isBlank()
                ? null
                : value.trim();
    }

    // GET ONE PIECE
    @Transactional(readOnly = true)
    public PieceResponse getById(UUID id, String email) {

        Piece piece = findOwnedPiece(id, email);

        return toResponse(piece);
    }

    // UPDATE PIECE
    public PieceResponse update(
            UUID id,
            PieceRequest request,
            String email
    ) {

        Piece piece = findOwnedPiece(id, email);

        String ref = request.ref().trim();

        if (pieceRepository.existsByUser_IdAndRefAndIdNot(
                piece.getUser().getId(), ref, id)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Reference already exists"
            );
        }

        piece.setRef(ref);
        piece.setNom(request.nom().trim());
        piece.setMarque(request.marque().trim());
        piece.setModele(request.modele().trim());
        piece.setDescription(request.description());

        return toResponse(pieceRepository.save(piece));
    }

    // DELETE PIECE
    public void delete(UUID id, String email) {

        Piece piece = findOwnedPiece(id, email);

        for (var image : piece.getImages()) {
            try {
                imageStorageService.delete(image.getImageUrl());
            } catch (IOException exception) {
                throw new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Unable to delete image file"
                );
            }
        }

        pieceRepository.delete(piece);
    }

    // FIND USER
    private User findUser(String email) {

        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));
    }

    // CHECK OWNERSHIP
    private Piece findOwnedPiece(UUID id, String email) {

        User user = findUser(email);

        return pieceRepository.findByIdAndUser_Id(id, user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Piece not found"
                ));
    }

    // ENTITY TO DTO
    private PieceResponse toResponse(Piece piece) {

        List<PieceImageResponse> images = piece.getImages()
                .stream()
                .map(image -> new PieceImageResponse(
                        image.getId(),
                        "/api/pieces/" + piece.getId()
                                + "/images/" + image.getId() + "/file",
                        image.getOriginalFilename(),
                        image.getContentType()
                ))
                .toList();

        return new PieceResponse(
                piece.getId(),
                piece.getRef(),
                piece.getNom(),
                piece.getMarque(),
                piece.getModele(),
                piece.getDescription(),
                images
        );
    }
    @Transactional
    public PieceResponse createFromAnalysis(
            UUID analysisId,
            PieceValidationRequest request,
            String email
    ) {

        User user = findUser(email);

        PieceAnalysis analysis = analysisRepository
                .findByIdAndUser_Id(analysisId, user.getId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Analysis not found"
                        )
                );

        if (!AnalysisStatus.PENDING_VALIDATION.name().equals(analysis.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Analysis is not pending validation"
            );
        }

        PieceRequest pieceRequest = new PieceRequest(
                request.ref(),
                request.nom(),
                request.marque(),
                request.modele(),
                request.description()
        );

        PieceResponse response = create(pieceRequest, email);

        analysis.setStatus(AnalysisStatus.VALIDATED.name());
        return response;
    }
    public void rejectAnalysis(UUID analysisId, String email) {

        User user = findUser(email);

        PieceAnalysis analysis = analysisRepository
                .findByIdAndUser_Id(analysisId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Analysis not found"));

        if (!AnalysisStatus.PENDING_VALIDATION.name().equals(analysis.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Analysis is not pending validation");
        }

        analysis.setStatus(AnalysisStatus.REJECTED.name());
    }
}

