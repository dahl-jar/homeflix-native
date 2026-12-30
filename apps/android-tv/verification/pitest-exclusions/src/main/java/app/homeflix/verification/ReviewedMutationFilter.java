package app.homeflix.verification;

import java.nio.file.Path;
import java.util.Collection;
import java.util.Set;
import org.pitest.bytecode.analysis.ClassTree;
import org.pitest.classinfo.ClassByteArraySource;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.build.InterceptorParameters;
import org.pitest.mutationtest.build.InterceptorType;
import org.pitest.mutationtest.build.MutationInterceptor;
import org.pitest.mutationtest.build.MutationInterceptorFactory;
import org.pitest.mutationtest.engine.Mutater;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.plugin.Feature;

public final class ReviewedMutationFilter implements MutationInterceptorFactory {
    private static ExclusionSession session;
    private static boolean registered;

    @Override
    public MutationInterceptor createInterceptor(InterceptorParameters parameters) {
        if (!ReviewedMutationFilter.enabled()) {
            throw new IllegalStateException("Reviewed mutation feature requires homeflix.exclusions.enabled=true");
        }
        ReviewedMutationFilter.registered = true;
        return new Filter(ReviewedMutationFilter.session(parameters.source()));
    }

    @Override
    public Feature provides() {
        return Feature.named("REVIEWED_EXCLUSIONS").withOnByDefault(false)
                .withDescription("Apply exact reviewed mutation exclusions");
    }

    @Override
    public String description() {
        return "Reviewed mutation exclusions";
    }

    static boolean enabled() {
        return Boolean.parseBoolean(System.getProperty("homeflix.exclusions.enabled", "false"));
    }

    static synchronized ExclusionSession session(ClassByteArraySource source) {
        if (ReviewedMutationFilter.session == null) {
            Path directory = Path.of(ReviewedMutationFilter.property("homeflix.exclusions.directory"));
            Path report = Path.of(ReviewedMutationFilter.property("homeflix.exclusions.report"));
            ExclusionManifest manifest = ExclusionManifest.read(directory);
            manifest.requireModules(Set.of(ReviewedMutationFilter.property("homeflix.exclusions.modules").split(",")));
            ReviewedMutationFilter.session = new ExclusionSession(manifest,
                    ReviewedMutationFilter.property("homeflix.exclusions.module"), source, report);
        }
        return ReviewedMutationFilter.session;
    }

    static void requireRegistered() {
        if (!ReviewedMutationFilter.registered) {
            throw new IllegalStateException("Coverage exclusions require +REVIEWED_EXCLUSIONS");
        }
    }

    private static String property(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing PIT property: " + name);
        }
        return value;
    }

    private static final class Filter implements MutationInterceptor {
        private final ExclusionSession session;
        private ClassName currentClass;

        private Filter(ExclusionSession session) {
            this.session = session;
        }

        @Override
        public InterceptorType type() {
            return InterceptorType.FILTER;
        }

        @Override
        public void begin(ClassTree tree) {
            this.currentClass = tree.name();
        }

        @Override
        public Collection<MutationDetails> intercept(Collection<MutationDetails> mutations, Mutater mutater) {
            return this.session.filter(this.currentClass, mutations);
        }

        @Override
        public void end() {
            this.currentClass = null;
        }
    }
}
