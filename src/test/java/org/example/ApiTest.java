package org.example;

import java.time.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:test", "app.cache.redis=false"})
@AutoConfigureMockMvc
class ApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired LinkService service;
    @MockitoBean Clock clock;

    @Test
    void homePage() throws Exception {
        when(clock.instant()).thenReturn(Instant.EPOCH);
        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(forwardedUrl("/ui/index.html"));
        mvc.perform(get("/ui/index.html")).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"));
    }

    @Test
    void lifecycle() throws Exception {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        when(clock.instant()).thenReturn(start);
        String body = """
                {"url":"https://example.org/path?q=1","ttlSeconds":5}
                """;
        var response = mvc.perform(post("/api/links").contentType("application/json").content(body))
                .andExpect(status().isCreated()).andReturn().getResponse();
        String code = mapper.readTree(response.getContentAsString()).get("code").asText();
        assertEquals("http://localhost:8080/" + code, response.getHeader("Location"));
        mvc.perform(post("/api/links").contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(code));
        for (int i = 0; i < 2; i++) {
            mvc.perform(get("/" + code)).andExpect(status().isFound())
                    .andExpect(header().string("Location", "https://example.org/path?q=1"));
        }
        when(clock.instant()).thenReturn(start.plusSeconds(5));
        mvc.perform(get("/" + code)).andExpect(status().isGone());
        mvc.perform(post("/api/links").contentType("application/json").content(body))
                .andExpect(status().isCreated());
        mvc.perform(get("/" + code)).andExpect(status().isNotFound());
    }

    @Test
    void rejectsBadRequests() throws Exception {
        when(clock.instant()).thenReturn(Instant.EPOCH);
        for (String body : new String[]{"{}", "{", "{\"url\":\"ftp://example.org\"}",
                "{\"url\":\"https://example.org\",\"ttlSeconds\":0}"}) {
            mvc.perform(post("/api/links").contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/unknown")).andExpect(status().isNotFound());
    }

    @Test
    void concurrentDuplicatesShareOneCode() throws Exception {
        when(clock.instant()).thenReturn(Instant.EPOCH);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var tasks = IntStream.range(0, 16)
                    .mapToObj(i -> pool.submit(() -> service.shorten("https://example.net", null))).toList();
            var codes = new java.util.HashSet<String>();
            int created = 0;
            for (var task : tasks) {
                var result = task.get(10, TimeUnit.SECONDS);
                codes.add(result.code());
                if (result.created()) created++;
            }
            assertEquals(1, created);
            assertEquals(1, codes.size());
        }
    }
}
