package com.god.introspect;

import java.time.Instant;

/**
 * Information about a managed instance.
 */
public record InstanceInfo(
    String id,
    String className,
    Instant createdAt
) {}
