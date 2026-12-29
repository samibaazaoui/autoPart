package org.example.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;

import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false, length = 150)
    private String name;

    // "USER" ou "ADMIN"
    @Builder.Default
    @ColumnDefault("'USER'")
    @Column(nullable = false, length = 20)
    private String role = "USER";

    @ColumnDefault("false")
    @Column(nullable = false)
    private boolean verified;
}