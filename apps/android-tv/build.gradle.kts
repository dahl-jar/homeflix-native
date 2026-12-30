plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ktlint) apply false
}

val pitestTargets =
    mapOf(
        ":core:designsystem" to
            listOf(
                "app.homeflix.tv.core.designsystem.TvFocusStyle",
                "app.homeflix.tv.core.designsystem.TvNavEntryPolicy",
                "app.homeflix.tv.core.designsystem.TvNavProfilePolicy",
                "app.homeflix.tv.core.designsystem.TvSkeletonStyle",
            ).joinToString(","),
        ":core:network" to
            listOf(
                "app.homeflix.tv.core.network.JellyfinIdentity",
                "app.homeflix.tv.core.network.ServerUrlKt",
                "app.homeflix.tv.core.network.RetryInterceptor",
            ).joinToString(","),
        ":feature:auth" to
            listOf(
                "app.homeflix.tv.feature.auth.AuthContract",
                "app.homeflix.tv.feature.auth.ProfileSelection",
                "app.homeflix.tv.feature.auth.PinInputReducer",
            ).joinToString(","),
        ":core:session" to "app.homeflix.tv.core.session.SessionPayloadCodec",
        ":feature:detail" to
            listOf(
                "app.homeflix.tv.feature.detail.DetailFormatKt",
                "app.homeflix.tv.feature.detail.DetailScrollPolicy",
            ).joinToString(","),
        ":feature:profile" to "app.homeflix.tv.feature.profile.ProfileDetailsKt",
        ":feature:search" to
            listOf(
                "app.homeflix.tv.feature.search.SearchContract",
                "app.homeflix.tv.feature.search.SearchController*",
                "app.homeflix.tv.feature.search.SearchUiStateKt",
                "app.homeflix.tv.feature.search.SearchApi*",
            ).joinToString(","),
        ":feature:library" to
            listOf(
                "app.homeflix.tv.feature.library.LibraryFilters",
                "app.homeflix.tv.feature.library.LibraryPager",
            ).joinToString(","),
        ":feature:home" to
            listOf(
                "app.homeflix.tv.feature.home.HomeContract",
                "app.homeflix.tv.feature.home.HomePolicy",
                "app.homeflix.tv.feature.home.HomeHeroMetadata",
            ).joinToString(","),
        ":feature:player" to
            listOf(
                "app.homeflix.tv.feature.player.PipelineProgressKt",
                "app.homeflix.tv.feature.player.TvDeviceProfileKt",
                "app.homeflix.tv.feature.player.SkipSegmentsKt",
                "app.homeflix.tv.feature.player.NextEpisodeKt",
                "app.homeflix.tv.feature.player.NextEpisodeCountdown",
                "app.homeflix.tv.feature.player.PlaybackHealthMonitor",
                "app.homeflix.tv.feature.player.PlaybackPositionTracker",
                "app.homeflix.tv.feature.player.PlaybackRequestPolicyKt",
                "app.homeflix.tv.feature.player.PlaybackTimeline",
                "app.homeflix.tv.feature.player.VideoSourceFactoryKt",
                "app.homeflix.tv.feature.player.PlaybackFormatTelemetryKt",
                "app.homeflix.tv.feature.player.AudioPlaybackPolicyKt",
                "app.homeflix.tv.feature.player.NativeAudioSelection",
                "app.homeflix.tv.feature.player.PlaybackBufferBudgetKt",
                "app.homeflix.tv.feature.player.PlaybackDisplayModeKt",
                "app.homeflix.tv.feature.player.PlaybackDisplayModeController",
                "app.homeflix.tv.feature.player.PlaybackStartGate",
                "app.homeflix.tv.feature.player.PlaybackQualityMonitor",
                "app.homeflix.tv.feature.player.PlaybackNegotiator*",
                "app.homeflix.tv.feature.player.PlaybackPipelineIds",
                "app.homeflix.tv.feature.player.PlaybackRuntime*",
                "app.homeflix.tv.feature.player.PlayerApi*",
                "app.homeflix.tv.feature.player.PlayerControlsState",
                "app.homeflix.tv.feature.player.PlayerErrorDetailsKt",
                "app.homeflix.tv.feature.player.PlayerFormatKt",
                "app.homeflix.tv.feature.player.SeekScrubKt",
                "app.homeflix.tv.feature.player.SkipSegmentRefreshKt*",
                "app.homeflix.tv.feature.player.TrackLabelsKt",
            ).joinToString(","),
    )

