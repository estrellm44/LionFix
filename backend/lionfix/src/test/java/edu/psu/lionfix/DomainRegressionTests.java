package edu.psu.lionfix;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DomainRegressionTests {

    @TempDir
    Path outputDirectory;

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "assignment.AssignmentTests",
        "duplicate.DuplicateTests",
        "notification.NotificationTests",
        "triage.TriageTests",
        "validation.ValidationTests",
        "workflow.WorkflowTests"
    })
    void runStandaloneSuite(String suite) throws Exception {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Path output = outputDirectory.resolve("suite.log");
        // Run in a child JVM so a suite's System.exit cannot stop Surefire.
        Process process = new ProcessBuilder(
                java.toString(), "-cp", System.getProperty("java.class.path"), suite)
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();

        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), suite + " timed out");
            String results = Files.readString(output);
            assertEquals(0, process.exitValue(), () -> suite + " failed:\n" + results);
            System.out.println(suite + " " + results.lines().reduce((previous, line) -> line).orElse(""));
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }
}
