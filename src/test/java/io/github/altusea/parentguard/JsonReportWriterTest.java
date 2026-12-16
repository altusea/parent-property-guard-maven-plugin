package io.github.altusea.parentguard;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonReportWriterTest {

    @Test
    void writesSchemaWithViolations() {
        CheckReport report = new CheckReport(
                CheckReport.CURRENT_SCHEMA_VERSION,
                CheckReport.STATUS_VIOLATION,
                true,
                new CheckReport.Module("com.example", "child", "1.0.0"),
                new CheckReport.Module("com.example", "parent", "2.0.0"),
                3,
                List.of(new PropertyOverrideChecker.Violation("junit.version", "5.9.0", "5.10.2")));

        String expected = """
                {
                  "schemaVersion": 1,
                  "status": "violation",
                  "buildFailed": true,
                  "module": {
                    "groupId": "com.example",
                    "artifactId": "child",
                    "version": "1.0.0"
                  },
                  "parent": {
                    "groupId": "com.example",
                    "artifactId": "parent",
                    "version": "2.0.0"
                  },
                  "declaredProperties": 3,
                  "violations": [
                    {
                      "property": "junit.version",
                      "currentValue": "5.9.0",
                      "parentValue": "5.10.2"
                    }
                  ]
                }
                """;

        assertEquals(expected, JsonReportWriter.toJson(report));
    }

    @Test
    void writesNullParentAndEmptyViolations() {
        CheckReport report = new CheckReport(
                CheckReport.CURRENT_SCHEMA_VERSION,
                CheckReport.STATUS_NOT_APPLICABLE,
                false,
                new CheckReport.Module("com.example", "child", "1.0.0"),
                null,
                0,
                List.of());

        String expected = """
                {
                  "schemaVersion": 1,
                  "status": "not-applicable",
                  "buildFailed": false,
                  "module": {
                    "groupId": "com.example",
                    "artifactId": "child",
                    "version": "1.0.0"
                  },
                  "parent": null,
                  "declaredProperties": 0,
                  "violations": []
                }
                """;

        assertEquals(expected, JsonReportWriter.toJson(report));
    }

    @Test
    void writesAggregateReportWithOneEntryPerModule() {
        AggregateReport report = new AggregateReport(
                AggregateReport.CURRENT_SCHEMA_VERSION,
                CheckReport.STATUS_VIOLATION,
                true,
                List.of(
                        new CheckReport(
                                CheckReport.CURRENT_SCHEMA_VERSION,
                                CheckReport.STATUS_PASSED,
                                false,
                                new CheckReport.Module("com.example", "a", "1.0.0"),
                                new CheckReport.Module("com.example", "root", "1.0.0"),
                                5,
                                List.of()),
                        new CheckReport(
                                CheckReport.CURRENT_SCHEMA_VERSION,
                                CheckReport.STATUS_VIOLATION,
                                true,
                                new CheckReport.Module("com.example", "b", "1.0.0"),
                                new CheckReport.Module("com.example", "root", "1.0.0"),
                                7,
                                List.of(new PropertyOverrideChecker.Violation(
                                        "junit.version", "5.9.0", "5.10.2")))));

        String expected = """
                {
                  "schemaVersion": 2,
                  "status": "violation",
                  "buildFailed": true,
                  "moduleCount": 2,
                  "modules": [
                    {
                      "status": "passed",
                      "buildFailed": false,
                      "module": {
                        "groupId": "com.example",
                        "artifactId": "a",
                        "version": "1.0.0"
                      },
                      "parent": {
                        "groupId": "com.example",
                        "artifactId": "root",
                        "version": "1.0.0"
                      },
                      "declaredProperties": 5,
                      "violations": []
                    },
                    {
                      "status": "violation",
                      "buildFailed": true,
                      "module": {
                        "groupId": "com.example",
                        "artifactId": "b",
                        "version": "1.0.0"
                      },
                      "parent": {
                        "groupId": "com.example",
                        "artifactId": "root",
                        "version": "1.0.0"
                      },
                      "declaredProperties": 7,
                      "violations": [
                        {
                          "property": "junit.version",
                          "currentValue": "5.9.0",
                          "parentValue": "5.10.2"
                        }
                      ]
                    }
                  ]
                }
                """;

        assertEquals(expected, JsonReportWriter.toJson(report));
    }

    @Test
    void escapesJsonStrings() {
        assertEquals("\"a\\\"b\\\\c\\n\\t\\u0001\"", JsonReportWriter.quote("a\"b\\c\n\t\u0001"));
        assertEquals("null", JsonReportWriter.quote(null));
    }

    @Test
    void writesFileAndCreatesParentDirectories(@TempDir Path tempDir) throws Exception {
        CheckReport report = new CheckReport(
                CheckReport.CURRENT_SCHEMA_VERSION,
                CheckReport.STATUS_PASSED,
                false,
                new CheckReport.Module("com.example", "child", "1.0.0"),
                null,
                2,
                List.of());
        Path target = tempDir.resolve("nested/reports/check.json");

        JsonReportWriter.write(target, report);

        assertEquals(JsonReportWriter.toJson(report), Files.readString(target, StandardCharsets.UTF_8));
    }
}
