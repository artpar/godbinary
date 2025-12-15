package com.god.introspect;

import java.util.List;

/**
 * Information about a class method.
 */
public record MethodInfo(
    String name,
    List<ParameterInfo> parameters,
    String returnType,
    boolean isStatic,
    boolean isPublic
) {}
