package com.taskflow.job.job;

import java.net.InetAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.UnknownHostException;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Bounded webhook adapter. It pins validated DNS answers and never follows redirects. */
@Component
public class HttpWebhookTaskHandler implements TaskHandler {
    private static final int MAX_RESPONSE_BYTES = 4096;
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private final JobTargetValidator validator;
    private final ObjectMapper mapper;

    public HttpWebhookTaskHandler(JobTargetValidator validator, ObjectMapper mapper) {
        this.validator = validator;
        this.mapper = mapper;
    }

    @Override public boolean supports(String type) { return "http.webhook".equals(type); }

    @Override
    public Map<String, Object> execute(Map<String, Object> target, Duration timeout) {
        var addresses = validator.validateWebhookTarget(target);
        var url = String.valueOf(target.get("url"));
        var uri = URI.create(url);
        var method = String.valueOf(target.get("method")).toUpperCase(java.util.Locale.ROOT);
        try {
            var requestBuilder = new Request.Builder().url(url);
            if (target.get("headers") instanceof Map<?, ?> headers) {
                headers.forEach((key, value) -> {
                    if (!(key instanceof String name) || !(value instanceof String text))
                        throw new TaskExecutionException("INVALID_WEBHOOK_HEADERS", "Webhook headers must be string values");
                    requestBuilder.header(name, text);
                });
            }
            var bodyValue = target.get("body");
            RequestBody body = bodyValue == null ? null : RequestBody.create(mapper.writeValueAsString(bodyValue), JSON);
            if (body == null && List.of("POST", "PUT", "PATCH").contains(method))
                body = RequestBody.create(new byte[0], JSON);
            var request = requestBuilder.method(method, body).build();

            var client = newPinnedClient(uri.getHost(), addresses, timeout);
            try (Response response = client.newCall(request).execute()) {
                var responseStream = response.body() == null ? java.io.InputStream.nullInputStream()
                        : response.body().byteStream();
                try (var stream = responseStream) {
                    var bytes = stream.readNBytes(MAX_RESPONSE_BYTES + 1);
                    var responseBody = new String(bytes, 0, Math.min(bytes.length, MAX_RESPONSE_BYTES),
                            java.nio.charset.StandardCharsets.UTF_8);
                    if (!response.isSuccessful()) {
                        throw new TaskExecutionException("WEBHOOK_HTTP_" + response.code(),
                                "Webhook responded with HTTP " + response.code());
                    }
                    var result = new LinkedHashMap<String, Object>();
                    result.put("statusCode", response.code());
                    result.put("responseBody", responseBody);
                    result.put("responseTruncated", bytes.length > MAX_RESPONSE_BYTES);
                    return result;
                }
            }
        } catch (TaskExecutionException exception) {
            throw exception;
        } catch (InterruptedIOException exception) {
            var interrupted = Thread.currentThread().isInterrupted();
            throw new TaskExecutionException(interrupted ? "WEBHOOK_INTERRUPTED" : "WEBHOOK_TIMEOUT",
                    interrupted ? "Webhook request was interrupted" : "Webhook request timed out", exception);
        } catch (Exception exception) {
            throw new TaskExecutionException("WEBHOOK_FAILED", "Webhook request failed", exception);
        }
    }

    private static OkHttpClient newPinnedClient(String targetHost, List<InetAddress> validatedAddresses,
            Duration timeout) {
        return new OkHttpClient.Builder()
                .dns(host -> {
                    if (!targetHost.equalsIgnoreCase(host)) throw new UnknownHostException("Unexpected webhook DNS lookup");
                    return validatedAddresses;
                })
                .proxy(Proxy.NO_PROXY)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(Duration.ofSeconds(Math.min(5, timeout.toSeconds())))
                .readTimeout(timeout)
                .writeTimeout(timeout)
                .callTimeout(timeout)
                .build();
    }
}
