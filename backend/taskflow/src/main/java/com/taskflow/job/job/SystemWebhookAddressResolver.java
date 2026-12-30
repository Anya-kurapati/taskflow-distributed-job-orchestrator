package com.taskflow.job.job;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;

import org.springframework.stereotype.Component;

/** Uses the JVM resolver; callers validate and pin this exact answer for the outbound connection. */
@Component
public class SystemWebhookAddressResolver implements WebhookAddressResolver {
    @Override
    public List<InetAddress> resolve(String host) throws UnknownHostException {
        return List.copyOf(Arrays.asList(InetAddress.getAllByName(host)));
    }
}
