plugins {
    `java-library`
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(17))
}

dependencies {
    implementation("org.pitest:pitest-entry:${providers.gradleProperty("pitest.engine.version").get()}")
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly("org.pitest:pitest-command-line:${providers.gradleProperty("pitest.engine.version").get()}")
    testRuntimeOnly("org.pitest:pitest-junit5-plugin:1.2.3")
}

tasks.test {
    useJUnitPlatform()
    systemProperty("verification.runtimeClasspath", sourceSets.test.get().runtimeClasspath.asPath)
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}
