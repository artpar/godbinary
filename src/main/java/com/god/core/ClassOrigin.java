package com.god.core;

/**
 * Origin classification for classes tracked by the registry.
 */
public enum ClassOrigin {
    /** Classes that exist before GOD starts (JDK, libraries, original application) */
    BUILT_IN,

    /** Classes created by GOD during self-modification */
    CREATED,

    /** Built-in classes that have been modified by GOD */
    MODIFIED
}
