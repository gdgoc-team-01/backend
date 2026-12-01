package com.gdg.backend.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.dao.DataIntegrityViolationException;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long>{

    default void saveGoogleUser(User user) {
        try {
            saveAndFlush(user);
        } catch (DataIntegrityViolationException cause) {
            throw new GoogleAccountCreationException(cause);
        }
    }

    boolean existsByEmail(String email);
    boolean existsByEmailIgnoreCase(String email);
    boolean existsByNickname(String nickname);
    Optional<User> findByGoogleSubject(String googleSubject);
}
