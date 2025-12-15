package com.god.introspect;

/**
 * Information about a class field.
 */
public record FieldInfo(
    String name,
    String type,
    boolean isStatic,
    boolean isFinal,
    boolean isPublic
) {}
