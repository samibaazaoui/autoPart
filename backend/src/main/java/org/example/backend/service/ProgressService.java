package org.example.backend.service;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ProgressService {

    private static final class Job {
        final int total;
        int done;
        boolean saving;

        Job(int total) {
            this.total = total;
        }
    }

    private final Map<String, Job> jobs = new ConcurrentHashMap<>();

    // 2 étapes par image : Google Lens puis Gemini
    public void start(String key, int images) {
        jobs.put(key, new Job(images * 2));
    }

    public void step(String key) {
        jobs.computeIfPresent(key, (k, job) -> {
            job.done++;
            return job;
        });
    }

    public void saving(String key) {
        jobs.computeIfPresent(key, (k, job) -> {
            job.saving = true;
            return job;
        });
    }

    public int percent(String key) {
        Job job = jobs.get(key);
        if (job == null) return 0;
        if (job.saving) return 95;
        return 5 + 85 * Math.min(job.done, job.total) / job.total;
    }

    public void remove(String key) {
        jobs.remove(key);
    }
}