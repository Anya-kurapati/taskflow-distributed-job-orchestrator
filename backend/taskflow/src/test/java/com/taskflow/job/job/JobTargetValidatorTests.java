package com.taskflow.job.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.taskflow.job.common.ApiException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class JobTargetValidatorTests {
    @Test
    void resolvesOnceAndReturnsTheExactValidatedAnswersForConnectionPinning() throws Exception {
        var lookups = new AtomicInteger();
        var publicAddress = InetAddress.getByAddress("webhook.example", new byte[] { 8, 8, 8, 8 });
        var laterReboundAddress = InetAddress.getByAddress("webhook.example", new byte[] { 127, 0, 0, 1 });
        WebhookAddressResolver resolver = host -> lookups.getAndIncrement() == 0
                ? List.of(publicAddress) : List.of(laterReboundAddress);
        var validator = new JobTargetValidator(new TaskTypeCatalog(), new ObjectMapper(), resolver);

        var addresses = validator.validateWebhookTarget(webhookTarget());

        assertThat(addresses).containsExactly(publicAddress);
        assertThat(lookups).hasValue(1);
    }

    @Test
    void rejectsAHostnameWhenAnyResolvedAddressIsUnsafe() throws Exception {
        var publicAddress = InetAddress.getByAddress("mixed.example", new byte[] { 8, 8, 4, 4 });
        var privateAddress = InetAddress.getByAddress("mixed.example", new byte[] { 10, 1, 2, 3 });
        var validator = new JobTargetValidator(new TaskTypeCatalog(), new ObjectMapper(),
                host -> List.of(publicAddress, privateAddress));

        assertThatThrownBy(() -> validator.validateWebhookTarget(webhookTarget()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("private or local address");
    }

    @Test
    void rejectsIPv6DocumentationAndSpecialUseRanges() throws Exception {
        for (var address : List.of(InetAddress.getByName("2001:2::1"), InetAddress.getByName("3fff::1"),
                InetAddress.getByName("2001:db8::1"))) {
            var validator = new JobTargetValidator(new TaskTypeCatalog(), new ObjectMapper(), host -> List.of(address));
            assertThatThrownBy(() -> validator.validateWebhookTarget(webhookTarget()))
                    .as("reject %s", address.getHostAddress())
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("private or local address");
        }
    }

    private static Map<String, Object> webhookTarget() {
        return Map.of("kind", "HTTP", "method", "GET", "url", "https://webhook.example/hook");
    }
}