subprojects {
    val targetClasses = pitestTargets[path] ?: return@subprojects
    pluginManager.withPlugin("com.android.library") {
        afterEvaluate {
            val pitest by configurations.creating
            val unitTest = tasks.named<Test>("testDebugUnitTest")
            val mainClasses = layout.buildDirectory.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes")
            val testClasses = layout.buildDirectory.dir("intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes")
            val exclusionsEnabled =
                providers.gradleProperty("pitest.exclusions.enabled").map(String::toBooleanStrict).orElse(true)
            val reportName = if (exclusionsEnabled.get()) "debug" else "debug-raw"
            val reportDirectory = layout.buildDirectory.dir("reports/pitest/$reportName")
            val sourceDirectory = layout.projectDirectory.dir("src/main/kotlin")
            val mutationClasspath = files(mainClasses, testClasses, unitTest.map { it.classpath })
            val exclusionDirectory = rootProject.layout.projectDirectory.dir("verification/pitest-exclusions")

            dependencies.add(
                pitest.name,
                "org.pitest:pitest-command-line:${providers.gradleProperty("pitest.engine.version").get()}",
            )
            dependencies.add(pitest.name, "org.pitest:pitest-junit5-plugin:1.2.3")
            dependencies.add(pitest.name, dependencies.project(mapOf("path" to ":verification:pitest-exclusions")))

            tasks.register<JavaExec>("pitestDebug") {
                group = "verification"
                description = "Runs scoped PIT mutation tests against the debug JVM unit tests."
                dependsOn(unitTest)
                dependsOn(":verification:pitest-exclusions:test")
                classpath = pitest
                mainClass.set("org.pitest.mutationtest.commandline.MutationCoverageReport")
                systemProperty("homeflix.exclusions.enabled", exclusionsEnabled.get().toString())
                systemProperty("homeflix.exclusions.directory", exclusionDirectory.asFile.absolutePath)
                systemProperty("homeflix.exclusions.module", project.path)
                systemProperty("homeflix.exclusions.modules", pitestTargets.keys.joinToString(","))
                systemProperty("homeflix.exclusions.report", reportDirectory.get().dir("exclusions").asFile.absolutePath)
                args(
                    "--features",
                    if (exclusionsEnabled.get()) "+REVIEWED_EXCLUSIONS" else "-REVIEWED_EXCLUSIONS",
                    "--reportDir",
                    reportDirectory.get().asFile.absolutePath,
                    "--targetClasses",
                    targetClasses,
                    "--targetTests",
                    "app.homeflix.*Test",
                    "--sourceDirs",
                    sourceDirectory.asFile.absolutePath,
                    "--includeLaunchClasspath",
                    "false",
                    "--testPlugin",
                    "junit5",
                    "--outputFormats",
                    "XML,HTML",
                    "--threads",
                    "4",
                    "--mutationThreshold",
                    "100",
                    "--coverageThreshold",
                    "100",
                    "--timestampedReports",
                    "false",
                    "--failWhenNoMutations",
                    "true",
                )
                argumentProviders.add {
                    listOf(
                        "--classPath",
                        mutationClasspath.files.joinToString(",") { it.absolutePath },
                        "--mutableCodePaths",
                        mainClasses.get().asFile.absolutePath,
                    )
                }
                inputs.dir(sourceDirectory)
                inputs.property("targetClasses", targetClasses)
                inputs.property("exclusionsEnabled", exclusionsEnabled)
                inputs.dir(testClasses)
                inputs.files(mutationClasspath).withNormalizer(ClasspathNormalizer::class.java)
                inputs.files(
                    exclusionDirectory.file("mutation-exclusions.tsv"),
                    exclusionDirectory.file("line-exclusions.tsv"),
                )
                outputs.dir(reportDirectory)
            }
        }
    }
}
