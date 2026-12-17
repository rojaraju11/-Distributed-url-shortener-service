# URL shortener interview guide

## Opening answer

A client posts a URL and an optional lifetime. H2 assigns a positive integer, and I encode it with a 62-character alphabet. A redirect decodes the code, checks the cache, and falls back to a primary-key lookup. A link expires at an absolute UTC instant. Every redirect checks that deadline, even on cache hits.

## Walk through a request

1. `RateLimiter` counts requests from the socket address. `LinkController` validates the body and parses the URI without visiting it.
2. `LinkService.shorten` opens a transaction. An active match returns its original expiry. Keeping this deadline prevents another caller from extending or shortening a shared link.
3. For an expired match, delete and flush before inserting. Flushing releases the unique URL value inside the transaction. A rollback restores the previous row.
4. The controller returns the code, public URL and UTC deadline. Configuring the public origin avoids constructing links from an arbitrary Host header.
5. On GET, a temporary redirect with no-store keeps future requests subject to expiry checks. A permanent cached redirect could outlive the link.

## Likely follow-up questions

**Why Base62?** Each digit holds 62 possible values. With the chosen alphabet, decimal 61 becomes Z and 62 becomes 10. Repeated division encodes in O(log₆₂ n) time. Decoding multiplies by 62 and adds each digit. Positive Java longs need at most 11 characters. Invalid digits, overflow and leading zeroes are rejected. One ID has one canonical code, so there is no second code column to synchronize.

**Are the links private?** Sequential IDs are easy to enumerate. Use random high-entropy tokens plus a unique index and collision retries for harder-to-guess links. Private resources still need authorization. A public redirect service also needs abuse reporting, destination screening and operational controls.

**What if two clients submit the same URL?** A row lock protects an existing match. For an absent URL, both transactions can try to insert. Only one can commit under the unique constraint. The other retries in a fresh transaction because the original transaction can be marked rollback-only. The current retry covers any integrity violation once. A persistent failure propagates. Gaps in generated IDs are harmless.

**Why exact string equality?** URL path case, query order and escaping can affect application behavior. Preserving the submitted string avoids merging distinct targets. Equivalent spellings may consume separate rows.

**How do you avoid stale redirects?** Destinations are immutable for a given ID. Recreating an expired URL uses a new ID. A stale expired cache entry triggers a database lookup, distinguishing a retained expired row (410) from a removed row (404). Redis TTL reduces storage, while the application enforces the deadline. The local cache holds up to 10,000 entries.

**What happens during a Redis outage?** A failed read can fall back to memory, then H2. Failed writes populate memory. Redis is attempted again on the next request, so sustained outages add latency. A circuit breaker could reduce repeated timeouts. Concurrent misses can also send multiple reads to H2.

**How strong is the rate limit?** Atomic increments prevent lost updates within one window. A client can use two quotas across a minute boundary. Clients behind NAT share an address. Eviction under high cardinality can reset a counter. The 50,000-window cap bounds memory. For multiple replicas consider a gateway or atomic Redis counters with expiry and a trusted proxy policy.

**Which indexes matter?** Redirect misses use the primary key. Duplicate checks use the unique URL index. The expiry index costs extra writes and would support bounded cleanup batches. No cleanup task runs today. At larger scale, measure index size and read latency before considering a URL digest with collision checks.

## What would you verify before scaling?

Move file H2 to a shared database with managed migrations. Recheck locking and identity allocation under that database's isolation rules. Exercise real Redis TTL, failover and namespace isolation. Measure throughput, cache hit ratio, database load, error rate and p95/p99 latency under hot-key, cold-cache and outage scenarios. Repeat across replicas and test quota consistency. Local concurrency tests alone cannot establish distributed capacity.
