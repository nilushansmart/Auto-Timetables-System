package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.PasswordSetupToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PasswordSetupTokenRepository extends JpaRepository<PasswordSetupToken, Long> {
    Optional<PasswordSetupToken> findByToken(String token);
    List<PasswordSetupToken> findByUserIdInAndUsedAtIsNull(Collection<Long> userIds);
}
