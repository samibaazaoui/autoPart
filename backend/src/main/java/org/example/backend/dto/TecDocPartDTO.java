package org.example.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TecDocPartDTO {
    private Long articleId;
    private String articleNo;      // part reference
    private String supplierName;
    private String productName;
    private List<String> images;
}