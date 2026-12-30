package app.homeflix.verification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

final class ExclusionManifestTest {
    @TempDir
    Path directory;

    @Test
    void should_read_exact_mutation_identity() throws IOException {
        this.writeManifests(ExclusionSamples.mutationRow(), "");

        ExclusionManifest manifest = ExclusionManifest.read(this.directory);
        ExclusionManifest.Mutation entry = manifest.mutations().get(0);

        assertEquals(ExclusionSamples.identity(), entry.identity());
        assertEquals("reviewed compiler return", entry.reason());
        assertEquals(ExclusionSamples.HASH, entry.hash());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "bad\thash", "reason\nextra"})
    void should_reject_invalid_mutation_records(String reason) throws IOException {
        String row = ExclusionSamples.mutationRow().replace("reviewed compiler return", reason);
        this.writeManifests(row, "");

        assertThrows(IllegalArgumentException.class, () -> ExclusionManifest.read(this.directory));
    }

    @Test
    void should_reject_duplicate_mutation_identity() throws IOException {
        String row = ExclusionSamples.mutationRow();
        this.writeManifests(row + "\n" + row.replace("1,3", "01,03").replace("reviewed compiler return", "another reason"), "");

        assertThrows(IllegalArgumentException.class, () -> ExclusionManifest.read(this.directory));
    }

    @Test
    void should_reject_invalid_fingerprint() throws IOException {
        this.writeManifests(ExclusionSamples.mutationRow().replace(ExclusionSamples.HASH, "stale"), "");

        assertThrows(IllegalArgumentException.class, () -> ExclusionManifest.read(this.directory));
    }

    @Test
    void should_reject_duplicate_coverage_line() throws IOException {
        String row = ExclusionSamples.lineRow(12);
        this.writeManifests("", row + "\n" + row.replace("\t12\t", "\t012\t"));

        assertThrows(IllegalArgumentException.class, () -> ExclusionManifest.read(this.directory));
    }

    @Test
    void should_reject_unknown_mutation_module() throws IOException {
        this.writeManifests(ExclusionSamples.mutationRow(), "");
        ExclusionManifest manifest = ExclusionManifest.read(this.directory);

        assertThrows(IllegalArgumentException.class, () -> manifest.requireModules(Set.of(":other")));
    }

    @Test
    void should_reject_unknown_coverage_module() throws IOException {
        this.writeManifests("", ExclusionSamples.lineRow(12));
        ExclusionManifest manifest = ExclusionManifest.read(this.directory);

        assertThrows(IllegalArgumentException.class, () -> manifest.requireModules(Set.of(":other")));
    }

    private void writeManifests(String mutations, String lines) throws IOException {
        Files.writeString(this.directory.resolve("mutation-exclusions.tsv"), mutations);
        Files.writeString(this.directory.resolve("line-exclusions.tsv"), lines);
    }
}
