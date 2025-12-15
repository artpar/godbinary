package com.god.introspect;

/**
 * Information about a method or constructor parameter.
 */
public record ParameterInfo(
    String name,
    String type,
    int index
) {}
