package app.homeflix.verification;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;

final class ExclusionSamples {
    static final String MODULE = ":feature:test";
    static final ClassName CLASS = ClassName.fromString("sample.Policy");
    static final byte[] BYTES = "sample class bytes".getBytes(StandardCharsets.UTF_8);
    static final String HASH = "709bd343be54e35be58327a9219e8b41b4b12d8c3576b6cfff46afc350174cd5";

    private ExclusionSamples() {
        throw new AssertionError();
    }

    static MutationIdentifier identity() {
        Location location = new Location(ExclusionSamples.CLASS, "value", "()I");
        return new MutationIdentifier(location, List.of(1, 3), "RETURN");
    }

    static MutationDetails mutation(MutationIdentifier identity) {
        return new MutationDetails(identity, "Policy.kt", "changed return", 12, 0);
    }

    static String mutationRow() {
        return String.join("\t", ExclusionSamples.MODULE, "sample.Policy", ExclusionSamples.HASH,
                "value", "()I", "RETURN", "1,3", "mutation", "reviewed compiler return");
    }

    static String lineRow(int line) {
        return String.join("\t", ExclusionSamples.MODULE, "sample.Policy", ExclusionSamples.HASH,
                Integer.toString(line), "compiler-only continuation line");
    }
}
