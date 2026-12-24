package org.example.backend.service;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class JobStatusService {

    public record JobStatus(String status, UUID analysisId) {}

    private final Map<String, JobStatus> jobs = new ConcurrentHashMap<>();

    public void running(String key) {
        jobs.put(key, new JobStatus("RUNNING", null));
    }

    public void done(String key, UUID analysisId) {
        jobs.put(key, new JobStatus("DONE", analysisId));
    }

    public void failIfRunning(String key) {
        jobs.computeIfPresent(key, (k, job) ->
                "RUNNING".equals(job.status()) ? new JobStatus("FAILED", null) : job);
    }

    public JobStatus get(String key) {
        return jobs.getOrDefault(key, new JobStatus("UNKNOWN", null));
    }
}