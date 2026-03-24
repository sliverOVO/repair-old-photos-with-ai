package com.graduation.photoai.service;

import com.graduation.photoai.dto.LoginRequest;
import com.graduation.photoai.dto.RegisterRequest;
import com.graduation.photoai.entity.AppUser;
import com.graduation.photoai.repository.AppUserRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    private final AppUserRepository appUserRepository;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthService(AppUserRepository appUserRepository) {
        this.appUserRepository = appUserRepository;
    }

    public AppUser register(RegisterRequest request) {
        if (appUserRepository.existsByUsername(request.getUsername())) {
            throw new IllegalArgumentException("\u7528\u6237\u540D\u5DF2\u5B58\u5728");
        }
        AppUser user = new AppUser();
        user.setUsername(request.getUsername());
        user.setPasswordHash(encoder.encode(request.getPassword()));
        user.setNickname(request.getNickname());
        return appUserRepository.save(user);
    }

    public AppUser login(LoginRequest request) {
        AppUser user = appUserRepository.findByUsername(request.getUsername())
                .orElseThrow(() -> new IllegalArgumentException("\u8D26\u53F7\u4E0D\u5B58\u5728"));
        if (!encoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("\u5BC6\u7801\u9519\u8BEF");
        }
        return user;
    }
}
