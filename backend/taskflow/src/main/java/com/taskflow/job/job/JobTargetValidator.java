package com.taskflow.job.job;

import java.net.InetAddress;
import java.net.URI;
import java.util.List;
import java.util.Map;

import com.taskflow.job.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class JobTargetValidator {

    private static final List<String> METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE");
    private static final List<String> SENSITIVE_HEADERS = List.of("authorization", "cookie", "proxy-authorization", "x-api-key");
    private final TaskTypeCatalog taskTypes;
    private final ObjectMapper objectMapper;
    private final WebhookAddressResolver addressResolver;

    public JobTargetValidator(TaskTypeCatalog taskTypes, ObjectMapper objectMapper, WebhookAddressResolver addressResolver) {
        this.taskTypes = taskTypes;
        this.objectMapper = objectMapper;
        this.addressResolver = addressResolver;
    }

    public String validate(Map<String, Object> target) {
        validateSize(target);
        var kind = string(target.get("kind"));
        if ("TASK".equals(kind)) {
            var taskType = string(target.get("taskType"));
            if (taskType == null || !taskTypes.contains(taskType)) {
                throw badRequest("UNKNOWN_TASK_TYPE", "The requested task type is not registered");
            }
            if (!(target.get("payload") instanceof Map<?, ?>)) {
                throw badRequest("INVALID_TASK_PAYLOAD", "Task payload must be a JSON object");
            }
            return taskType;
        }
        if ("HTTP".equals(kind)) {
            validateHttpTarget(target);
            return "http.webhook";
        }
        throw badRequest("INVALID_TARGET", "Target kind must be TASK or HTTP");
    }

    /** Resolves and validates once for the execution client, which pins these addresses for its connection. */
    public List<InetAddress> validateWebhookTarget(Map<String, Object> target) {
        validateSize(target);
        if (!"HTTP".equals(string(target.get("kind"))))
            throw badRequest("INVALID_TARGET", "Webhook target kind must be HTTP");
        return validateHttpTarget(target);
    }

    private void validateSize(Map<String, Object> target) {
        try {
            if (objectMapper.writeValueAsBytes(target).length > 64 * 1024)
                throw badRequest("PAYLOAD_TOO_LARGE", "Job target must not exceed 64 KiB");
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw badRequest("INVALID_TARGET", "Job target could not be serialized");
        }
    }

    private List<InetAddress> validateHttpTarget(Map<String, Object> target) {
        var method = string(target.get("method"));
        if (method == null || !METHODS.contains(method.toUpperCase(java.util.Locale.ROOT))) {
            throw badRequest("INVALID_HTTP_METHOD", "Webhook method is not supported");
        }
        var url = string(target.get("url"));
        URI uri;
        try {
            uri = URI.create(url == null ? "" : url);
            var scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    || uri.getHost() == null || uri.getUserInfo() != null) {
                throw badRequest("INVALID_WEBHOOK_URL", "Webhook URL must be an absolute HTTP or HTTPS URL without embedded credentials");
            }
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw badRequest("INVALID_WEBHOOK_URL", "Webhook URL could not be validated");
        }
        var host = uri.getHost();
        if (host.equalsIgnoreCase("localhost") || host.endsWith(".localhost") || host.endsWith(".local")) {
            throw badRequest("UNSAFE_WEBHOOK_HOST", "Webhook host resolves to a local address");
        }
        if (target.get("headers") instanceof Map<?, ?> headers) {
            for (var key : headers.keySet()) {
                if (key instanceof String name && SENSITIVE_HEADERS.contains(name.toLowerCase(java.util.Locale.ROOT))) {
                    throw badRequest("WEBHOOK_CREDENTIALS_UNSUPPORTED", "Credential headers are not accepted until a secret store is configured");
                }
            }
        }
        return resolvePublicAddresses(host);
    }

    private List<InetAddress> resolvePublicAddresses(String host) {
        try {
            var addresses = addressResolver.resolve(host);
            if (addresses.isEmpty() || addresses.stream().anyMatch(JobTargetValidator::isUnsafeAddress))
                throw badRequest("UNSAFE_WEBHOOK_HOST", "Webhook host resolves to a private or local address");
            return List.copyOf(addresses);
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw badRequest("INVALID_WEBHOOK_URL", "Webhook host could not be resolved");
        }
    }

    private static boolean isUnsafeAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) return true;
        var bytes = address.getAddress();
        if (bytes.length == 4) {
            int a = Byte.toUnsignedInt(bytes[0]);
            int b = Byte.toUnsignedInt(bytes[1]);
            int c = Byte.toUnsignedInt(bytes[2]);
            return a == 0 || a >= 224 || (a == 100 && b >= 64 && b <= 127)
                    || (a == 192 && (b == 0 || b == 88 && c == 99 || b == 168))
                    || (a == 198 && (b == 18 || b == 19 || b == 51 && c == 100))
                    || (a == 203 && b == 0 && c == 113);
        }
        if (bytes.length == 16) {
            int first = Byte.toUnsignedInt(bytes[0]);
            int second = Byte.toUnsignedInt(bytes[1]);
            // Only globally routed 2000::/3 addresses are candidates; exclude docs, 6to4 and NAT64.
            if ((first & 0xe0) != 0x20) return true;
            if (second == 0x01 && (Byte.toUnsignedInt(bytes[2]) & 0xfe) == 0x00) return true; // conservative 2001::/23
            if (second == 0x01 && Byte.toUnsignedInt(bytes[2]) == 0x0d
                    && Byte.toUnsignedInt(bytes[3]) == 0xb8) return true; // 2001:db8::/32 documentation
            if (first == 0x20 && second == 0x02) return true; // 6to4
            if (first == 0x3f && second == 0xff && (Byte.toUnsignedInt(bytes[2]) & 0xf0) == 0x00)
                return true; // 3fff::/20 documentation
        }
        return false;
    }

    private static String string(Object value) { return value instanceof String text ? text : null; }

    private static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }
}
