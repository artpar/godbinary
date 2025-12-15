package com.god.introspect;

import java.util.List;

/**
 * Information about a class constructor.
 */
public record ConstructorInfo(
    List<ParameterInfo> parameters,
    boolean isPublic
) {}
