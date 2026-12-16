package io.github.altusea.parentguard;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.maven.model.Model;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;

/**
 * Checks that properties written in the current POM do not override a property of the
 * parent POM with a lower version than the parent defines.
 */
@Mojo(name = "check", defaultPhase = LifecyclePhase.VALIDATE, requiresProject = true, threadSafe = true)
public class CheckParentPropertiesMojo extends AbstractMojo {

    /** The project under inspection. */
    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    /** Skip the check entirely (e.g. {@code -DparentPropertyGuard.skip=true}). */
    @Parameter(property = "parentPropertyGuard.skip", defaultValue = "false")
    private boolean skip;

    /**
     * Whether a violation should fail the build. When set to {@code false}, violations are
     * only logged as warnings.
     */
    @Parameter(property = "parentPropertyGuard.failOnViolation", defaultValue = "true")
    private boolean failOnViolation;

    /**
     * Property names that must never be reported. Useful for properties whose values
     * happen to look like versions but are not versions (for example API level markers).
     */
    @Parameter(property = "parentPropertyGuard.excludedProperties")
    private List<String> excludedProperties = new ArrayList<>();

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        String modulePrefix = "[module " + project.getGroupId() + ":" + project.getArtifactId()
                + ":" + project.getVersion() + "] ";

        if (skip) {
            getLog().info(modulePrefix + "Skipping parent property check (parentPropertyGuard.skip=true).");
            return;
        }

        MavenProject parent = project.getParent();
        if (parent == null) {
            getLog().info(modulePrefix + "Project has no parent POM; nothing to check.");
            return;
        }

        Model originalModel = project.getOriginalModel();
        if (originalModel == null || originalModel.getProperties() == null) {
            getLog().warn(modulePrefix + "The original POM model is not available; skipping parent property check.");
            return;
        }

        Map<String, String> declaredInCurrent = PropertyOverrideChecker.toStringMap(originalModel.getProperties());
        if (declaredInCurrent.isEmpty()) {
            getLog().info(modulePrefix + "The current POM declares no properties; nothing to check.");
            return;
        }

        Map<String, String> effectiveCurrent = PropertyOverrideChecker.toStringMap(project.getProperties());
        // The direct parent's effective properties already include properties inherited from
        // the parent's own ancestors (grandparent POMs and above). Values overridden by the
        // direct parent win. This is intentional: a property defined only in a grandparent is
        // still part of the baseline a child must not lower.
        Map<String, String> effectiveParent = PropertyOverrideChecker.toStringMap(parent.getProperties());

        List<PropertyOverrideChecker.Violation> violations = PropertyOverrideChecker.findLowerVersionOverrides(
                declaredInCurrent, effectiveCurrent, effectiveParent, excludedProperties);

        String parentLabel = parent.getGroupId() + ":" + parent.getArtifactId() + ":" + parent.getVersion();
        if (violations.isEmpty()) {
            getLog().info(modulePrefix + "Checked " + declaredInCurrent.size() + " declared propert"
                    + (declaredInCurrent.size() == 1 ? "y" : "ies")
                    + " against parent " + parentLabel + ": no property lowers a parent version.");
            return;
        }

        for (PropertyOverrideChecker.Violation violation : violations) {
            String message = modulePrefix + "Property '" + violation.property() + "' is set to " + violation.currentValue()
                    + " in the current POM, which is lower than " + violation.parentValue()
                    + " from parent " + parentLabel + ".";
            if (failOnViolation) {
                getLog().error(message);
            } else {
                getLog().warn(message);
            }
        }

        if (failOnViolation) {
            String names = violations.stream()
                    .map(PropertyOverrideChecker.Violation::property)
                    .collect(Collectors.joining(", "));
            throw new MojoFailureException("Found " + violations.size()
                    + " property override(s) below the parent POM's version: " + names);
        }
    }
}
