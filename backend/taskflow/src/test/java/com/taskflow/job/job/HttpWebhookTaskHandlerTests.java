package com.taskflow.job.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class HttpWebhookTaskHandlerTests {
    @Test
    void connectsToPinnedAddressAndKeepsOriginalHostHeader() throws Exception {
        var receivedHost = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/hook", exchange -> {
            receivedHost.set(exchange.getRequestHeaders().getFirst("Host"));
            var response = "{\"accepted\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (var output = exchange.getResponseBody()) { output.write(response); }
        });
        server.start();
        try {
            var loopback = InetAddress.getByAddress("webhook.test", new byte[] { 127, 0, 0, 1 });
            var validator = new JobTargetValidator(new TaskTypeCatalog(), new ObjectMapper(), host -> List.of(loopback)) {
                @Override public List<InetAddress> validateWebhookTarget(Map<String, Object> target) {
                    // Test-only override permits a loopback listener; production validation rejects it.
                    return List.of(loopback);
                }
            };
            var handler = new HttpWebhookTaskHandler(validator, new ObjectMapper());
            var target = Map.<String, Object>of("kind", "HTTP", "method", "GET",
                    "url", "http://webhook.test:" + server.getAddress().getPort() + "/hook");

            var result = handler.execute(target, Duration.ofSeconds(3));

            assertThat(result).containsEntry("statusCode", 200)
                    .containsEntry("responseBody", "{\"accepted\":true}")
                    .containsEntry("responseTruncated", false);
            assertThat(receivedHost.get()).isEqualTo("webhook.test:" + server.getAddress().getPort());
        } finally {
            server.stop(0);
        }
    }
}
