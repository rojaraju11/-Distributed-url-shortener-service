package org.example;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

interface LinkRepository extends JpaRepository<Link, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Link> findByUrl(String url);
}
