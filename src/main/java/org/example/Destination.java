package org.example;

import java.time.Instant;

record Destination(String url, Instant expiresAt) {
    boolean active(Instant now) {
        return expiresAt.isAfter(now);
    }
}
