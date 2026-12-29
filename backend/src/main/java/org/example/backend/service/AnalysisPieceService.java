package org.example.backend.service;

import lombok.RequiredArgsConstructor;
import org.example.backend.dto.*;
import org.example.backend.entity.*;
import org.example.backend.repository.PieceImageRepository;
import org.example.backend.repository.PieceRepository;
import org.example.backend.storage.ImageStorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AnalysisPieceService {

    private final AnalysisStorageService analysisStorageService;
    private final PieceRepository pieceRepository;
    private final PieceImageRepository imageRepository;
    private final ImageStorageService imageStorageService;

    @Value("${analysis.threshold.auto-validate:75}")
    private double autoValidate;

    @Transactional
    public PieceAnalysis save(BatchAnalysisResultDTO result,
                              List<MultipartFile> files,
                              String email) {

        PieceAnalysis analysis = analysisStorageService.save(result, email);
        List<String> storedFiles = new ArrayList<>();
        deleteFilesOnRollback(storedFiles);

        boolean pending = false;

        for (BatchItemDTO item : result.items()) {
            AnalysisResultDTO r = item.result();
            if (!r.success()) continue;   // pas de ligne pour un échec

            double confiance = r.confidence() == null
                    ? 0.0 : Math.round(r.confidence() * 1000) / 10.0;

            String status = (confiance >= autoValidate
                    ? AnalysisStatus.VALIDATED
                    : AnalysisStatus.PENDING_VALIDATION).name();

            pending |= AnalysisStatus.PENDING_VALIDATION.name().equals(status);

            LensCandidateDTO best = r.candidates() == null ? null
                    : r.candidates().stream()
                    .filter(LensCandidateDTO::selected)
                    .findFirst()
                    .orElse(null);

            Piece piece = pieceRepository.save(Piece.builder()
                    .user(analysis.getUser())
                    .analysisId(analysis.getId())
                    .itemIndex(item.index())
                    .ref(cut(r.reference(), 100))
                    .nom(r.name() == null || r.name().isBlank()
                            ? "Pièce non identifiée" : cut(r.name(), 150))
                    .marque(cut(r.brand(), 100))
                    .modele(cut(r.model(), 100))
                    .description(cut(r.description(), 2000))
                    .anneeDebut(best == null ? null : best.yearStart())
                    .anneeFin(best == null ? null : best.yearEnd())
                    .generation(best == null ? null : cut(best.generation(), 50))
                    .confiance(confiance)
                    .decision(r.decision())
                    .status(status)
                    .build());

            // l'index du résultat correspond à l'ordre des fichiers envoyés
            saveImage(piece, files.get(item.index()), storedFiles);
        }

        if (result.succeeded() > 0) {
            analysis.setStatus((pending
                    ? AnalysisStatus.PENDING_VALIDATION
                    : AnalysisStatus.VALIDATED).name());
        }

        return analysis;
    }

    private void saveImage(Piece piece, MultipartFile file, List<String> storedFiles) {
        try {
            String filename = imageStorageService.store(file);
            storedFiles.add(filename);

            imageRepository.save(PieceImage.builder()
                    .imageUrl(filename)
                    .originalFilename(file.getOriginalFilename())
                    .contentType(file.getContentType())
                    .piece(piece)
                    .build());
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to store image", e);
        }
    }

    // si la transaction échoue, on ne garde pas de fichiers orphelins
    private void deleteFilesOnRollback(List<String> storedFiles) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) return;
                for (String filename : storedFiles) {
                    try {
                        imageStorageService.delete(filename);
                    } catch (IOException ignored) {
                    }
                }
            }
        });
    }

    private String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}