package org.example.backend.controller;

import org.example.backend.dto.UserResponse;
import org.example.backend.entity.User;
import org.example.backend.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminController {

    private final UserRepository userRepository;

    public record VerifiedRequest(boolean verified) {
    }

    @GetMapping
    public List<UserResponse> list() {
        return userRepository.findAll().stream().map(this::toResponse).toList();
    }

    @PatchMapping("/{id}/verified")
    public UserResponse setVerified(@PathVariable UUID id,
                                    @RequestBody VerifiedRequest request) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found"));

        if ("ADMIN".equals(user.getRole())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "The admin account cannot be changed");
        }

        user.setVerified(request.verified());
        return toResponse(userRepository.save(user));
    }

    private UserResponse toResponse(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getName(),
                u.getRole(), u.isVerified());
    }
}