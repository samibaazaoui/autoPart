package org.example.backend.service;

import lombok.RequiredArgsConstructor;

import lombok.extern.slf4j.Slf4j;
import org.example.backend.config.ApiKeyProperties;
import org.example.backend.exception.AllApiKeysUnavailableException;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
@Slf4j

@Service
@RequiredArgsConstructor
public class ApiKeyManager {

    private final ApiKeyProperties properties;

    private final Map<String, LinkedHashMap<String, KeyState>> providers =
            new HashMap<>();

    private static class KeyState {

        private Instant cooldownUntil = Instant.MIN;

        private Instant lastUsed = Instant.MIN;

        private int quotaFailures;
    }

    // ==========================================
    // INITIALIZATION
    // ==========================================

    @jakarta.annotation.PostConstruct
    public void initialize() {

        registerProvider("GEMINI", properties.getGemini());

        registerProvider("SERPAPI", properties.getSerpapi());

    }

    private void registerProvider(
            String provider,
            List<String> keys
    ) {

        LinkedHashMap<String, KeyState> states =
                new LinkedHashMap<>();

        if (keys != null) {

            for (String key : keys) {

                if (key != null && !key.isBlank()) {

                    states.putIfAbsent(
                            key.trim(),
                            new KeyState()
                    );
                }
            }
        }

        if (states.isEmpty()) {

            throw new IllegalStateException(
                    "No API keys configured for " + provider
            );
        }

        providers.put(provider, states);
    }

    // ==========================================
    // SELECT AVAILABLE KEY
    // ==========================================

    public synchronized String getNextAvailableKey(
            String provider,
            Set<String> attemptedKeys
    ) {

        LinkedHashMap<String, KeyState> keys =
                providers.get(provider);

        if (keys == null || keys.isEmpty()) {

            throw new IllegalStateException(
                    "Unknown API provider: " + provider
            );
        }

        Instant now = Instant.now();

        String selectedKey = null;

        Instant oldestUsage = null;

        for (Map.Entry<String, KeyState> entry : keys.entrySet()) {

            String key = entry.getKey();

            KeyState state = entry.getValue();

            // Do not retry a key in the same operation
            if (attemptedKeys.contains(key)) {
                continue;
            }

            // Skip keys in cooldown
            if (state.cooldownUntil.isAfter(now)) {
                continue;
            }

            // Choose least recently used available key
            if (oldestUsage == null
                    || state.lastUsed.isBefore(oldestUsage)) {

                oldestUsage = state.lastUsed;

                selectedKey = key;
            }
        }

        if (selectedKey != null) {

            KeyState state = keys.get(selectedKey);
            state.lastUsed = now;

            int keyNumber = new ArrayList<>(keys.keySet())
                    .indexOf(selectedKey) + 1;

            log.info("[API KEY MANAGER] {} - Selected key #{}",
                    provider, keyNumber);
        }

        return selectedKey;
    }

    // ==========================================
    // KEY NUMBER (1-based position in the pool)
    // ==========================================

    public synchronized int getKeyNumber(
            String provider,
            String key
    ) {

        LinkedHashMap<String, KeyState> keys =
                providers.get(provider);

        if (keys == null) {
            return -1;
        }

        return new ArrayList<>(keys.keySet()).indexOf(key) + 1;
    }

    // ==========================================
    // MARK QUOTA EXCEEDED
    // ==========================================

    public synchronized void markQuotaExceeded(
            String provider,
            String key
    ) {

        KeyState state = getState(provider, key);

        state.quotaFailures++;

        long base = Math.max(
                1,
                properties.getCooldownBaseSeconds()
        );

        long maximum = Math.max(
                base,
                properties.getCooldownMaxSeconds()
        );

        int exponent = Math.min(
                state.quotaFailures - 1,
                30
        );

        long multiplier = 1L << exponent;

        long cooldownSeconds;

        try {

            cooldownSeconds = Math.multiplyExact(
                    base,
                    multiplier
            );

        } catch (ArithmeticException e) {

            cooldownSeconds = maximum;
        }

        cooldownSeconds = Math.min(
                cooldownSeconds,
                maximum
        );

        state.cooldownUntil =
                Instant.now().plusSeconds(cooldownSeconds);

        int keyNumber = new ArrayList<>(
                providers.get(provider).keySet()
        ).indexOf(key) + 1;

        log.warn("[API KEY MANAGER] {} - KEY #{} QUOTA EXCEEDED",
                provider, keyNumber);

        log.warn("[API KEY MANAGER] Cooldown duration: {} seconds",
                cooldownSeconds);

        log.warn("[API KEY MANAGER] Cooldown expires at: {}",
                state.cooldownUntil);
    }

    // ==========================================
    // MARK SUCCESS
    // ==========================================

    public synchronized void markSuccess(
            String provider,
            String key
    ) {

        KeyState state = getState(provider, key);

        state.quotaFailures = 0;

        state.cooldownUntil = Instant.MIN;

        int keyNumber = new ArrayList<>(
                providers.get(provider).keySet()
        ).indexOf(key) + 1;

        log.info("[API KEY MANAGER] {} - KEY #{} is available and successful",
                provider, keyNumber);


    }

    // ==========================================
    // MARK PERMANENTLY INVALID KEY
    // ==========================================

    public synchronized void markDisabled(
            String provider,
            String key
    ) {

        KeyState state = getState(provider, key);

        state.cooldownUntil = Instant.MAX;

        int keyNumber = new ArrayList<>(
                providers.get(provider).keySet()
        ).indexOf(key) + 1;

        log.error("[API KEY MANAGER] {} - KEY #{} permanently disabled due to authentication error",
                provider, keyNumber);
    }

    // ==========================================
    // CHECK AVAILABILITY
    // ==========================================

    public synchronized boolean isAvailable(
            String provider,
            String key
    ) {

        KeyState state = getState(provider, key);

        return Instant.now().isAfter(state.cooldownUntil)
                || Instant.now().equals(state.cooldownUntil);
    }

    // ==========================================
    // GET NEXT AVAILABLE TIME
    // ==========================================

    public synchronized Duration getNextAvailableIn(
            String provider
    ) {

        LinkedHashMap<String, KeyState> keys =
                providers.get(provider);

        if (keys == null || keys.isEmpty()) {
            return Duration.ZERO;
        }

        Instant now = Instant.now();

        Instant earliest = null;

        for (KeyState state : keys.values()) {

            if (state.cooldownUntil.equals(Instant.MIN)) {
                return Duration.ZERO;
            }

            if (earliest == null
                    || state.cooldownUntil.isBefore(earliest)) {

                earliest = state.cooldownUntil;
            }
        }

        if (earliest == null || !earliest.isAfter(now)) {
            return Duration.ZERO;
        }

        return Duration.between(now, earliest);
    }

    // ==========================================
    // NUMBER OF KEYS
    // ==========================================

    public synchronized int getKeyCount(String provider) {

        LinkedHashMap<String, KeyState> keys =
                providers.get(provider);

        return keys == null ? 0 : keys.size();
    }

    // ==========================================
    // INTERNAL
    // ==========================================

    private KeyState getState(
            String provider,
            String key
    ) {

        LinkedHashMap<String, KeyState> keys =
                providers.get(provider);

        if (keys == null || !keys.containsKey(key)) {

            throw new IllegalArgumentException(
                    "Unknown API key for provider " + provider
            );
        }

        return keys.get(key);
    }
}