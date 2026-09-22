package com.gym.service;

import com.gym.config.JwtUtils;
import com.gym.dto.AuthDTOs.*;
import com.gym.entity.MemberProfile;
import com.gym.entity.Role;
import com.gym.entity.User;
import com.gym.entity.UserStatus;
import com.gym.repository.MemberProfileRepository;
import com.gym.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;

    public AuthResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getEmail(), request.getPassword())
        );

        SecurityContextHolder.getContext().setAuthentication(authentication);
        String jwt = jwtUtils.generateToken(authentication);

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new RuntimeException("User not found"));

        UUID memberProfileId = null;
        if (user.getRole() == Role.ROLE_MEMBER) {
            memberProfileId = memberProfileRepository.findByUserId(user.getId())
                    .map(MemberProfile::getId)
                    .orElse(null);
        }

        UserDto userDto = UserDto.builder()
                .id(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .role(user.getRole())
                .status(user.getStatus())
                .avatarUrl(user.getAvatarUrl())
                .memberProfileId(memberProfileId)
                .build();

        return AuthResponse.builder()
                .token(jwt)
                .user(userDto)
                .build();
    }

    @Transactional
    public UserDto register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new RuntimeException("Email is already registered: " + request.getEmail());
        }

        User user = User.builder()
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .phone(request.getPhone())
                .role(request.getRole())
                .status(UserStatus.ACTIVE)
                .build();

        User saved = userRepository.save(user);

        UUID memberProfileId = null;
        if (saved.getRole() == Role.ROLE_MEMBER) {
            MemberProfile profile = MemberProfile.builder()
                    .user(saved)
                    .memberCode("GYM-" + (1000 + saved.hashCode() % 9000))
                    .build();
            memberProfileId = memberProfileRepository.save(profile).getId();
        }

        return UserDto.builder()
                .id(saved.getId())
                .email(saved.getEmail())
                .firstName(saved.getFirstName())
                .lastName(saved.getLastName())
                .fullName(saved.getFullName())
                .phone(saved.getPhone())
                .role(saved.getRole())
                .status(saved.getStatus())
                .memberProfileId(memberProfileId)
                .build();
    }

    public UserDto getCurrentUser(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        UUID memberProfileId = null;
        if (user.getRole() == Role.ROLE_MEMBER) {
            memberProfileId = memberProfileRepository.findByUserId(user.getId())
                    .map(MemberProfile::getId)
                    .orElse(null);
        }

        return UserDto.builder()
                .id(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .role(user.getRole())
                .status(user.getStatus())
                .avatarUrl(user.getAvatarUrl())
                .memberProfileId(memberProfileId)
                .build();
    }
}
