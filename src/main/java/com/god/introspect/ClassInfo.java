package com.god.introspect;

import java.util.List;

/**
 * Information about a class including its constructors, methods, and fields.
 */
public record ClassInfo(
    String name,
    String packageName,
    String fullName,
    List<ConstructorInfo> constructors,
    List<MethodInfo> methods,
    List<FieldInfo> fields,
    boolean isInterface,
    boolean isAbstract,
    boolean isEnum
) {}
