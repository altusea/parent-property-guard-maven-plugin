package io.github.altusea.parentguard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PropertyOverrideCheckerTest {

    @Test
    void reportsPropertyWhoseVersionIsLowerThanParent() {
        List<PropertyOverrideChecker.Violation> violations = PropertyOverrideChecker.findLowerVersionOverrides(
                Map.of("junit.version", "5.9.0"),
                Map.of("junit.version", "5.9.0"),
                Map.of("junit.version", "5.10.2"),
                List.of());

        assertEquals(1, violations.size());
        assertEquals(new PropertyOverrideChecker.Violation("junit.version", "5.9.0", "5.10.2"), violations.get(0));
    }

    @Test
    void ignoresHigherEqualNewNonVersionAndExcludedProperties() {
        Map<String, String> declared = new LinkedHashMap<>();
        declared.put("higher.version", "34.0.0-jre");
        declared.put("equal.version", "3.14.0");
        declared.put("new.version", "1.0.0");
        declared.put("encoding", "UTF-8");
        declared.put("excluded.version", "1.0.0");
        declared.put("unresolved.version", "${revision}");

        Map<String, String> parent = new LinkedHashMap<>();
        parent.put("higher.version", "33.0.0-jre");
        parent.put("equal.version", "3.14.0");
        parent.put("encoding", "UTF-8");
        parent.put("excluded.version", "2.0.0");
        parent.put("unresolved.version", "2.0.0");

        List<PropertyOverrideChecker.Violation> violations = PropertyOverrideChecker.findLowerVersionOverrides(
                declared, declared, parent, Set.of("excluded.version"));

        assertTrue(violations.isEmpty(), () -> "Unexpected violations: " + violations);
    }

    @Test
    void onlyReportsPropertiesThatExistInParent() {
        List<PropertyOverrideChecker.Violation> violations = PropertyOverrideChecker.findLowerVersionOverrides(
                Map.of("local.version", "1.0.0"),
                Map.of("local.version", "1.0.0"),
                Map.of("other.version", "2.0.0"),
                List.of());

        assertTrue(violations.isEmpty());
    }

    @Test
    void usesResolvedCurrentValueWhenOriginalValueIsAnExpression() {
        List<PropertyOverrideChecker.Violation> violations = PropertyOverrideChecker.findLowerVersionOverrides(
                Map.of("foo.version", "${foo.base.version}"),
                Map.of("foo.version", "1.2.0", "foo.base.version", "1.2.0"),
                Map.of("foo.version", "2.0.0"),
                List.of());

        assertEquals(1, violations.size());
        assertEquals("1.2.0", violations.get(0).currentValue());
        assertEquals("2.0.0", violations.get(0).parentValue());
    }

    @Test
    void violationDescriptionContainsCurrentAndParentValues() {
        PropertyOverrideChecker.Violation violation =
                new PropertyOverrideChecker.Violation("junit.version", "5.9.0", "5.10.2");

        assertEquals("junit.version (current=5.9.0, parent=5.10.2)", violation.describe());
    }

    @Test
    void qualifiersAreComparedLikeMavenVersions() {
        assertTrue(PropertyOverrideChecker.compareVersions("1.0.0-SNAPSHOT", "1.0.0") < 0);
        assertTrue(PropertyOverrideChecker.compareVersions("1.0.0-rc1", "1.0.0") < 0);
        assertEquals(0, PropertyOverrideChecker.compareVersions("1.0.0", "1.0.0.RELEASE"));
        assertTrue(PropertyOverrideChecker.compareVersions("1.9", "1.10") < 0);
        assertEquals(0, PropertyOverrideChecker.compareVersions("1.0", "1.0.0"));
        assertTrue(PropertyOverrideChecker.compareVersions("2.0.0", "1.99.99") > 0);
    }

    @Test
    void versionDetectionRejectsPlainText() {
        assertTrue(PropertyOverrideChecker.looksLikeVersion("1.0.0"));
        assertTrue(PropertyOverrideChecker.looksLikeVersion(" 5.10.2 "));
        assertFalse(PropertyOverrideChecker.looksLikeVersion("UTF-8"));
        assertFalse(PropertyOverrideChecker.looksLikeVersion("${revision}"));
        assertFalse(PropertyOverrideChecker.looksLikeVersion("release"));
        assertFalse(PropertyOverrideChecker.looksLikeVersion(""));
        assertFalse(PropertyOverrideChecker.looksLikeVersion(null));
        assertFalse(PropertyOverrideChecker.looksLikeVersion("java.util.concurrent"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1.0", "1.2.3", "1.0.0-SNAPSHOT", "5.10.2", "2.1.0.RELEASE", "1.2.3-rc1+build.5", "1_2_3"})
    void acceptsVersionLikeValues(String value) {
        assertTrue(PropertyOverrideChecker.looksLikeVersion(value), value);
    }
}
