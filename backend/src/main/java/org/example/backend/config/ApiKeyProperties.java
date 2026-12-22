
package org.example.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "app.api-keys")
public class ApiKeyProperties {

    private List<String> gemini = new ArrayList<>();

    private List<String> serpapi = new ArrayList<>();

    private long cooldownBaseSeconds = 60;

    private long cooldownMaxSeconds = 3600;

    public List<String> getGemini() {
        return gemini;
    }

    public void setGemini(List<String> gemini) {
        this.gemini = gemini;
    }

    public List<String> getSerpapi() {
        return serpapi;
    }

    public void setSerpapi(List<String> serpapi) {
        this.serpapi = serpapi;
    }

    public long getCooldownBaseSeconds() {
        return cooldownBaseSeconds;
    }

    public void setCooldownBaseSeconds(long cooldownBaseSeconds) {
        this.cooldownBaseSeconds = cooldownBaseSeconds;
    }

    public long getCooldownMaxSeconds() {
        return cooldownMaxSeconds;
    }

    public void setCooldownMaxSeconds(long cooldownMaxSeconds) {
        this.cooldownMaxSeconds = cooldownMaxSeconds;
    }
}
