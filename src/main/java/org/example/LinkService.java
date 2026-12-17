package org.example;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
class LinkService {
    private static final Logger log = LoggerFactory.getLogger(LinkService.class);
    private final LinkRepository links;
    private final TransactionTemplate transactions;
    private final LinkCache cache;
    private final Clock clock;
    private final Duration defaultTtl;

    LinkService(LinkRepository links, TransactionTemplate transactions, LinkCache cache,
                Clock clock, @Value("${app.default-ttl}") Duration defaultTtl) {
        this.links = links;
        this.transactions = transactions;
        this.cache = cache;
        this.clock = clock;
        this.defaultTtl = defaultTtl;
    }

    record Result(String code, Instant expiresAt, boolean created) {}

    Result shorten(String url, Long seconds) {
        Duration ttl = seconds == null ? defaultTtl : Duration.ofSeconds(seconds);
        Result result;
        try {
            result = transactions.execute(status -> createOrReuse(url, ttl));
        } catch (DataIntegrityViolationException conflict) {
            // Concurrent inserts may both see an empty lookup. Retry after rollback.
            result = transactions.execute(status -> createOrReuse(url, ttl));
        }
        log.atInfo().addKeyValue("code", result.code()).addKeyValue("created", result.created())
                .log("Link shortened");
        return result;
    }

    private Result createOrReuse(String url, Duration ttl) {
        Link existing = links.findByUrl(url).orElse(null);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        if (existing != null) {
            if (existing.expiresAt.isAfter(now)) {
                return new Result(Base62.encode(existing.id), existing.expiresAt, false);
            }
            links.delete(existing);
            links.flush();
        }
        Link link = links.save(new Link(url, now.plus(ttl)));
        return new Result(Base62.encode(link.id), link.expiresAt, true);
    }

    String resolve(String code) {
        long id = Base62.decode(code);
        if (id == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Destination target = cache.get(code);
        // A renewed URL may have replaced this expired row under a new ID.
        boolean miss = target == null || !target.active(clock.instant());
        if (miss) {
            Link link = links.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            target = new Destination(link.url, link.expiresAt);
        }
        if (!target.active(clock.instant())) throw new ResponseStatusException(HttpStatus.GONE);
        if (miss) cache.put(code, target);
        return target.url();
    }
}
