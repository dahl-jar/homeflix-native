package app.homeflix.verification;

import org.pitest.classpath.CodeSource;
import org.pitest.mutationtest.build.CoverageTransformer;
import org.pitest.mutationtest.build.CoverageTransformerFactory;

public final class ReviewedCoverageTransformer implements CoverageTransformerFactory {
    @Override
    public CoverageTransformer create(CodeSource source) {
        if (!ReviewedMutationFilter.enabled()) {
            return coverage -> coverage;
        }
        ExclusionSession session = ReviewedMutationFilter.session(source);
        return coverage -> {
            ReviewedMutationFilter.requireRegistered();
            return session.transform(coverage);
        };
    }

    @Override
    public String description() {
        return "Reviewed compiler-only coverage lines";
    }
}
