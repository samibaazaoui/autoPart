package org.example.backend.service;

import lombok.RequiredArgsConstructor;
import org.example.backend.dto.VenteRequest;
import org.example.backend.dto.VenteResponse;
import org.example.backend.dto.VenteUpdateRequest;
import org.example.backend.entity.Piece;
import org.example.backend.entity.PieceVendu;
import org.example.backend.entity.User;
import org.example.backend.repository.PieceRepository;
import org.example.backend.repository.PieceVenduRepository;
import org.example.backend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class VenteService {

    private final PieceVenduRepository venteRepository;
    private final PieceRepository pieceRepository;
    private final UserRepository userRepository;

    public VenteResponse vendre(VenteRequest request, String email) {
        Piece piece = pieceRepository.findByIdAndUser_Id(request.pieceId(), findUser(email).getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Piece not found"));

        if (!"VALIDATED".equals(piece.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Piece is not validated");
        }
        if (venteRepository.existsByPiece_Id(piece.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Piece already sold");
        }

        PieceVendu vente = new PieceVendu();
        vente.setPiece(piece);
        vente.setPrix(request.prix());
        return toResponse(venteRepository.save(vente));
    }

    @Transactional(readOnly = true)
    public List<VenteResponse> mesVentes(String email) {
        return venteRepository.findByPiece_User_IdOrderByDateVenteDesc(findUser(email).getId())
                .stream()
                .map(this::toResponse)
                .toList();
    }
    public VenteResponse modifier(UUID id, VenteUpdateRequest request, String email) {
        PieceVendu vente = venteRepository.findByIdAndPiece_User_Id(id, findUser(email).getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sale not found"));
        vente.setPrix(request.prix());
        return toResponse(vente);
    }

    public void annuler(UUID id, String email) {
        PieceVendu vente = venteRepository.findByIdAndPiece_User_Id(id, findUser(email).getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sale not found"));
        venteRepository.delete(vente);
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private VenteResponse toResponse(PieceVendu vente) {
        Piece piece = vente.getPiece();
        String imageUrl = piece.getImages().isEmpty() ? null
                : "/api/pieces/" + piece.getId() + "/images/" + piece.getImages().get(0).getId() + "/file";

        return new VenteResponse(vente.getId(), piece.getId(), piece.getNom(), piece.getMarque(),
                piece.getModele(), piece.getRef(), imageUrl, vente.getPrix(), vente.getDateVente());
    }
}