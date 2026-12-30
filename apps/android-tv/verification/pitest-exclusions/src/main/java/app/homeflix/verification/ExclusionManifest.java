package app.homeflix.verification;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationIdentifier;

record ExclusionManifest(List<Mutation> mutations, List<Line> lines) {
    private static final int MUTATION_FIELDS = 9;
    private static final int LINE_FIELDS = 5;
    private static final Pattern HASH = Pattern.compile("[a-f0-9]{64}");
    private static final Pattern CLASS = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*");
    private static final Pattern MODULE = Pattern.compile(":[A-Za-z0-9:-]+");

    ExclusionManifest {
        mutations = List.copyOf(mutations);
        lines = List.copyOf(lines);
    }

    static ExclusionManifest read(Path directory) {
        List<Mutation> mutations = new ArrayList<>();
        Set<String> identities = new HashSet<>();
        for (String row : ExclusionManifest.rows(directory.resolve("mutation-exclusions.tsv"))) {
            String[] fields = ExclusionManifest.fields(row, ExclusionManifest.MUTATION_FIELDS);
            Location location = new Location(ClassName.fromString(fields[1]), fields[3], fields[4]);
            if (!fields[4].startsWith("(") || !fields[4].contains(")") || fields[4].contains("*")) {
                throw new IllegalArgumentException("Invalid method descriptor: " + fields[4]);
            }
            List<Integer> indexes = ExclusionManifest.indexes(fields[6]);
            MutationIdentifier identity = new MutationIdentifier(location, indexes, fields[5]);
            boolean generatedClass = switch (fields[7]) {
                case "mutation" -> false;
                case "generated-class" -> true;
                default -> throw new IllegalArgumentException("Invalid exclusion scope: " + fields[7]);
            };
            String key = String.join("\t", fields[0], fields[1], fields[3], fields[4], fields[5], indexes.toString());
            ExclusionManifest.addUnique(identities, key);
            mutations.add(new Mutation(fields[0], fields[2], identity, generatedClass, fields[8], row));
        }
        List<Line> lines = new ArrayList<>();
        Set<String> lineIdentities = new HashSet<>();
        for (String row : ExclusionManifest.rows(directory.resolve("line-exclusions.tsv"))) {
            String[] fields = ExclusionManifest.fields(row, ExclusionManifest.LINE_FIELDS);
            int line = Integer.parseInt(fields[3]);
            if (line <= 0) {
                throw new IllegalArgumentException("Coverage line must be positive: " + line);
            }
            ExclusionManifest.addUnique(lineIdentities, String.join("\t", fields[0], fields[1], Integer.toString(line)));
            lines.add(new Line(fields[0], ClassName.fromString(fields[1]), fields[2], line, fields[4], row));
        }
        return new ExclusionManifest(mutations, lines);
    }

    void requireModules(Set<String> modules) {
        Set<String> referenced = new HashSet<>();
        this.mutations.stream().map(Mutation::module).forEach(referenced::add);
        this.lines.stream().map(Line::module).forEach(referenced::add);
        referenced.removeAll(modules);
        if (!referenced.isEmpty()) {
            throw new IllegalArgumentException("Unknown exclusion modules: " + referenced);
        }
    }

    private static List<String> rows(Path path) {
        try {
            return Files.readAllLines(path).stream().filter(line -> !line.isBlank()).toList();
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read exclusion manifest: " + path, failure);
        }
    }

    private static String[] fields(String row, int count) {
        String[] fields = row.split("\t", -1);
        if (fields.length != count) {
            throw new IllegalArgumentException("Expected " + count + " exclusion fields");
        }
        for (String field : fields) {
            if (field.isBlank() || !field.equals(field.strip())) {
                throw new IllegalArgumentException("Exclusion fields must be nonblank and trimmed");
            }
        }
        if (!ExclusionManifest.MODULE.matcher(fields[0]).matches()
                || !ExclusionManifest.CLASS.matcher(fields[1]).matches()
                || !ExclusionManifest.HASH.matcher(fields[2]).matches()) {
            throw new IllegalArgumentException("Invalid module, class or SHA-256 fingerprint");
        }
        return fields;
    }

    private static List<Integer> indexes(String value) {
        List<Integer> indexes = new ArrayList<>();
        int previous = -1;
        for (String token : value.split(",", -1)) {
            int index = Integer.parseInt(token);
            if (index <= previous) {
                throw new IllegalArgumentException("Mutation indexes must be nonnegative and increasing");
            }
            indexes.add(index);
            previous = index;
        }
        return List.copyOf(indexes);
    }

    private static void addUnique(Set<String> identities, String key) {
        if (!identities.add(key)) {
            throw new IllegalArgumentException("Duplicate exclusion: " + key);
        }
    }

    record Mutation(String module, String hash, MutationIdentifier identity,
                    boolean generatedClass, String reason, String row) { }

    record Line(String module, ClassName className, String hash, int number, String reason, String row) { }
}
