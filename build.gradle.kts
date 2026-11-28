plugins {
    `java-library`
}

group = property("group") as String
version = property("version") as String

// Default target is Paper 26.1.2. Build for the 26.2 line with
//   ./gradlew build -PpaperApi=26.2.build.135-stable -PapiVersion=26.2
// which sets the compile API and the plugin's `api-version`, and tags the jar
// with a `paper-<apiVersion>` classifier. `./gradlew buildAll` builds both.
val defaultApiVersion = "26.1"
val paperApi = providers.gradleProperty("paperApi").getOrElse("26.1.2.build.74-stable")
val apiVersion = providers.gradleProperty("apiVersion").getOrElse(defaultApiVersion)
// Paper 26.x runs on Java 25.
val javaVersion = providers.gradleProperty("javaVersion").getOrElse("25").toInt()

// ExileBounty talks to GeoEconomy directly (when it is installed) so each bounty can be in any currency.
// It is a compile-time-only dependency on GeoEconomy's jar; build GeoEconomy first, or point at another jar with
//   ./gradlew build -PgeoEconomyJar=/path/to/GeoEconomy.jar
val geoEconomyJar = providers.gradleProperty("geoEconomyJar")
    .getOrElse(layout.projectDirectory.file("../GeoEconomy/dist/GeoEconomy-1.0.0.jar").asFile.path)

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/") {
        name = "papermc"
    }
    maven("https://jitpack.io") {
        name = "jitpack"
        content { includeGroup("com.github.MilkBowl") }
    }
}

// Let tests use the same API jars the main sources compile against.
configurations.testImplementation {
    extendsFrom(configurations.compileOnly.get())
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperApi")
    compileOnly(files(geoEconomyJar))
    // GeoEconomy's classes mention Vault's API in their signatures; javac wants it visible. Never shipped.
    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1")

    // Loaded at runtime by ExileBountyPluginLoader via Paper's library loader,
    // so it stays compileOnly here (keep the version in sync with the loader).
    compileOnly("org.xerial:sqlite-jdbc:3.53.4.0")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(javaVersion))
    }
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(javaVersion)
    options.compilerArgs.add("-Xlint:all,-processing")
}

tasks.processResources {
    val props = mapOf("version" to project.version, "apiVersion" to apiVersion)
    inputs.properties(props)
    filesMatching("paper-plugin.yml") {
        expand(props)
    }
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

tasks.jar {
    archiveBaseName.set("ExileBounty")
    if (apiVersion != defaultApiVersion) {
        archiveClassifier.set("paper-$apiVersion")
    }
}

// Convenience: build the jar for both supported Paper lines in one go.
// Each line is a separate Gradle invocation because the API version is a
// build-wide property.
tasks.register<Exec>("buildAll") {
    group = "build"
    description = "Builds jars for Paper 26.1.2 and Paper 26.2."
    val wrapper = layout.projectDirectory.file("gradlew").asFile.absolutePath
    commandLine(
        "sh", "-c",
        "'$wrapper' build && '$wrapper' build -PpaperApi=26.2.build.135-stable -PapiVersion=26.2"
    )
}
