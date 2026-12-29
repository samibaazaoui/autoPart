
package org.example.backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(
        name = "pieces"
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Piece {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;


    @Column(length = 100)
    private String nom;

    @Column(length = 100)
    private String ref;

    @Column(length = 100)
    private String marque;

    @Column(length = 100)
    private String modele;

    // nouveaux champs
    private Integer anneeDebut;
    private Integer anneeFin;

    @Column(length = 50)
    private String generation;

    private Double confiance;          // en %

    @Column(length = 40)
    private String decision;

    @Builder.Default                   // une création manuelle est validée d'office
    @Column(length = 30)
    private String status = "VALIDATED";

    private UUID analysisId;
    private Integer itemIndex;

    @Column(length = 2000)
    private String description;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)

    private User user;

    @OneToMany(
            mappedBy = "piece",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    @Builder.Default
    private List<PieceImage> images = new ArrayList<>();
}
