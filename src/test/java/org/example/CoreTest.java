package org.example;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoreTest {
    @Test
    void base62Boundaries() {
        assertEquals("10", Base62.encode(62));
        for (long id : new long[]{1, 9, 10, 35, 36, 61, 62, 3844, Long.MAX_VALUE}) {
            assertEquals(id, Base62.decode(Base62.encode(id)));
        }
        for (String invalid : new String[]{"", "01", "-", "ZZZZZZZZZZZ"}) {
            assertEquals(0, Base62.decode(invalid));
        }
    }

    @Test
    void parallelLimitAndReset() {
        var limiter = new RateLimiter(Clock.systemUTC(), 15);
        assertEquals(15, IntStream.range(0, 500).parallel().filter(i -> limiter.allow("a", 59)).count());
        assertTrue(limiter.allow("b", 59));
        assertTrue(limiter.allow("a", 60));
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisExpiryAndFallback() throws Exception {
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        var mapper = new ObjectMapper().findAndRegisterModules();
        var cache = new LinkCache(redis, mapper, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
                true, Duration.ofMinutes(1), "test");
        var target = new Destination("https://example.com", Instant.ofEpochSecond(5));
        cache.put("a", target);
        String json = mapper.writeValueAsString(target);
        verify(values).set("test:a", json, Duration.ofSeconds(5));
        when(values.get("test:a")).thenReturn(json);
        assertEquals(target, cache.get("a"));
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("offline"));
        cache.put("b", target);
        assertEquals(target, cache.get("b"));
    }
}
