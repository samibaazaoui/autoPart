package org.example.backend.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "stored_files")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class StoredFile {

    @Id
    @Column(length = 500)
    private String filename;

    @Lob
    @Column(nullable = false, columnDefinition = "MEDIUMBLOB")
    private byte[] data;
}