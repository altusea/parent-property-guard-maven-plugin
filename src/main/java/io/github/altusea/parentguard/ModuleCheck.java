package io.github.altusea.parentguard;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.apache.maven.model.Model;
import org.apache.maven.project.MavenProject;

/**
 * Evaluates the property overrides of one module. Shared by the per-module {@code check}
 * goal and the reactor-wide {@code check-aggregate} goal.
 */
public final class ModuleCheck {

    private ModuleCheck() {
    }

    public static Result evaluate(
            MavenProject project,
            Collection<String> excludedProperties,
            boolean failOnViolation) {

        CheckReport.Module module = coordinates(project);
        MavenProject parent = project.getParent();
        if (parent == null) {
            return new Result(CheckReport.STATUS_NOT_APPLICABLE, false, module, null, 0, List.of());
        }

        CheckReport.Module parentModule = coordinates(parent);
        Model originalModel = project.getOriginalModel();
        if (originalModel == null || originalModel.getProperties() == null) {
            return new Result(CheckReport.STATUS_SKIPPED, false, module, parentModule, 0, List.of());
        }

        Map<String, String> declaredInCurrent =
                PropertyOverrideChecker.toStringMap(originalModel.getProperties());
        if (declaredInCurrent.isEmpty()) {
            return new Result(CheckReport.STATUS_PASSED, false, module, parentModule, 0, List.of());
        }

        Map<String, String> effectiveCurrent =
                PropertyOverrideChecker.toStringMap(project.getProperties());
        // The direct parent's effective properties already include properties inherited from
        // the parent's own ancestors (grandparent POMs and above). Values overridden by the
        // direct parent win. This is intentional: a property defined only in a grandparent is
        // still part of the baseline a child must not lower.
        Map<String, String> effectiveParent =
                PropertyOverrideChecker.toStringMap(parent.getProperties());

        List<PropertyOverrideChecker.Violation> violations =
                PropertyOverrideChecker.findLowerVersionOverrides(
                        declaredInCurrent, effectiveCurrent, effectiveParent, excludedProperties);

        boolean buildFailed = !violations.isEmpty() && failOnViolation;
        String status = violations.isEmpty()
                ? CheckReport.STATUS_PASSED
                : CheckReport.STATUS_VIOLATION;
        return new Result(
                status,
                buildFailed,
                module,
                parentModule,
                declaredInCurrent.size(),
                violations);
    }

    /** Report entry for a module whose check was skipped. */
    public static CheckReport skippedReport(MavenProject project) {
        CheckReport.Module module = coordinates(project);
        MavenProject parent = project.getParent();
        return new CheckReport(
                CheckReport.CURRENT_SCHEMA_VERSION,
                CheckReport.STATUS_SKIPPED,
                false,
                module,
                parent == null ? null : coordinates(parent),
                0,
                List.of());
    }

    public static CheckReport.Module coordinates(MavenProject project) {
        return new CheckReport.Module(project.getGroupId(), project.getArtifactId(), project.getVersion());
    }

    /** Result of checking one module. */
    public record Result(
            String status,
            boolean buildFailed,
            CheckReport.Module module,
            CheckReport.Module parent,
            int declaredProperties,
            List<PropertyOverrideChecker.Violation> violations) {

        public Result {
            violations = violations == null ? List.of() : List.copyOf(violations);
        }

        public CheckReport toReport() {
            return new CheckReport(
                    CheckReport.CURRENT_SCHEMA_VERSION,
                    status,
                    buildFailed,
                    module,
                    parent,
                    declaredProperties,
                    violations);
        }
    }
}
