package com.taskflow.job.job;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;

/** DNS boundary for webhook validation; separable so rebinding cases can be tested deterministically. */
@FunctionalInterface
public interface WebhookAddressResolver {
    List<InetAddress> resolve(String host) throws UnknownHostException;
}
