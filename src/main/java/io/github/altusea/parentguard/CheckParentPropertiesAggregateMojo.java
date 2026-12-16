package io.github.altusea.parentguard;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;

/**
 * Checks all projects of the reactor and writes one JSON report containing every module.
 * Bind this goal once on the aggregator/root POM with {@code <inherited>false</inherited>}
 * so it runs only at the root of a full-reactor build.
 */
@Mojo(name = "check-aggregate", defaultPhase = LifecyclePhase.VALIDATE, aggregator = true,
        requiresProject = true, threadSafe = true)
public class CheckParentPropertiesAggregateMojo extends AbstractMojo {

    /** The aggregator project executing this goal. */
    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    /** All projects in the current reactor. */
    @Parameter(defaultValue = "${reactorProjects}", readonly = true, required = true)
    private List<MavenProject> reactorProjects;

    /** Skip the aggregate check (e.g. {@code -DparentPropertyGuard.skip=true}). */
    @Parameter(property = "parentPropertyGuard.skip", defaultValue = "false")
    private boolean skip;

    /**
     * Whether any violation should fail the build. When set to {@code false}, violations
     * are only logged as warnings and the report has {@code buildFailed=false}.
     */
    @Parameter(property = "parentPropertyGuard.failOnViolation", defaultValue = "true")
    private boolean failOnViolation;

    /**
     * Property names that must never be reported. This setting applies to every module in
     * the aggregate check.
     */
    @Parameter(property = "parentPropertyGuard.excludedProperties")
    private List<String> excludedProperties = new ArrayList<>();

    /**
     * Optional path of the aggregate JSON report file. Relative paths are resolved against
     * the aggregator project's basedir.
     */
    @Parameter(property = "parentPropertyGuard.aggregateReportFile")
    private File aggregateReportFile;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skip) {
            List<CheckReport> skippedReports = reactorProjects.stream()
                    .map(ModuleCheck::skippedReport)
                    .toList();
            AggregateReport aggregate = new AggregateReport(
                    AggregateReport.CURRENT_SCHEMA_VERSION,
                    CheckReport.STATUS_SKIPPED,
                    false,
                    skippedReports);
            writeReport(aggregate);
            getLog().info("Skipped parent property check for all modules (parentPropertyGuard.skip=true).");
            return;
        }

        List<CheckReport> moduleReports = new ArrayList<>();
        int totalViolations = 0;

        for (MavenProject moduleProject : reactorProjects) {
            String modulePrefix = modulePrefix(moduleProject);

            if (isSkippedByProject(moduleProject)) {
                getLog().info(modulePrefix + "Skipping parent property check (parentPropertyGuard.skip=true).");
                moduleReports.add(ModuleCheck.skippedReport(moduleProject));
                continue;
            }

            ModuleCheck.Result result = ModuleCheck.evaluate(moduleProject, excludedProperties, failOnViolation);
            moduleReports.add(result.toReport());

            if (CheckReport.STATUS_NOT_APPLICABLE.equals(result.status())) {
                getLog().info(modulePrefix + "Project has no parent POM; nothing to check.");
            } else if (CheckReport.STATUS_SKIPPED.equals(result.status())) {
                getLog().warn(modulePrefix
                        + "The original POM model is not available; skipping parent property check.");
            } else if (CheckReport.STATUS_PASSED.equals(result.status())) {
                if (result.declaredProperties() == 0) {
                    getLog().info(modulePrefix + "The current POM declares no properties; nothing to check.");
                } else {
                    getLog().info(modulePrefix + "Checked " + result.declaredProperties() + " declared propert"
                            + (result.declaredProperties() == 1 ? "y" : "ies")
                            + " against parent " + parentLabel(result.parent())
                            + ": no property lowers a parent version.");
                }
            } else if (CheckReport.STATUS_VIOLATION.equals(result.status())) {
                for (PropertyOverrideChecker.Violation violation : result.violations()) {
                    String message = modulePrefix + "Property '" + violation.property() + "': current value "
                            + violation.currentValue() + " is lower than parent value "
                            + violation.parentValue() + " from parent " + parentLabel(result.parent()) + ".";
                    if (failOnViolation) {
                        getLog().error(message);
                    } else {
                        getLog().warn(message);
                    }
                }
                totalViolations += result.violations().size();
            } else {
                throw new MojoExecutionException("Unexpected parent property check status: " + result.status());
            }
        }

        AggregateReport aggregate = new AggregateReport(
                AggregateReport.CURRENT_SCHEMA_VERSION,
                aggregateStatus(moduleReports),
                moduleReports.stream().anyMatch(CheckReport::buildFailed),
                moduleReports);
        writeReport(aggregate);

        if (totalViolations > 0) {
            long violatingModuleCount = moduleReports.stream()
                    .filter(r -> CheckReport.STATUS_VIOLATION.equals(r.status()))
                    .count();
            String details = moduleReports.stream()
                    .filter(r -> CheckReport.STATUS_VIOLATION.equals(r.status()))
                    .map(r -> r.module().artifactId() + " [" + r.violations().stream()
                            .map(PropertyOverrideChecker.Violation::describe)
                            .collect(Collectors.joining(", ")) + "]")
                    .collect(Collectors.joining(", "));
            String message = "Found " + totalViolations
                    + " property override(s) below the parent POM's version in "
                    + violatingModuleCount + " module(s): " + details;
            if (failOnViolation) {
                throw new MojoFailureException(message);
            }
            getLog().warn(message);
        } else {
            getLog().info("Checked " + moduleReports.size()
                    + " module(s): no property lowers a parent version.");
        }
    }

    private void writeReport(AggregateReport report) throws MojoExecutionException {
        if (aggregateReportFile == null) {
            return;
        }
        Path target = aggregateReportFile.toPath();
        if (!target.isAbsolute()) {
            target = project.getBasedir().toPath().resolve(target);
        }
        try {
            JsonReportWriter.write(target, report);
        } catch (IOException e) {
            throw new MojoExecutionException(
                    "Failed to write aggregate JSON report to " + target.toAbsolutePath() + ": "
                            + e.getMessage(), e);
        }
        getLog().info("Wrote aggregate JSON report to " + target.toAbsolutePath());
    }

    private static boolean isSkippedByProject(MavenProject moduleProject) {
        Properties properties = moduleProject.getProperties();
        if (properties == null) {
            return false;
        }
        String value = properties.getProperty("parentPropertyGuard.skip");
        return value != null && Boolean.parseBoolean(value.trim());
    }

    private static String aggregateStatus(List<CheckReport> moduleReports) {
        if (moduleReports.stream().anyMatch(r -> CheckReport.STATUS_VIOLATION.equals(r.status()))) {
            return CheckReport.STATUS_VIOLATION;
        }
        if (moduleReports.stream().anyMatch(r -> CheckReport.STATUS_PASSED.equals(r.status()))) {
            return CheckReport.STATUS_PASSED;
        }
        if (moduleReports.stream().anyMatch(r -> CheckReport.STATUS_SKIPPED.equals(r.status()))) {
            return CheckReport.STATUS_SKIPPED;
        }
        return CheckReport.STATUS_NOT_APPLICABLE;
    }

    private static String modulePrefix(MavenProject moduleProject) {
        return "[module " + moduleProject.getGroupId() + ":" + moduleProject.getArtifactId()
                + ":" + moduleProject.getVersion() + "] ";
    }

    private static String parentLabel(CheckReport.Module parent) {
        return parent.groupId() + ":" + parent.artifactId() + ":" + parent.version();
    }
}
