package app.homeflix.verification;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.pitest.classinfo.ClassByteArraySource;
import org.pitest.classinfo.ClassName;
import org.pitest.coverage.ClassLine;
import org.pitest.coverage.ClassLines;
import org.pitest.coverage.ReportCoverage;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;

final class ExclusionSession {
    private final List<ExclusionManifest.Mutation> mutations;
    private final List<ExclusionManifest.Line> lines;
    private final ClassByteArraySource source;
    private final Path reportDirectory;
    private final Set<MutationIdentifier> removed = new HashSet<>();
    private final Map<ClassName, Integer> rawMutations = new LinkedHashMap<>();
    private final Map<ClassName, String> fingerprints = new HashMap<>();

    ExclusionSession(ExclusionManifest manifest, String module, ClassByteArraySource source, Path reportDirectory) {
        this.mutations = manifest.mutations().stream().filter(entry -> entry.module().equals(module)).toList();
        this.lines = manifest.lines().stream().filter(entry -> entry.module().equals(module)).toList();
        this.source = source;
        this.reportDirectory = reportDirectory;
    }

    synchronized Collection<MutationDetails> filter(ClassName name, Collection<MutationDetails> candidates) {
        this.rawMutations.put(name, candidates.size());
        Map<MutationIdentifier, ExclusionManifest.Mutation> reviewed = new HashMap<>();
        for (ExclusionManifest.Mutation entry : this.mutations) {
            if (entry.identity().getClassName().equals(name)) {
                this.verifyHash(name, entry.hash());
                reviewed.put(entry.identity(), entry);
            }
        }
        List<MutationDetails> retained = new ArrayList<>();
        Set<MutationIdentifier> matched = new HashSet<>();
        for (MutationDetails candidate : candidates) {
            if (reviewed.containsKey(candidate.getId())) {
                matched.add(candidate.getId());
            } else {
                retained.add(candidate);
            }
        }
        if (!candidates.isEmpty() && retained.isEmpty()
                && matched.stream().anyMatch(id -> !reviewed.get(id).generatedClass())) {
            throw new IllegalStateException("Exclusions would remove application class: " + name.asJavaName());
        }
        this.removed.addAll(matched);
        return retained;
    }

    synchronized ReportCoverage transform(ReportCoverage coverage) {
        for (ExclusionManifest.Mutation entry : this.mutations) {
            if (!this.removed.contains(entry.identity())) {
                throw new IllegalStateException("Unmatched mutation exclusion: " + entry.identity());
            }
        }
        Map<ClassName, Set<Integer>> excluded = new HashMap<>();
        for (ExclusionManifest.Line entry : this.lines) {
            this.verifyHash(entry.className(), entry.hash());
            if (!coverage.getCodeLinesForClass(entry.className()).isCodeLine(entry.number())) {
                throw new IllegalStateException("Absent coverage line: " + entry.row());
            }
            excluded.computeIfAbsent(entry.className(), key -> new HashSet<>()).add(entry.number());
        }
        ReportCoverage adjusted = new AdjustedCoverage(coverage, excluded);
        this.writeReports(coverage, adjusted);
        return adjusted;
    }

    private void verifyHash(ClassName name, String expected) {
        String actual = this.fingerprints.computeIfAbsent(name, key -> {
            byte[] bytes = this.source.getBytes(key.asJavaName())
                    .orElseThrow(() -> new IllegalStateException("Missing reviewed class: " + key.asJavaName()));
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            } catch (NoSuchAlgorithmException failure) {
                throw new IllegalStateException("SHA-256 is unavailable", failure);
            }
        });
        if (!actual.equals(expected)) {
            throw new IllegalStateException("Stale exclusion fingerprint: " + name.asJavaName());
        }
    }

    private void writeReports(ReportCoverage raw, ReportCoverage adjusted) {
        List<ClassName> classes = new ArrayList<>(this.rawMutations.keySet());
        this.lines.stream().map(ExclusionManifest.Line::className).forEach(classes::add);
        List<String> coverageRows = new ArrayList<>();
        coverageRows.add("class\trawLines\trawCovered\tadjustedLines\tadjustedCovered");
        List<String> mutationRows = new ArrayList<>();
        mutationRows.add("class\trawMutations\texcludedMutations\tretainedMutations");
        for (ClassName name : classes.stream().distinct().sorted().toList()) {
            coverageRows.add(String.join("\t", name.asJavaName(),
                    Integer.toString(raw.getCodeLinesForClass(name).getNumberOfCodeLines()),
                    Integer.toString(raw.getCoveredLines(name).size()),
                    Integer.toString(adjusted.getCodeLinesForClass(name).getNumberOfCodeLines()),
                    Integer.toString(adjusted.getCoveredLines(name).size())));
            int count = this.rawMutations.getOrDefault(name, 0);
            long excluded = this.removed.stream().filter(id -> id.getClassName().equals(name)).count();
            mutationRows.add(name.asJavaName() + "\t" + count + "\t" + excluded + "\t" + (count - excluded));
        }
        try {
            Files.createDirectories(this.reportDirectory);
            Files.write(this.reportDirectory.resolve("coverage.tsv"), coverageRows);
            Files.write(this.reportDirectory.resolve("mutations.tsv"), mutationRows);
            Files.write(this.reportDirectory.resolve("mutation-exclusions.tsv"),
                    this.mutations.stream().map(ExclusionManifest.Mutation::row).toList());
            Files.write(this.reportDirectory.resolve("line-exclusions.tsv"),
                    this.lines.stream().map(ExclusionManifest.Line::row).toList());
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot write exclusion audit: " + this.reportDirectory, failure);
        }
    }

    private record AdjustedCoverage(ReportCoverage raw, Map<ClassName, Set<Integer>> excluded)
            implements ReportCoverage {
        @Override
        public ClassLines getCodeLinesForClass(ClassName name) {
            return this.adjust(this.raw.getCodeLinesForClass(name));
        }

        @Override
        public Set<ClassLine> getCoveredLines(ClassName name) {
            Set<Integer> removed = this.excluded.getOrDefault(name, Set.of());
            return this.raw.getCoveredLines(name).stream()
                    .filter(line -> !removed.contains(line.getLineNumber())).collect(Collectors.toUnmodifiableSet());
        }

        @Override
        public Collection<ClassLines> getClassesForFile(String filename, String packageName) {
            return this.raw.getClassesForFile(filename, packageName).stream().map(this::adjust).toList();
        }

        private ClassLines adjust(ClassLines lines) {
            Set<Integer> removed = this.excluded.getOrDefault(lines.name(), Set.of());
            Set<Integer> retained = lines.asList().stream().map(ClassLine::getLineNumber)
                    .filter(line -> !removed.contains(line)).collect(Collectors.toUnmodifiableSet());
            return new ClassLines(lines.name(), retained);
        }
    }
}
