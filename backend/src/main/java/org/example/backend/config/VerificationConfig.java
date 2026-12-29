package org.example.backend.config;

import org.example.backend.repository.UserRepository;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// Bloque l'analyse pour les comptes non vérifiés
@Configuration
@RequiredArgsConstructor
public class VerificationConfig implements WebMvcConfigurer {

    private final UserRepository userRepository;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request,
                                     HttpServletResponse response,
                                     Object handler) {
                if (!"POST".equals(request.getMethod())) {
                    return true;
                }
                String email = SecurityContextHolder.getContext()
                        .getAuthentication().getName();
                boolean verified = userRepository.findByEmail(email)
                        .map(user -> user.isVerified())
                        .orElse(false);
                if (!verified) {
                    // 423 et non 403 : l'app mobile déconnecte sur 401/403
                    throw new ResponseStatusException(
                            HttpStatus.LOCKED, "Account not verified");
                }
                return true;
            }
        }).addPathPatterns("/api/analyses/**");
    }
}
