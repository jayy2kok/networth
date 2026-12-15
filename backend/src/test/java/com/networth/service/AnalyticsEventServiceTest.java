package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.networth.config.AnalyticsProperties;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.RequestMatcher;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class AnalyticsEventServiceTest {

  private static final String SEND_URL = "https://analytics.example.org/api/send";

  private final ObjectMapper objectMapper = new ObjectMapper();
  private RestClient.Builder restClientBuilder;
  private MockRestServiceServer server;
  private AnalyticsProperties properties;
  private AnalyticsEventService service;
  private RequestCapture capture;

  @BeforeEach
  void setUp() {
    restClientBuilder = RestClient.builder();
    server = MockRestServiceServer.bindTo(restClientBuilder).build();
    properties = new AnalyticsProperties();
    properties.setUmamiUrl("https://analytics.example.org/");
    properties.setWebsiteId("website-1");
    properties.setHostname("https://networth.example.org");
    service =
        new AnalyticsEventService(
            restClientBuilder, properties, new SynchronousExecutorService());
    capture = new RequestCapture(objectMapper);
  }

  @Test
  void loginEventCarriesExpectedPayloadAndStablePseudonymousDistinctId() {
    expectEvents(2);

    service.trackLogin("user-1");
    service.trackLogin("user-1");
    server.verify();

    assertEquals(2, capture.bodies.size());
    for (JsonNode body : capture.bodies) {
      assertEquals("event", body.get("type").asText());
      JsonNode payload = body.get("payload");
      assertEquals("website-1", payload.get("website").asText());
      assertEquals("networth.example.org", payload.get("hostname").asText());
      assertEquals("/", payload.get("url").asText());
      assertEquals("login", payload.get("name").asText());
      assertFalse(payload.has("session"));
    }
    String firstDistinctId = distinctIdOf(0);
    assertEquals(firstDistinctId, distinctIdOf(1));
    assertEquals(5, UUID.fromString(firstDistinctId).version());
  }

  @Test
  void blankHostnameIsOmittedFromPayload() {
    properties.setHostname("   ");
    expectEvents(1);

    service.trackLogin("user-1");
    server.verify();

    assertFalse(capture.bodies.getFirst().get("payload").has("hostname"));
  }

  @Test
  void eachActivityFiresTheExpectedEventName() {
    expectEvents(5);

    service.trackLogin("u");
    service.trackCasImport("u", true);
    service.trackCasImport("u", false);
    service.trackZerodhaSync("u", true);
    service.trackZerodhaSync("u", false);
    server.verify();

    assertEquals(
        List.of(
            "login",
            "cas_import_completed",
            "cas_import_failed",
            "zerodha_sync_completed",
            "zerodha_sync_failed"),
        names());
  }

  @Test
  void differentUsersMapToDifferentAnonymousDistinctIds() {
    expectEvents(2);

    service.trackLogin("user-1");
    service.trackCasImport("user-2", true);
    server.verify();

    assertNotEquals(distinctIdOf(0), distinctIdOf(1));
  }

  @Test
  void analyticsOutageNeverBreaksTheCaller() {
    server
        .expect(requestTo(SEND_URL))
        .andRespond(withException(new IOException("analytics unreachable")));

    service.trackLogin("user-1"); // must not throw
    server.verify();
  }

  @Test
  void unconfiguredAnalyticsSendsNothing() {
    AnalyticsEventService disabled =
        new AnalyticsEventService(
            restClientBuilder, new AnalyticsProperties(), new SynchronousExecutorService());

    disabled.trackLogin("user-1");
    disabled.trackCasImport("user-1", true);
    disabled.trackZerodhaSync("user-1", false);

    // Any attempted request would be rejected by the mock server as unexpected.
    server.verify();
  }

  @Test
  void blankOrNullUserIdSendsNothingEvenWhenConfigured() {
    service.trackLogin(null);
    service.trackCasImport("", true);
    server.verify();
  }

  /** Registers {@code count} identical {@code /api/send} expectations via the shared capture. */
  private void expectEvents(int count) {
    for (int i = 0; i < count; i++) {
      server
          .expect(requestTo(SEND_URL))
          .andExpect(header(HttpHeaders.USER_AGENT, AnalyticsEventService.TRACKER_USER_AGENT))
          .andExpect(capture)
          .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
    }
  }

  private String distinctIdOf(int index) {
    return capture.bodies.get(index).get("payload").get("id").asText();
  }

  private List<String> names() {
    return capture.bodies.stream()
        .map(body -> body.get("payload").get("name").asText())
        .toList();
  }

  /** Records every matched request body so the test can assert on the exact payloads sent. */
  private static class RequestCapture implements RequestMatcher {
    private final ObjectMapper objectMapper;
    private final List<JsonNode> bodies = new ArrayList<>();

    RequestCapture(ObjectMapper objectMapper) {
      this.objectMapper = objectMapper;
    }

    @Override
    public void match(ClientHttpRequest request) throws IOException {
      String body = ((MockClientHttpRequest) request).getBodyAsString();
      bodies.add(objectMapper.readTree(body));
    }
  }

  /** Runs queued work inline so payload assertions happen deterministically on the test thread. */
  private static final class SynchronousExecutorService extends AbstractExecutorService {
    @Override
    public void execute(Runnable command) {
      command.run();
    }

    @Override
    public void shutdown() {}

    @Override
    public List<Runnable> shutdownNow() {
      return List.of();
    }

    @Override
    public boolean isShutdown() {
      return false;
    }

    @Override
    public boolean isTerminated() {
      return false;
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) {
      return true;
    }
  }
}