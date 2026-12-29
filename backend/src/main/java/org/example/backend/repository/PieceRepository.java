
package org.example.backend.repository;

import org.example.backend.entity.Piece;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PieceRepository extends JpaRepository<Piece, UUID> {

    List<Piece> findAllByUser_Id(UUID userId);

    Optional<Piece> findByIdAndUser_Id(UUID id, UUID userId);

    boolean existsByUser_IdAndRef(UUID userId, String ref);

    boolean existsByUser_IdAndRefAndIdNot(
            UUID userId,
            String ref,
            UUID id
    );
    @Query("""
    SELECT p FROM Piece p
    WHERE p.user.id = :userId
    AND (:marque IS NULL OR
         LOWER(p.marque) LIKE LOWER(CONCAT('%', :marque, '%')))
    AND (:modele IS NULL OR
         LOWER(p.modele) LIKE LOWER(CONCAT('%', :modele, '%')))
    AND (:q IS NULL OR
         LOWER(p.nom) LIKE LOWER(CONCAT('%', :q, '%'))
         OR LOWER(p.ref) LIKE LOWER(CONCAT('%', :q, '%')))
    ORDER BY p.nom ASC
""")
    List<Piece> searchOwnedPieces(
            @Param("userId") UUID userId,
            @Param("marque") String marque,
            @Param("modele") String modele,
            @Param("q") String q
    );
    List<Piece> findByAnalysisIdAndUser_IdOrderByItemIndex(UUID analysisId, UUID userId);

    boolean existsByAnalysisIdAndStatus(UUID analysisId, String status);
}
