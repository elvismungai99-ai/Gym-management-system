package com.gym.repository;

import com.gym.entity.TokenType;
import com.gym.entity.User;
import com.gym.entity.VerificationToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface VerificationTokenRepository extends JpaRepository<VerificationToken, UUID> {
    Optional<VerificationToken> findByToken(String token);
    Optional<VerificationToken> findByTokenAndTokenType(String token, TokenType tokenType);
    List<VerificationToken> findByUserAndTokenTypeOrderByCreatedAtDesc(User user, TokenType tokenType);
    void deleteByUserAndTokenType(User user, TokenType tokenType);
}

