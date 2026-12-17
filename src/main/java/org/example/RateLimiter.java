package org.example;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Component
class RateLimiter implements HandlerInterceptor, WebMvcConfigurer {
    private record Window(String address, long minute) {}
    private final Cache<Window, AtomicInteger> counts = Caffeine.newBuilder()
            .maximumSize(50000).expireAfterWrite(Duration.ofMinutes(2)).build();
    private final Clock clock;
    private final int limit;

    RateLimiter(Clock clock, @Value("${app.requests-per-minute}") int limit) {
        this.clock = clock;
        this.limit = limit;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).excludePathPatterns("/error");
    }

    boolean allow(String address, long seconds) {
        Window key = new Window(address, seconds / 60);
        return counts.get(key, ignored -> new AtomicInteger()).incrementAndGet() <= limit;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        long seconds = clock.instant().getEpochSecond();
        if (!allow(request.getRemoteAddr(), seconds)) {
            response.setHeader("Retry-After", Long.toString(60 - seconds % 60));
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        return true;
    }
}
