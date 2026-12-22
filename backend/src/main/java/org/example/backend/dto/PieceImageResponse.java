
package org.example.backend.dto;

import java.util.UUID;

public record PieceImageResponse(
        UUID id,
        String imageUrl,
        String originalFilename,
        String contentType
) {}

