package org.example.backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "pieces_vendues")
@Getter
@Setter
@NoArgsConstructor
public class PieceVendu {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // unique : une pièce ne peut être vendue qu'une fois
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "piece_id", nullable = false, unique = true)
    private Piece piece;

    // 3 décimales : dinar tunisien
    @Column(nullable = false, precision = 10, scale = 3)
    private BigDecimal prix;

    @Column(nullable = false, updatable = false)
    private LocalDateTime dateVente;

    @PrePersist
    void dater() {
        dateVente = LocalDateTime.now(ZoneId.of("Africa/Tunis")).truncatedTo(ChronoUnit.SECONDS);
    }
}