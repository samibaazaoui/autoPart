package org.example.backend.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.backend.dto.VenteRequest;
import org.example.backend.dto.VenteResponse;
import org.example.backend.dto.VenteUpdateRequest;
import org.example.backend.service.VenteService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/ventes")
@RequiredArgsConstructor
public class VenteController {

    private final VenteService venteService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VenteResponse vendre(@Valid @RequestBody VenteRequest request, Authentication authentication) {
        return venteService.vendre(request, authentication.getName());
    }

    @GetMapping
    public List<VenteResponse> mesVentes(Authentication authentication) {
        return venteService.mesVentes(authentication.getName());
    }
    @PutMapping("/{id}")
    public VenteResponse modifier(@PathVariable UUID id,
                                  @Valid @RequestBody VenteUpdateRequest request,
                                  Authentication authentication) {
        return venteService.modifier(id, request, authentication.getName());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void annuler(@PathVariable UUID id, Authentication authentication) {
        venteService.annuler(id, authentication.getName());
    }
}