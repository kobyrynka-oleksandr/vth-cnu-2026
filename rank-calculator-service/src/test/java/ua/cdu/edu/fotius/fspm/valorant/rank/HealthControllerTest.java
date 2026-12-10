package ua.cdu.edu.fotius.fspm.valorant.rank;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@MicronautTest
class HealthControllerTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    @DisplayName("WHEN GET /api/v1/health without token THEN 200 with status UP")
    void healthReturns200WithoutToken() {
        var res = client.toBlocking().exchange(HttpRequest.GET("/api/v1/health"), String.class);

        assertEquals(HttpStatus.OK, res.getStatus());
        assertTrue(res.body().contains("\"status\":\"UP\""), res.body());
        assertTrue(res.body().contains("\"service\":\"rank-calculator-service\""), res.body());
    }
}