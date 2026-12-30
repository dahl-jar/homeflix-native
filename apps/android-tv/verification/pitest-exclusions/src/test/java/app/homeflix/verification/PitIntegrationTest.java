package app.homeflix.verification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.tools.ToolProvider;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

final class PitIntegrationTest {
    private static final String MODULE = ":fixture";
    private static final String POLICY = """
            package sample;
            public final class Policy {
                public Policy() { }
                public static int choose(int input) {
                    if (input < 0) {
                        return -1;
                    }
                    if (input > 10) {
                        return 2;
                    }
                    return 1;
                }
                public static int compilerOnly() {
                    return 1;
                }
            }
            """;
    private static final String TEST = """
            package sample;
            public class PolicyTest {
                @org.junit.jupiter.api.Test
                void should_choose_positive() {
                    new Policy();
                    org.junit.jupiter.api.Assertions.assertEquals(1, Policy.choose(1));
                }
            }
            """;
    private static final int GENERATED_LINE = 14;
    private static final int PROCESS_TIMEOUT_SECONDS = 60;

    @TempDir
    Path directory;
    private Path classes;
    private Path manifests;
    private String fingerprint;

    @BeforeEach
    void compileFixture() throws Exception {
        this.compileFixture(PitIntegrationTest.TEST);
    }

