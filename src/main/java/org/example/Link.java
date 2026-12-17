package org.example;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "links", indexes = @Index(name = "idx_expiry", columnList = "expires_at"))
class Link {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false, unique = true, length = 2048)
    String url;

    @Column(name = "expires_at", nullable = false)
    Instant expiresAt;

    protected Link() {}

    Link(String url, Instant expiresAt) {
        this.url = url;
        this.expiresAt = expiresAt;
    }
}
