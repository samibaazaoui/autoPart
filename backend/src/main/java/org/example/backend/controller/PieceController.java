
package org.example.backend.controller;

import org.example.backend.dto.PieceRequest;
import org.example.backend.dto.PieceResponse;
import org.example.backend.dto.PieceValidationRequest;
import org.example.backend.service.PieceService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/pieces")
@RequiredArgsConstructor
public class PieceController {

    private final PieceService pieceService;

    // CREATE
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PieceResponse create(
            @Valid @RequestBody PieceRequest request,
            Authentication authentication
    ) {
        return pieceService.create(
                request,
                authentication.getName()
        );
    }

    // GET ALL MY PIECES
    @GetMapping
    public List<PieceResponse> getMyPieces(
            @RequestParam(required = false) String marque,
            @RequestParam(required = false) String modele,
            @RequestParam(required = false) String q,
            Authentication authentication
    ) {
        return pieceService.getMyPieces(
                authentication.getName(),
                marque,
                modele,
                q
        );
    }

    // GET BY ID
    @GetMapping("/{id}")
    public PieceResponse getById(
            @PathVariable UUID id,
            Authentication authentication
    ) {
        return pieceService.getById(
                id,
                authentication.getName()
        );
    }

    // UPDATE
    @PutMapping("/{id}")
    public PieceResponse update(
            @PathVariable UUID id,
            @Valid @RequestBody PieceRequest request,
            Authentication authentication
    ) {
        return pieceService.update(
                id,
                request,
                authentication.getName()
        );
    }

    // DELETE
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable UUID id,
            Authentication authentication
    ) {
        pieceService.delete(
                id,
                authentication.getName()
        );
    }
    @PostMapping("/{id}/validate")
    public PieceResponse validate(@PathVariable UUID id,
                                  @Valid @RequestBody PieceValidationRequest request,
                                  Authentication authentication) {
        return pieceService.validate(id, request, authentication.getName());
    }

    @PostMapping("/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@PathVariable UUID id, Authentication authentication) {
        pieceService.reject(id, authentication.getName());
    }
}
