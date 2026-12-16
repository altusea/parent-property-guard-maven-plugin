package io.github.altusea.parentguard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.maven.artifact.versioning.ComparableVersion;

/**
 * Pure comparison logic, kept free of Maven project objects so it is easy to unit test.
 */
public final class PropertyOverrideChecker {

    /**
     * Matches values that look like a version: {@code 1}, {@code 1.2}, {@code 1.2.3},
     * {@code 1.0.0-SNAPSHOT}, {@code 2.1.0.RELEASE}, {@code 1.2.3-rc1+001}, ...
     */
    private static final Pattern VERSION_LIKE = Pattern.compile("^\\d+(?:[._+-][0-9A-Za-z]+)*$");

    private PropertyOverrideChecker() {
    }

    /**
     * Returns {@code true} when the value can safely be compared as a version.
     * Plain strings (encoding names, URLs, directory paths, unresolved {@code ${...}}
     * expressions, ...) are ignored by the checker.
     */
    public static boolean looksLikeVersion(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return !trimmed.isEmpty() && VERSION_LIKE.matcher(trimmed).matches();
    }

    public static int compareVersions(String left, String right) {
        return new ComparableVersion(left.trim()).compareTo(new ComparableVersion(right.trim()));
    }

    /**
     * Finds properties that are declared in the current POM, also exist in the effective
     * properties of the parent POM, and whose resolved current value is a lower version
     * than the parent's value.
     *
     * @param declaredInCurrent  properties written in the current POM itself
     * @param effectiveCurrent   effective (interpolated) properties of the current project
     * @param effectiveParent    effective (interpolated) properties of the parent project
     * @param excludedProperties property names that should never be reported
     */
    public static List<Violation> findLowerVersionOverrides(
            Map<String, String> declaredInCurrent,
            Map<String, String> effectiveCurrent,
            Map<String, String> effectiveParent,
            Collection<String> excludedProperties) {

        List<Violation> violations = new ArrayList<>();
        if (declaredInCurrent == null || effectiveParent == null) {
            return violations;
        }
        Set<String> excluded = excludedProperties == null
                ? Set.of()
                : new HashSet<>(excludedProperties);

        for (String property : declaredInCurrent.keySet()) {
            if (excluded.contains(property)) {
                continue;
            }
            String parentValue = effectiveParent.get(property);
            if (parentValue == null) {
                // The parent does not define this property, so the current POM is not
                // overriding anything.
                continue;
            }
            String currentValue = effectiveCurrent != null && effectiveCurrent.containsKey(property)
                    ? effectiveCurrent.get(property)
                    : declaredInCurrent.get(property);
            if (currentValue == null || Objects.equals(currentValue, parentValue)) {
                continue;
            }
            if (!looksLikeVersion(currentValue) || !looksLikeVersion(parentValue)) {
                // Only version-like values are comparable.
                continue;
            }
            if (compareVersions(currentValue, parentValue) < 0) {
                violations.add(new Violation(property, currentValue, parentValue));
            }
        }
        return violations;
    }

    /**
     * Converts a {@link java.util.Properties} instance to a plain map, preserving declaration order.
     */
    public static Map<String, String> toStringMap(java.util.Properties properties) {
        Map<String, String> result = new LinkedHashMap<>();
        if (properties != null) {
            for (String name : properties.stringPropertyNames()) {
                result.put(name, properties.getProperty(name));
            }
        }
        return result;
    }

    /** One property that lowers a version defined by the parent POM. */
    public record Violation(String property, String currentValue, String parentValue) {

        /** Short representation with both values, used in summaries. */
        public String describe() {
            return property + " (current=" + currentValue + ", parent=" + parentValue + ")";
        }
    }
}
