# URL Shortener

Java 21 and Spring Boot REST service for creating time-limited links. Runs locally with file-backed H2 and a bounded in-memory cache. Redis is optional.

## Run

Install JDK 21 and Maven 3.9.x. From the project root run

```sh
mvn clean package
java -jar target/distributed-url-shortner-service-1.0-SNAPSHOT.jar
```

Alternatively run `mvn spring-boot:run`. The default address is http://localhost:8080. H2 stores links under `./data` relative to the working directory. Run one process per database file. Stop with Ctrl+C.

## HTTP API

### POST /api/links

Send JSON with an absolute HTTP or HTTPS URL (maximum 2048 characters, host required, no credentials). Optional `ttlSeconds` accepts 1 through 31536000 seconds and defaults to seven days.

```sh
curl -i http://localhost:8080/api/links -H 'Content-Type: application/json' -d '{"url":"https://example.org/docs?q=java","ttlSeconds":3600}'
```

PowerShell equivalent

```powershell
$link = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/links -ContentType application/json -Body '{"url":"https://example.org/docs?q=java","ttlSeconds":3600}'
curl.exe -i $link.shortUrl
```

Example response

```json
{"code":"1","shortUrl":"http://localhost:8080/1","expiresAt":"2026-12-17T16:00:00Z"}
```

A new link returns **201**. Repeating the exact URL before expiry returns **200** with the original code and expiry, even if another TTL is requested. Both responses include the short URL in `Location`. After expiry, submitting the URL again replaces the old row and allocates a fresh code.

### GET /{code}

```sh
curl -i http://localhost:8080/1
```

Substitute the returned code. A valid link returns **302** with the destination in `Location` and `Cache-Control: no-store`. Codes are case-sensitive.

| Status | Meaning |
| --- | --- |
| 400 | Invalid URL, JSON or TTL |
| 404 | Unknown, malformed or replaced code |
| 410 | Expired link still present in H2 |
| 429 | Client quota exceeded. Retry after the seconds in `Retry-After` |
| 500 | Unexpected server failure |

Controller errors use Spring Problem Details JSON with fields including `status`, `title` and `instance`.

## Architecture

```text
HTTP -> RateLimiter -> LinkController -> LinkService
                                         |-- Base62
                                         |-- LinkRepository -> H2
                                         |-- LinkCache -> Redis or Caffeine
```

- **Writes** use a transaction and lock an existing URL row. A unique URL index resolves simultaneous first inserts. The losing transaction retries once after rollback. H2 identity values become compact Base62 codes. The primary key supports direct lookup after decoding.
- **Reads** use cache-aside. On a miss or expired cache value the service loads H2, checks expiry and caches active destinations. Redis TTL is capped by the remaining link lifetime. Memory entries use a fixed TTL and an absolute expiry check.
- **Limits** apply across endpoints per remote IP per UTC minute within one JVM. Atomic counters share a bounded cache. Structured JSON logs include creation outcome and code.
- **Storage** uses Hibernate schema updates for local development. An expiry index supports future cleanup. Unused expired rows remain until replaced.

## Configuration

Override `src/main/resources/application.properties` with Spring command-line arguments such as `--server.port=9090 --app.base-url=http://localhost:9090`.

| Property | Default | Purpose |
| --- | --- | --- |
| app.base-url | http://localhost:8080 | Public origin used for links |
| app.default-ttl | 7d | Lifetime when omitted |
| app.requests-per-minute | 120 | Combined client quota |
| app.cache.redis | false | Enable Redis with memory fallback |
| app.cache.ttl | 10m | Cache lifetime |
| app.cache.namespace | local-links | Redis key prefix |
| spring.datasource.url | jdbc:h2:file:./data/links | Database location |

For an existing local Redis instance run

```sh
java -jar target/distributed-url-shortner-service-1.0-SNAPSHOT.jar --app.cache.redis=true --spring.data.redis.host=localhost --spring.data.redis.port=6379
```

Use a distinct namespace for each database and **change it when resetting H2** to avoid stale mappings if IDs restart. Redis connection and command timeouts default here to 500 ms. Failed cache operations fall back to local memory and can add latency.

## Performance Benchmarks

| k6 benchmark | Scope |
|---|---|
| Environment | One local application instance with a warm cache |
| Workload | Both runs used the same short URL. k6 checked for HTTP 302 without following the redirect. |
| Rate limit | Temporarily raised from 120 to 1,000,000 requests per minute per client with `--app.requests-per-minute=1000000` |

| Metric | 10 VUs | 100 VUs |
|---|---:|---:|
| Duration | 30s | 60s |
| Total redirects | 117,276 | 229,787 |
| Throughput | 3,909 req/s | 3,829 req/s |
| Average latency | 2.33 ms | 24.82 ms |
| P95 latency | 6 ms | 45.57 ms |
| Success rate | 100% | 100% |
| Error rate | 0% | 0% |

| Highlight | Result |
|---|---|
| Successful redirects | **347,063** across both tests |
| Sustained throughput | **Over 3,800 requests/sec** with 100 virtual users |
| Request failures | **Zero** across both tests |

| Step | Command or instruction |
|---|---|
| Prepare | Start the local service with the temporary quota above. Replace `CODE` with an active short code and request the short URL once to warm the cache. |
| 10 VUs | `k6 run --vus 10 --duration 30s -e SHORT_URL=http://localhost:8080/CODE load/redirect.js` |
| 100 VUs | `k6 run --vus 100 --duration 60s -e SHORT_URL=http://localhost:8080/CODE load/redirect.js` |
| Restore quota | Restart the service without the override to restore the default of 120 requests per minute. |

## Tests and scope

`mvn test` runs JUnit 5 unit tests and Spring MockMvc integration tests with isolated in-memory H2. Mockito simulates Redis operations and failures. No external services are required. See [interview notes](INTERVIEW_NOTES.md) for concurrency, trade-offs and production considerations.

The [reference repository](https://github.com/Jay-Lokhande/scalable-url-shortener#license) declares MIT in its README. GitHub metadata did not identify a license and the root listing had no standalone license file. Only the architecture was consulted. This implementation was written independently.
