package org.example.backend.repository;

import org.example.backend.entity.PieceVendu;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PieceVenduRepository extends JpaRepository<PieceVendu, UUID> {

    @EntityGraph(attributePaths = "piece")
    List<PieceVendu> findByPiece_User_IdOrderByDateVenteDesc(UUID userId);

    Optional<PieceVendu> findByIdAndPiece_User_Id(UUID id, UUID userId);

    boolean existsByPiece_Id(UUID pieceId);
}