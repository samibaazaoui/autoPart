package org.example.backend.config;

import org.example.backend.entity.User;
import org.example.backend.repository.UserRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

// Au démarrage : seul le compte ADMIN_EMAIL est admin
@Component
public class AdminInitializer implements ApplicationRunner {

    private final UserRepository userRepository;
    private final String adminEmail;

    public AdminInitializer(UserRepository userRepository,
                            @Value("${ADMIN_EMAIL:}") String adminEmail) {
        this.userRepository = userRepository;
        this.adminEmail = adminEmail.trim();
    }

    @Override
    public void run(ApplicationArguments args) {
        if (adminEmail.isEmpty()) {
            return;
        }
        List<User> users = userRepository.findAll();
        boolean found = false;
        for (User user : users) {
            boolean admin = user.getEmail().equalsIgnoreCase(adminEmail);
            user.setRole(admin ? "ADMIN" : "USER");
            if (admin) {
                user.setVerified(true);
                found = true;
            }
        }
        userRepository.saveAll(users);
        System.out.println(found ? "Compte admin active" : "ADMIN_EMAIL : aucun compte trouve");
    }
}