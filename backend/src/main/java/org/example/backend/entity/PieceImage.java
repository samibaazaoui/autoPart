
package org.example.backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

@Entity
@Table(name = "piece_images")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PieceImage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 500)
    private String imageUrl;

    @Column(length = 255)
    private String originalFilename;

    @Column(length = 100)
    private String contentType;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "piece_id", nullable = false)
    private Piece piece;
}
