package io.github.altusea.parentguard;

import java.util.List;

/**
 * Reactor-wide JSON report: one entry per module.
 */
public record AggregateReport(
        int schemaVersion,
        String status,
        boolean buildFailed,
        List<CheckReport> modules) {

    public static final int CURRENT_SCHEMA_VERSION = 2;

    public AggregateReport {
        modules = modules == null ? List.of() : List.copyOf(modules);
    }
}
