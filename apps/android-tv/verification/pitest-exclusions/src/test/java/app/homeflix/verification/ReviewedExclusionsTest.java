package app.homeflix.verification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.pitest.classinfo.ClassName;
import org.pitest.coverage.ClassLine;
import org.pitest.coverage.ClassLines;
import org.pitest.coverage.ReportCoverage;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;

final class ReviewedExclusionsTest {
    @TempDir
    Path directory;

    @Test
    void should_remove_only_reviewed_mutation() throws IOException {
        ExclusionSession session = this.session(ExclusionSamples.mutationRow(), "");
        MutationDetails reviewed = ExclusionSamples.mutation(ExclusionSamples.identity());
        MutationDetails retained = ExclusionSamples.mutation(this.otherIdentity("index"));

        Collection<MutationDetails> result = session.filter(ExclusionSamples.CLASS, List.of(reviewed, retained));
        session.transform(this.coverage());

        assertEquals(List.of(retained), List.copyOf(result));
        String audit = Files.readString(this.directory.resolve("report/mutation-exclusions.tsv"));
        assertTrue(audit.contains(ExclusionSamples.mutationRow()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"class", "method", "descriptor", "mutator", "index", "secondIndex"})
    void should_retain_unreviewed_identity(String changedField) throws IOException {
        ExclusionSession session = this.session(ExclusionSamples.mutationRow(), "");
        MutationDetails unreviewed = ExclusionSamples.mutation(this.otherIdentity(changedField));

        Collection<MutationDetails> result = session.filter(unreviewed.getClassName(), List.of(unreviewed));

        assertEquals(List.of(unreviewed), List.copyOf(result));
        assertThrows(IllegalStateException.class, () -> session.transform(this.coverage()));
    }

    @Test
    void should_reject_stale_class_bytes() throws IOException {
        ExclusionSession session = this.session(ExclusionSamples.mutationRow().replace(ExclusionSamples.HASH,
                "0".repeat(64)), "");

        assertThrows(IllegalStateException.class, () -> session.filter(ExclusionSamples.CLASS,
                List.of(ExclusionSamples.mutation(ExclusionSamples.identity()))));
    }

    @Test
    void should_reject_removed_class() throws IOException {
        ExclusionSession session = this.session(ExclusionSamples.mutationRow().replace("sample.Policy", "sample.Gone"), "");

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> session.filter(ClassName.fromString("sample.Gone"), List.of()));
        assertEquals("Missing reviewed class: sample.Gone", failure.getMessage());
    }

    @Test
    void should_reject_application_class_removal() throws IOException {
        ExclusionSession session = this.session(ExclusionSamples.mutationRow(), "");

        assertThrows(IllegalStateException.class, () -> session.filter(ExclusionSamples.CLASS,
                List.of(ExclusionSamples.mutation(ExclusionSamples.identity()))));
    }

    @Test
    void should_record_reviewed_generated_class_removal() throws IOException {
        String row = ExclusionSamples.mutationRow().replace("\tmutation\t", "\tgenerated-class\t");
        ExclusionSession session = this.session(row, "");

        Collection<MutationDetails> result = session.filter(ExclusionSamples.CLASS,
                List.of(ExclusionSamples.mutation(ExclusionSamples.identity())));
        session.transform(this.coverage());

        assertEquals(List.of(), List.copyOf(result));
        String audit = Files.readString(this.directory.resolve("report/mutation-exclusions.tsv"));
        assertTrue(audit.contains("generated-class"));
    }

    @Test
    void should_preserve_real_uncovered_line() throws IOException {
        ExclusionSession session = this.session("", ExclusionSamples.lineRow(12));

        ReportCoverage result = session.transform(this.coverage());

        ClassLines expected = new ClassLines(ExclusionSamples.CLASS, Set.of(10, 11));
        assertEquals(expected, result.getCodeLinesForClass(ExclusionSamples.CLASS));
        assertEquals(Set.of(new ClassLine(ExclusionSamples.CLASS, 10)), result.getCoveredLines(ExclusionSamples.CLASS));
        assertEquals(List.of(expected), List.copyOf(result.getClassesForFile("Policy.kt", "sample")));
        String audit = Files.readString(this.directory.resolve("report/coverage.tsv"));
        assertTrue(audit.contains("sample.Policy\t3\t1\t2\t1"));
    }

    @Test
    void should_remove_excluded_line_from_covered_set() throws IOException {
        ExclusionSession session = this.session("", ExclusionSamples.lineRow(10));

        ReportCoverage result = session.transform(this.coverage());

        assertEquals(Set.of(), result.getCoveredLines(ExclusionSamples.CLASS));
        assertEquals(new ClassLines(ExclusionSamples.CLASS, Set.of(11, 12)),
                result.getCodeLinesForClass(ExclusionSamples.CLASS));
    }

    @Test
    void should_reject_absent_coverage_line() throws IOException {
        ExclusionSession session = this.session("", ExclusionSamples.lineRow(99));

        assertThrows(IllegalStateException.class, () -> session.transform(this.coverage()));
    }

    private ExclusionSession session(String mutations, String lines) throws IOException {
        Files.writeString(this.directory.resolve("mutation-exclusions.tsv"), mutations);
        Files.writeString(this.directory.resolve("line-exclusions.tsv"), lines);
        ExclusionManifest manifest = ExclusionManifest.read(this.directory);
        return new ExclusionSession(manifest, ExclusionSamples.MODULE,
                name -> name.equals("sample.Policy") ? Optional.of(ExclusionSamples.BYTES) : Optional.empty(),
                this.directory.resolve("report"));
    }

    private MutationIdentifier otherIdentity(String changedField) {
        ClassName name = changedField.equals("class") ? ClassName.fromString("sample.Other") : ExclusionSamples.CLASS;
        Location location = new Location(name, changedField.equals("method") ? "other" : "value",
                changedField.equals("descriptor") ? "(I)I" : "()I");
        List<Integer> indexes = switch (changedField) {
            case "index" -> List.of(2, 3);
            case "secondIndex" -> List.of(1, 4);
            default -> List.of(1, 3);
        };
        return new MutationIdentifier(location, indexes, changedField.equals("mutator") ? "OTHER" : "RETURN");
    }

    private ReportCoverage coverage() {
        return new ReportCoverage() {
            @Override
            public ClassLines getCodeLinesForClass(ClassName name) {
                return new ClassLines(name, Set.of(10, 11, 12));
            }

            @Override
            public Set<ClassLine> getCoveredLines(ClassName name) {
                return Set.of(new ClassLine(name, 10));
            }

            @Override
            public Collection<ClassLines> getClassesForFile(String filename, String packageName) {
                return List.of(this.getCodeLinesForClass(ExclusionSamples.CLASS));
            }
        };
    }
}
