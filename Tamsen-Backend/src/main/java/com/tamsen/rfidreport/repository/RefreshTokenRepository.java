// ================================================================
// FILE: repository/RefreshTokenRepository.java  — keep existing
// ================================================================
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.RefreshToken;
import com.tamsen.rfidreport.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    //Optional<RefreshToken> findByToken(String token);
    int deleteByUser(User user);
   // void deleteByToken(String refreshToken);



    // ═══════════════════════════════════════════════════════════════════════
// ADD THESE METHODS TO YOUR EXISTING RefreshTokenRepository.java
// ═══════════════════════════════════════════════════════════════════════

    // Find all active (non-revoked, non-expired) tokens for a user
    @Query("SELECT rt FROM RefreshToken rt "
            + "WHERE rt.user.id = :userId "
            + "AND rt.isRevoked = false "
            + "AND (rt.expiryDate IS NULL OR rt.expiryDate > CURRENT_TIMESTAMP) "
            + "ORDER BY rt.createdAt ASC")
    List<RefreshToken> findActiveTokensByUserId(@Param("userId") Long userId);

    // Find by token string
    Optional<RefreshToken> findByToken(String token);

    // Delete by token (used in old logout — keep for backward compat)
    void deleteByToken(String token);

    // Cleanup: delete expired or revoked tokens older than cutoff
    @Modifying
    @Query("DELETE FROM RefreshToken rt WHERE "
            + "(rt.isRevoked = true OR rt.expiryDate < CURRENT_TIMESTAMP) "
            + "AND rt.createdAt < :cutoff")
    int deleteExpiredAndRevokedBefore(@Param("cutoff") LocalDateTime cutoff);

    // Count active sessions per user (for session limit enforcement)
    @Query("SELECT COUNT(rt) FROM RefreshToken rt "
            + "WHERE rt.user.id = :userId "
            + "AND rt.isRevoked = false "
            + "AND (rt.expiryDate IS NULL OR rt.expiryDate > CURRENT_TIMESTAMP)")
    long countActiveSessionsByUserId(@Param("userId") Long userId);
}



















/*
package com.tamsen.rfidreport.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tamsen.rfidreport.model.RefreshToken;
import com.tamsen.rfidreport.model.User;

import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    Optional<RefreshToken> findByToken(String token);
    int deleteByUser(User user);

    void deleteByToken(String refreshToken);

}
*/
