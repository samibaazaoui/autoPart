
package org.example.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.backend.dto.*;
import org.example.backend.repository.PieceVenduRepository;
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

    private final PieceVenduRepository venteRepository;
    private final JsonMapper objectMapper;    // CREATE PIECE
    public PieceResponse create(PieceRequest request, String email) {

        User user = findUser(email);

        String ref = blankToNull(request.ref());

        if (ref != null && pieceRepository.existsByUser_IdAndRef(user.getId(), ref)) {            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Reference already exists"
            );
        }
        if (!user.isVerified()) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "Account not verified");
        }

        Piece piece = Piece.builder()
                .ref(ref)
                .nom(blankToNull(request.nom()))
                .marque(blankToNull(request.marque()))
                .modele(blankToNull(request.modele()))
                .description(request.description())
                .anneeDebut(request.anneeDebut())    // ajouté
                .anneeFin(request.anneeFin())        // ajouté
                .generation(request.generation())    // ajouté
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

        String ref = blankToNull(request.ref());

        if (ref != null && pieceRepository.existsByUser_IdAndRefAndIdNot(
                piece.getUser().getId(), ref, id)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Reference already exists"
            );
        }

        piece.setRef(ref);
        piece.setNom(blankToNull(request.nom()));
        piece.setMarque(blankToNull(request.marque()));
        piece.setModele(blankToNull(request.modele()));
        piece.setDescription(request.description());
        piece.setAnneeDebut(request.anneeDebut());
        piece.setAnneeFin(request.anneeFin());
        piece.setGeneration(request.generation());

        return toResponse(pieceRepository.save(piece));
    }

    // DELETE PIECE
    public void delete(UUID id, String email) {

        Piece piece = findOwnedPiece(id, email);
        if (venteRepository.existsByPiece_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Piece already sold");
        }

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
                images,
                piece.getAnneeDebut(),
                piece.getAnneeFin(),
                piece.getGeneration(),
                piece.getConfiance(),
                piece.getDecision(),
                piece.getStatus(),
                piece.getAnalysisId()
        );
    }
    @Transactional(readOnly = true)
    public List<PieceResponse> getByAnalysis(UUID analysisId, String email) {
        User user = findUser(email);
        return pieceRepository
                .findByAnalysisIdAndUser_IdOrderByItemIndex(analysisId, user.getId())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public PieceResponse validate(UUID id, PieceValidationRequest request, String email) {
        Piece piece = findPendingPiece(id, email);

        piece.setRef(blankToNull(request.ref()));
        piece.setNom(request.nom().trim());
        piece.setMarque(request.marque().trim());
        piece.setModele(blankToNull(request.modele()));
        piece.setDescription(request.description());
        piece.setStatus(AnalysisStatus.VALIDATED.name());
        piece.setAnneeDebut(request.anneeDebut());
        piece.setAnneeFin(request.anneeFin());
        piece.setGeneration(request.generation());

        closeAnalysis(piece);
        return toResponse(piece);
    }

    public void reject(UUID id, String email) {
        Piece piece = findPendingPiece(id, email);
        piece.setStatus(AnalysisStatus.REJECTED.name());
        closeAnalysis(piece);
    }

    private Piece findPendingPiece(UUID id, String email) {
        Piece piece = findOwnedPiece(id, email);
        if (!AnalysisStatus.PENDING_VALIDATION.name().equals(piece.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Piece is not pending validation");
        }
        return piece;
    }

    // ferme l'analyse quand plus aucune pièce n'est en attente
    private void closeAnalysis(Piece piece) {
        UUID analysisId = piece.getAnalysisId();
        if (analysisId == null || pieceRepository.existsByAnalysisIdAndStatus(
                analysisId, AnalysisStatus.PENDING_VALIDATION.name())) {
            return;
        }
        boolean anyValidated = pieceRepository.existsByAnalysisIdAndStatus(
                analysisId, AnalysisStatus.VALIDATED.name());

        analysisRepository.findById(analysisId).ifPresent(a -> a.setStatus((anyValidated
                ? AnalysisStatus.VALIDATED
                : AnalysisStatus.REJECTED).name()));
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

}

