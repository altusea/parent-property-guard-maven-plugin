package io.github.altusea.parentguard;

import java.util.List;

/**
 * Data model of the optional JSON report. It contains no Maven types so it can be
 * serialized and unit tested without a Maven runtime.
 */
public record CheckReport(
        int schemaVersion,
        String status,
        boolean buildFailed,
        Module module,
        Module parent,
        int declaredProperties,
        List<PropertyOverrideChecker.Violation> violations) {

    public static final int CURRENT_SCHEMA_VERSION = 1;

    public static final String STATUS_PASSED = "passed";
    public static final String STATUS_VIOLATION = "violation";
    public static final String STATUS_SKIPPED = "skipped";
    public static final String STATUS_NOT_APPLICABLE = "not-applicable";

    public CheckReport {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }

    /** Maven coordinates of a checked module or its parent. */
    public record Module(String groupId, String artifactId, String version) {
    }
}
