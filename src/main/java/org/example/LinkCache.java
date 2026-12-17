package org.example;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
class LinkCache {
    private static final Logger log = LoggerFactory.getLogger(LinkCache.class);
    private final Cache<String, Destination> memory;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final Duration ttl;
    private final String prefix;
    private final boolean enabled;

    LinkCache(StringRedisTemplate redis, ObjectMapper mapper, Clock clock,
              @Value("${app.cache.redis}") boolean enabled,
              @Value("${app.cache.ttl}") Duration ttl,
              @Value("${app.cache.namespace}") String namespace) {
        this.redis = redis;
        this.mapper = mapper;
        this.clock = clock;
        this.enabled = enabled;
        this.ttl = ttl;
        this.prefix = namespace + ":";
        memory = Caffeine.newBuilder().maximumSize(10000).expireAfterWrite(ttl).build();
    }

    Destination get(String code) {
        if (enabled) {
            try {
                String json = redis.opsForValue().get(prefix + code);
                if (json != null) return mapper.readValue(json, Destination.class);
            } catch (DataAccessException | JsonProcessingException e) {
                log.warn("Redis read failed, checking memory");
            }
        }
        return memory.getIfPresent(code);
    }

    void put(String code, Destination target) {
        Duration remaining = Duration.between(clock.instant(), target.expiresAt());
        if (remaining.toMillis() <= 0) return;
        if (enabled) {
            try {
                Duration lifetime = remaining.compareTo(ttl) < 0 ? remaining : ttl;
                redis.opsForValue().set(prefix + code, mapper.writeValueAsString(target), lifetime);
                return;
            } catch (DataAccessException | JsonProcessingException e) {
                log.warn("Redis write failed, using memory");
            }
        }
        memory.put(code, target);
    }
}
