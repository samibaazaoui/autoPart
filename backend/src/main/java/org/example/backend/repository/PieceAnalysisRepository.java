package org.example.backend.repository;

import org.example.backend.entity.PieceAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PieceAnalysisRepository
        extends JpaRepository<PieceAnalysis, UUID> {

    Optional<PieceAnalysis> findByIdAndUser_Id(
            UUID id,
            UUID userId
    );
}