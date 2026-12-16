package io.github.altusea.parentguard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Writes {@link CheckReport} and {@link AggregateReport} instances as pretty-printed JSON
 * using only the JDK, so the plugin does not gain an extra runtime dependency just for
 * reporting.
 */
public final class JsonReportWriter {

    private JsonReportWriter() {
    }

    /**
     * Writes a single-module report as UTF-8 JSON, creating missing parent directories.
     */
    public static void write(Path target, CheckReport report) throws IOException {
        writeContent(target, toJson(report));
    }

    /**
     * Writes an aggregate report as UTF-8 JSON, creating missing parent directories.
     */
    public static void write(Path target, AggregateReport report) throws IOException {
        writeContent(target, toJson(report));
    }

    public static String toJson(CheckReport report) {
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"schemaVersion\": ").append(report.schemaVersion()).append(",\n");
        appendReportBody(json, report, 2);
        json.append("\n}\n");
        return json.toString();
    }

    public static String toJson(AggregateReport report) {
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"schemaVersion\": ").append(report.schemaVersion()).append(",\n");
        json.append("  \"status\": ").append(quote(report.status())).append(",\n");
        json.append("  \"buildFailed\": ").append(report.buildFailed()).append(",\n");
        json.append("  \"moduleCount\": ").append(report.modules().size()).append(",\n");
        json.append("  \"modules\": [");
        List<CheckReport> modules = report.modules();
        if (!modules.isEmpty()) {
            json.append('\n');
            for (int i = 0; i < modules.size(); i++) {
                json.append("    {\n");
                appendReportBody(json, modules.get(i), 6);
                json.append("\n    }");
                if (i + 1 < modules.size()) {
                    json.append(',');
                }
                json.append('\n');
            }
            json.append("  ");
        }
        json.append("]\n");
        json.append("}\n");
        return json.toString();
    }

    private static void writeContent(Path target, String content) throws IOException {
        Path absolute = target.toAbsolutePath();
        Path directory = absolute.getParent();
        if (directory != null) {
            Files.createDirectories(directory);
        }
        Files.writeString(absolute, content, StandardCharsets.UTF_8);
    }

    private static void appendReportBody(StringBuilder json, CheckReport report, int indent) {
        String pad = " ".repeat(indent);
        json.append(pad).append("\"status\": ").append(quote(report.status())).append(",\n");
        json.append(pad).append("\"buildFailed\": ").append(report.buildFailed()).append(",\n");
        json.append(pad).append("\"module\": ");
        appendModule(json, report.module(), indent);
        json.append(",\n");
        json.append(pad).append("\"parent\": ");
        appendModule(json, report.parent(), indent);
        json.append(",\n");
        json.append(pad).append("\"declaredProperties\": ").append(report.declaredProperties()).append(",\n");
        json.append(pad).append("\"violations\": [");
        List<PropertyOverrideChecker.Violation> violations = report.violations();
        if (!violations.isEmpty()) {
            json.append('\n');
            String itemPad = " ".repeat(indent + 2);
            String fieldPad = " ".repeat(indent + 4);
            for (int i = 0; i < violations.size(); i++) {
                PropertyOverrideChecker.Violation violation = violations.get(i);
                json.append(itemPad).append("{\n");
                json.append(fieldPad).append("\"property\": ").append(quote(violation.property())).append(",\n");
                json.append(fieldPad).append("\"currentValue\": ").append(quote(violation.currentValue())).append(",\n");
                json.append(fieldPad).append("\"parentValue\": ").append(quote(violation.parentValue())).append('\n');
                json.append(itemPad).append('}');
                if (i + 1 < violations.size()) {
                    json.append(',');
                }
                json.append('\n');
            }
            json.append(pad);
        }
        json.append(']');
    }

    private static void appendModule(StringBuilder json, CheckReport.Module module, int indent) {
        if (module == null) {
            json.append("null");
            return;
        }
        String fieldIndent = " ".repeat(indent + 2);
        String closeIndent = " ".repeat(indent);
        json.append("{\n");
        json.append(fieldIndent).append("\"groupId\": ").append(quote(module.groupId())).append(",\n");
        json.append(fieldIndent).append("\"artifactId\": ").append(quote(module.artifactId())).append(",\n");
        json.append(fieldIndent).append("\"version\": ").append(quote(module.version())).append('\n');
        json.append(closeIndent).append('}');
    }

    static String quote(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder escaped = new StringBuilder(value.length() + 2);
        escaped.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\b' -> escaped.append("\\b");
                case '\f' -> escaped.append("\\f");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (c < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) c));
                    } else {
                        escaped.append(c);
                    }
                }
            }
        }
        escaped.append('"');
        return escaped.toString();
    }
}
