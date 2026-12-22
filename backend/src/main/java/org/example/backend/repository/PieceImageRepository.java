
package org.example.backend.repository;

import org.example.backend.entity.PieceImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PieceImageRepository
        extends JpaRepository<PieceImage, UUID> {

    List<PieceImage> findAllByPiece_Id(UUID pieceId);

    Optional<PieceImage> findByIdAndPiece_Id(
            UUID imageId,
            UUID pieceId
    );
}

