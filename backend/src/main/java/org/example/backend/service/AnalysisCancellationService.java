package org.example.backend.service;

import org.springframework.stereotype.Service;

import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AnalysisCancellationService {

    private record Job(boolean saving, long createdAt) {}

    private final ConcurrentHashMap<String, Job> jobs = new ConcurrentHashMap<>();

    /** Retourne false si l'enregistrement a déjà commencé (trop tard). */
    public boolean cancel(String key) {
        purge();
        Job job = jobs.computeIfAbsent(key, k -> new Job(false, System.currentTimeMillis()));
        return !job.saving();
    }

    public boolean isCancelled(String key) {
        Job job = jobs.get(key);
        return job != null && !job.saving();
    }

    public void check(String key) {
        if (isCancelled(key)) {
            throw new CancellationException("Analyse annulée");
        }
    }

    /** À appeler juste avant save() : annulation et enregistrement s'excluent. */
    public void startSaving(String key) {
        purge();
        Job job = jobs.computeIfAbsent(key, k -> new Job(true, System.currentTimeMillis()));
        if (!job.saving()) {
            throw new CancellationException("Analyse annulée");
        }
    }

    // Supprime les entrées de plus d'une heure
    private void purge() {
        long limit = System.currentTimeMillis() - 3_600_000;
        jobs.values().removeIf(job -> job.createdAt() < limit);
    }
}