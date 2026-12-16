package io.github.altusea.parentguard;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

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

    /**
     * Optional path of a JSON report file. Relative paths are resolved against the current
     * module's basedir. When set, a report is written for every outcome (including skipped
     * checks). For multi-module builds configure a per-module path such as
     * {@code ${project.build.directory}/parent-property-guard-report.json}.
     */
    @Parameter(property = "parentPropertyGuard.jsonReportFile")
    private File jsonReportFile;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        String modulePrefix = "[module " + project.getGroupId() + ":" + project.getArtifactId()
                + ":" + project.getVersion() + "] ";

        if (skip) {
            getLog().info(modulePrefix + "Skipping parent property check (parentPropertyGuard.skip=true).");
            writeReport(ModuleCheck.skippedReport(project), modulePrefix);
            return;
        }

        ModuleCheck.Result result = ModuleCheck.evaluate(project, excludedProperties, failOnViolation);
        if (CheckReport.STATUS_NOT_APPLICABLE.equals(result.status())) {
            getLog().info(modulePrefix + "Project has no parent POM; nothing to check.");
            writeReport(result.toReport(), modulePrefix);
            return;
        }
        if (CheckReport.STATUS_SKIPPED.equals(result.status())) {
            getLog().warn(modulePrefix + "The original POM model is not available; skipping parent property check.");
            writeReport(result.toReport(), modulePrefix);
            return;
        }
        if (CheckReport.STATUS_PASSED.equals(result.status())) {
            if (result.declaredProperties() == 0) {
                getLog().info(modulePrefix + "The current POM declares no properties; nothing to check.");
            } else {
                getLog().info(modulePrefix + "Checked " + result.declaredProperties() + " declared propert"
                        + (result.declaredProperties() == 1 ? "y" : "ies")
                        + " against parent " + parentLabel(result.parent()) + ": no property lowers a parent version.");
            }
            writeReport(result.toReport(), modulePrefix);
            return;
        }
        if (CheckReport.STATUS_VIOLATION.equals(result.status())) {
            for (PropertyOverrideChecker.Violation violation : result.violations()) {
                String message = modulePrefix + "Property '" + violation.property() + "' is set to "
                        + violation.currentValue() + " in the current POM, which is lower than "
                        + violation.parentValue() + " from parent " + parentLabel(result.parent()) + ".";
                if (failOnViolation) {
                    getLog().error(message);
                } else {
                    getLog().warn(message);
                }
            }
            writeReport(result.toReport(), modulePrefix);
            if (failOnViolation) {
                String names = result.violations().stream()
                        .map(PropertyOverrideChecker.Violation::property)
                        .collect(Collectors.joining(", "));
                throw new MojoFailureException("Found " + result.violations().size()
                        + " property override(s) below the parent POM's version: " + names);
            }
            return;
        }
        throw new MojoExecutionException("Unexpected parent property check status: " + result.status());
    }

    private void writeReport(CheckReport report, String modulePrefix) throws MojoExecutionException {
        if (jsonReportFile == null) {
            return;
        }
        Path target = jsonReportFile.toPath();
        if (!target.isAbsolute()) {
            target = project.getBasedir().toPath().resolve(target);
        }
        try {
            JsonReportWriter.write(target, report);
        } catch (IOException e) {
            throw new MojoExecutionException(
                    "Failed to write JSON report to " + target.toAbsolutePath() + ": " + e.getMessage(), e);
        }
        getLog().info(modulePrefix + "Wrote JSON report to " + target.toAbsolutePath());
    }

    private static String parentLabel(CheckReport.Module parent) {
        return parent.groupId() + ":" + parent.artifactId() + ":" + parent.version();
    }
}
