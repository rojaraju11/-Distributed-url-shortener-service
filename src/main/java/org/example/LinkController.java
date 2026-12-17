package org.example;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

@RestController
class LinkController {
    private final LinkService service;
    private final String baseUrl;

    LinkController(LinkService service, @Value("${app.base-url}") String baseUrl) {
        this.service = service;
        this.baseUrl = baseUrl.replaceFirst("/+$", "");
    }

    record Request(@NotBlank @Size(max = 2048) String url,
                   @Min(1) @Max(31536000) Long ttlSeconds) {}
    record Response(String code, String shortUrl, Instant expiresAt) {}

    @PostMapping("/api/links")
    ResponseEntity<Response> shorten(@Valid @RequestBody Request request) {
        validate(request.url());
        var result = service.shorten(request.url(), request.ttlSeconds());
        String shortUrl = baseUrl + "/" + result.code();
        return ResponseEntity.status(result.created() ? 201 : 200)
                .location(URI.create(shortUrl))
                .body(new Response(result.code(), shortUrl, result.expiresAt()));
    }

    private void validate(String url) {
        try {
            URI uri = URI.create(url);
            if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getRawUserInfo() == null
                    && uri.getPort() != 0 && uri.getPort() <= 65535) return;
        } catch (IllegalArgumentException ignored) {
            // Use the same public error for malformed and unsupported URLs.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide an HTTP(S) URL without credentials");
    }

    @GetMapping("/")
    ModelAndView home() {
        return new ModelAndView("forward:/ui/index.html");
    }

    @GetMapping("/{code}")
    ResponseEntity<Void> redirect(@PathVariable String code) {
        URI location = URI.create(service.resolve(code));
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.LOCATION, location.toASCIIString()).build();
    }
}