    private void compileFixture(String testSource) throws Exception {
        this.classes = Files.createDirectories(this.directory.resolve("classes"));
        this.manifests = Files.createDirectories(this.directory.resolve("manifests"));
        Path policy = this.directory.resolve("Policy.java");
        Path test = this.directory.resolve("PolicyTest.java");
        Files.writeString(policy, PitIntegrationTest.POLICY);
        Files.writeString(test, testSource);
        int result = ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-g", "-classpath", System.getProperty("verification.runtimeClasspath"),
                "-d", this.classes.toString(), policy.toString(), test.toString());
        assertEquals(0, result, "Fixture compilation failed");
        byte[] bytes = Files.readAllBytes(this.classes.resolve("sample/Policy.class"));
        this.fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        this.writeManifests("", "");
    }

    @Test
    void should_preserve_raw_results_when_disabled() throws Exception {
        Run baseline = this.runPit("baseline", false);
        String exclusion = this.mutationRow(baseline);
        this.writeManifests(exclusion, this.lineRow());

        Run disabled = this.runPit("disabled", false);

        assertNotEquals(0, disabled.exitCode());
        assertEquals(this.identities(baseline), this.identities(disabled));
        assertFalse(Files.exists(disabled.report().resolve("exclusions/coverage.tsv")));
    }

    @Test
    void should_fail_for_unlisted_mutations_after_exact_exclusion() throws Exception {
        this.compileFixture(PitIntegrationTest.TEST.replace("Policy.choose(1));", "Policy.choose(1));\n"
                + "org.junit.jupiter.api.Assertions.assertEquals(-1, Policy.choose(-1));\n"
                + "org.junit.jupiter.api.Assertions.assertEquals(2, Policy.choose(20));\n"
                + "org.junit.jupiter.api.Assertions.assertEquals(1, Policy.compilerOnly());"));
        Run baseline = this.runPit("baseline", false);
        String exclusion = this.mutationRow(baseline);
        this.writeManifests(exclusion, "");

        Run filtered = this.runPit("filtered", true);

        assertNotEquals(0, filtered.exitCode());
        assertTrue(filtered.log().contains("Mutation score of"), filtered.log());
        List<String> expected = new ArrayList<>(this.identities(baseline));
        expected.remove(0);
        assertEquals(expected, this.identities(filtered));
        String audit = Files.readString(filtered.report().resolve("exclusions/mutation-exclusions.tsv"));
        assertEquals(exclusion + System.lineSeparator(), audit);
    }

    @Test
    void should_fail_for_real_uncovered_line_after_compiler_line_exclusion() throws Exception {
        this.writeManifests("", this.lineRow());

        Run filtered = this.runPit("coverage", true);

        assertNotEquals(0, filtered.exitCode());
        assertTrue(filtered.log().contains("Line coverage of"), filtered.log());
        String audit = Files.readString(filtered.report().resolve("exclusions/coverage.tsv"));
        String[] counts = audit.lines().skip(1).findFirst().orElseThrow().split("\t");
        assertEquals(Integer.parseInt(counts[1]) - 1, Integer.parseInt(counts[3]));
        assertEquals(counts[2], counts[4]);
        assertTrue(Integer.parseInt(counts[3]) > Integer.parseInt(counts[4]));
    }

    @Test
    void should_fail_for_stale_exclusion_fingerprint() throws Exception {
        Run baseline = this.runPit("baseline", false);
        this.writeManifests(this.mutationRow(baseline).replace(this.fingerprint, "0".repeat(64)), "");

        Run stale = this.runPit("stale", true);

        assertNotEquals(0, stale.exitCode());
        assertTrue(stale.log().contains("Stale exclusion fingerprint"), stale.log());
    }

    private void writeManifests(String mutations, String lines) throws IOException {
        Files.writeString(this.manifests.resolve("mutation-exclusions.tsv"), mutations);
        Files.writeString(this.manifests.resolve("line-exclusions.tsv"), lines);
    }

    private String lineRow() {
        return String.join("\t", PitIntegrationTest.MODULE, "sample.Policy", this.fingerprint,
                Integer.toString(PitIntegrationTest.GENERATED_LINE), "generated-line integration fixture");
    }

    private String mutationRow(Run run) throws Exception {
        Element first = this.mutations(run).get(0);
        return String.join("\t", PitIntegrationTest.MODULE, "sample.Policy", this.fingerprint,
                this.text(first, "mutatedMethod"), this.text(first, "methodDescription"),
                this.text(first, "mutator"), this.indexes(first), "mutation", "exact-match integration fixture");
    }

    private List<String> identities(Run run) throws Exception {
        List<String> identities = new ArrayList<>();
        for (Element mutation : this.mutations(run)) {
            identities.add(String.join("\t", this.text(mutation, "mutatedMethod"),
                    this.text(mutation, "methodDescription"), this.text(mutation, "mutator"), this.indexes(mutation)));
        }
        return identities;
    }

    private List<Element> mutations(Run run) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        NodeList nodes = factory.newDocumentBuilder().parse(run.report().resolve("mutations.xml").toFile())
                .getElementsByTagName("mutation");
        List<Element> mutations = new ArrayList<>();
        for (int index = 0; index < nodes.getLength(); index++) {
            mutations.add((Element) nodes.item(index));
        }
        return mutations;
    }

    private String indexes(Element mutation) {
        NodeList nodes = mutation.getElementsByTagName("index");
        List<String> indexes = new ArrayList<>();
        for (int index = 0; index < nodes.getLength(); index++) {
            indexes.add(nodes.item(index).getTextContent());
        }
        return String.join(",", indexes);
    }

    private String text(Element element, String tag) {
        return element.getElementsByTagName(tag).item(0).getTextContent();
    }

    private Run runPit(String name, boolean enabled) throws Exception {
        Path report = this.directory.resolve(name);
        Path log = this.directory.resolve(name + ".log");
        String classpath = System.getProperty("verification.runtimeClasspath");
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Dhomeflix.exclusions.enabled=" + enabled,
                "-Dhomeflix.exclusions.directory=" + this.manifests,
                "-Dhomeflix.exclusions.module=" + PitIntegrationTest.MODULE,
                "-Dhomeflix.exclusions.modules=" + PitIntegrationTest.MODULE,
                "-Dhomeflix.exclusions.report=" + report.resolve("exclusions"),
                "-cp", classpath, "org.pitest.mutationtest.commandline.MutationCoverageReport",
                "--reportDir", report.toString(), "--targetClasses", "sample.Policy",
                "--targetTests", "sample.PolicyTest", "--sourceDirs", this.directory.toString(),
                "--classPath", this.classes + "," + classpath.replace(File.pathSeparatorChar, ','),
                "--mutableCodePaths", this.classes.toString(), "--includeLaunchClasspath", "false",
                "--outputFormats", "XML", "--timestampedReports", "false", "--threads", "1",
                "--mutationThreshold", "100", "--coverageThreshold", "100"));
        if (enabled) {
            command.addAll(List.of("--features", "+REVIEWED_EXCLUSIONS"));
        }
        Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        boolean finished = process.waitFor(PitIntegrationTest.PROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new IllegalStateException("PIT fixture exceeded timeout: " + log);
        }
        return new Run(process.exitValue(), report, Files.readString(log));
    }

    private record Run(int exitCode, Path report, String log) { }
}
