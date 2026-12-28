import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.GZIPOutputStream
import javax.inject.Inject

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.binary.compatibility.validator)
    alias(libs.plugins.dependency.analysis)
    alias(libs.plugins.detekt)
    alias(libs.plugins.dokka)
    alias(libs.plugins.kover)
    alias(libs.plugins.maven.publish)
}

description = "Generates strings that match a regular expression, and strings that do not."

val repositoryUrl = "https://github.com/GalushkoArt/deregex"
val docsUrl = "https://docs.galushko.art/deregex/"

dependencies {
    // The only runtime dependency. Keep it that way.
    api(libs.kotlin.stdlib)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.assertj.core)
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)

    detektPlugins(libs.detekt.formatting)
}

kotlin {
    explicitApi()
    jvmToolchain(21)
    coreLibrariesVersion = libs.versions.kotlin.stdlib.get()
    compilerOptions {
        apiVersion = KotlinVersion.KOTLIN_2_2
        languageVersion = KotlinVersion.KOTLIN_2_2
        jvmTarget = JvmTarget.JVM_21
        javaParameters = true
        allWarningsAsErrors = true
    }
}

/** Shows the Kotlin classes to the Java compiler, which otherwise takes the exported package for empty. */
class KotlinClassesOfModule(@get:CompileClasspath val classes: FileCollection) : CommandLineArgumentProvider {
    override fun asArguments(): List<String> = listOf("--patch-module", "art.galushko.deregex=${classes.asPath}")
}

tasks.compileJava {
    options.compilerArgumentProviders.add(KotlinClassesOfModule(files(tasks.compileKotlin.flatMap { it.destinationDirectory })))
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.jar {
    from("LICENSE") {
        into("META-INF")
    }
}

/** Tells the tests of the published artifact where it is. */
class PublishedArtifact(
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) val jar: Provider<RegularFile>,
    @get:Classpath val runtimeClasspath: FileCollection,
) : CommandLineArgumentProvider {
    override fun asArguments(): List<String> = listOf(
        "-Dderegex.jar=${jar.get().asFile}",
        "-Dderegex.runtimeClasspath=${runtimeClasspath.asPath}",
    )
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        exceptionFormat = TestExceptionFormat.FULL
    }
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
    // Runs the tests on another Java version than the one that compiles them, for example with -PtestJavaVersion=25.
    providers.gradleProperty("testJavaVersion").orNull?.let { version ->
        javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(version) }
    }
    jvmArgumentProviders.add(PublishedArtifact(tasks.jar.flatMap { it.archiveFile }, configurations.runtimeClasspath.get()))
}

tasks.check {
    dependsOn("projectHealth")
}

detekt {
    config.setFrom("config/detekt.yml")
    buildUponDefaultConfig = true
    parallel = true
}

kover {
    if (providers.gradleProperty("testJavaVersion").isPresent) {
        disable()
    }
    reports {
        verify {
            rule {
                minBound(90)
            }
        }
    }
}

val sourceRef = project.version.toString().let { if (it.endsWith("-SNAPSHOT")) "main" else it }

dokka {
    moduleVersion = project.version.toString()
    dokkaPublications.html {
        failOnWarning = true
    }
    pluginsConfiguration.html {
        homepageLink = docsUrl
        customStyleSheets.from(layout.projectDirectory.file("docs/dokka/hide-platform-filters.css"))
    }
    dokkaSourceSets.configureEach {
        perPackageOption {
            matchingRegex = """.*\.internal.*"""
            suppress = true
        }
        sourceLink {
            localDirectory = file("src/main/kotlin")
            remoteUrl("$repositoryUrl/blob/$sourceRef/src/main/kotlin")
            remoteLineSuffix = "#L"
        }
    }
}

tasks.register<Sync>("docsSources") {
    group = "documentation"
    description = "Collects the pages of the website in build/docs/pages."
    val repositoryFiles = "$repositoryUrl/blob/main"
    val apiReferenceLink = "](${docsUrl}api/)"
    into(layout.buildDirectory.dir("docs/pages"))
    from("docs") {
        exclude("dokka/**")
        filter { it.replace("](../CHANGELOG.md", "](changelog.md").replace("](../", "]($repositoryFiles/") }
    }
    from(listOf("README.md", "CHANGELOG.md")) {
        val otherFile = Regex("""]\((LICENSE|[A-Z_]+\.md)\)""")
        rename("README.md", "index.md")
        rename("CHANGELOG.md", "changelog.md")
        filter {
            it.replace(apiReferenceLink, "](api/index.html)")
                .replace("](docs/", "](")
                .replace("](CHANGELOG.md", "](changelog.md")
                .replace(otherFile, "]($repositoryFiles/$1)")
        }
    }
    from(tasks.dokkaGeneratePublicationHtml) {
        into("api")
    }
}

val docsRequirementsFile = layout.projectDirectory.file("requirements.txt")
val docsVenvDir = layout.projectDirectory.dir(".gradle/docs-python")
val isWindows = System.getProperty("os.name").lowercase().contains("windows")
val defaultPythonExecutable = if (isWindows) "python" else "python3"
val docsPythonExecutable = providers.gradleProperty("docsPython").orElse(defaultPythonExecutable)
val docsVenvPython = docsVenvDir.file(if (isWindows) "Scripts/python.exe" else "bin/python")
val docsVenvMkDocs = docsVenvDir.file(if (isWindows) "Scripts/mkdocs.exe" else "bin/mkdocs")
val docsRequirementsMarker = docsVenvDir.file("requirements-installed.txt")

abstract class DocsInstallPythonDeps : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val requirementsFile: RegularFileProperty

    @get:Input
    abstract val pythonExecutable: Property<String>

    @get:Internal
    abstract val venvPython: RegularFileProperty

    @get:OutputFile
    abstract val requirementsMarker: RegularFileProperty

    @get:Inject
    abstract val execOperations: ExecOperations

    @TaskAction
    fun install() {
        execOperations.exec {
            commandLine(
                venvPython.get().asFile.absolutePath,
                "-m",
                "pip",
                "install",
                "--disable-pip-version-check",
                "-r",
                requirementsFile.get().asFile.absolutePath,
            )
        }

        requirementsMarker.get().asFile.writeText(
            "python=${pythonExecutable.get()}\n\n${requirementsFile.get().asFile.readText()}",
        )
    }
}

tasks.register<Exec>("docsCreatePythonVenv") {
    group = "documentation"
    description = "Creates the isolated Python environment for MkDocs."
    inputs.property("pythonExecutable", docsPythonExecutable)
    outputs.file(docsVenvPython)
    commandLine(
        docsPythonExecutable.get(),
        "-m",
        "venv",
        "--clear",
        docsVenvDir.asFile.absolutePath,
    )
}

tasks.register<DocsInstallPythonDeps>("docsInstallPythonDeps") {
    group = "documentation"
    description = "Installs MkDocs dependencies into the documentation Python environment."
    dependsOn("docsCreatePythonVenv")
    requirementsFile = docsRequirementsFile
    pythonExecutable = docsPythonExecutable
    venvPython = docsVenvPython
    requirementsMarker = docsRequirementsMarker
}

tasks.register<Exec>("docsBuild") {
    group = "documentation"
    description = "Builds the MkDocs site (strict) into build/docs/site."
    dependsOn("docsSources", "docsInstallPythonDeps")
    val outputDir = layout.buildDirectory.dir("docs/site")
    inputs.dir(layout.buildDirectory.dir("docs/pages"))
    inputs.file(layout.projectDirectory.file("mkdocs.yml"))
    outputs.dir(outputDir)
    commandLine(
        docsVenvMkDocs.asFile.absolutePath,
        "build",
        "--strict",
        "-d",
        outputDir.get().asFile.absolutePath,
    )
}

tasks.register<Exec>("docsServe") {
    group = "documentation"
    description = "Serves the documentation site locally with live reload."
    dependsOn("docsSources", "docsInstallPythonDeps")
    commandLine(docsVenvMkDocs.asFile.absolutePath, "serve")
}

/** Stages the built site for Cloudflare and merges Dokka API pages into sitemap.xml and sitemap.xml.gz. */
abstract class MergeDokkaSitemap : DefaultTask() {
    @get:Input
    abstract val siteUrl: Property<String>

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceDir: DirectoryProperty

    @get:OutputDirectory
    abstract val siteDir: DirectoryProperty

    @get:Inject
    abstract val fsOperations: FileSystemOperations

    @TaskAction
    fun merge() {
        fsOperations.sync {
            from(sourceDir)
            into(siteDir)
        }

        val siteRoot = siteDir.get().asFile
        val sitemapFile = siteRoot.resolve("sitemap.xml")
        if (!sitemapFile.isFile) {
            throw GradleException("Missing ${sitemapFile.path}; run docsBuild before docsSitemap.")
        }
        val apiDir = siteRoot.resolve("api")
        if (!apiDir.isDirectory) {
            throw GradleException("Missing ${apiDir.path}; run docsSources and docsBuild before docsSitemap.")
        }

        val baseUrl = siteUrl.get().trimEnd('/')
        val dokkaUrls = apiDir.walkTopDown()
            .filter { it.isFile && it.extension == "html" && it.name != "navigation.html" }
            .map { file ->
                val rel = file.relativeTo(siteRoot).invariantSeparatorsPath
                val urlPath = if (file.name == "index.html") rel.removeSuffix("index.html") else rel.removeSuffix(".html")
                "$baseUrl/$urlPath"
            }
            .sorted()
            .distinct()
            .toList()
        if (dokkaUrls.isEmpty()) {
            throw GradleException("No Dokka HTML pages found in ${apiDir.path}.")
        }

        val existingApiUrl = Regex(
            """\s*<url>\s*<loc>${Regex.escape("$baseUrl/api")}(?:/[^<]*)?</loc>.*?</url>""",
            setOf(RegexOption.DOT_MATCHES_ALL),
        )
        val cleaned = sitemapFile.readText(Charsets.UTF_8).replace(existingApiUrl, "")
        val closingIndex = cleaned.lastIndexOf("</urlset>")
        if (closingIndex < 0) {
            throw GradleException("Malformed ${sitemapFile.path}: missing </urlset>.")
        }

        val lastmod = LocalDate.now(ZoneOffset.UTC).toString()
        val dokkaEntries = dokkaUrls.joinToString("\n") { loc ->
            """    <url>
         <loc>${escapeXml(loc)}</loc>
         <lastmod>$lastmod</lastmod>
    </url>"""
        }
        val merged = "${cleaned.substring(0, closingIndex).trimEnd()}\n$dokkaEntries\n</urlset>\n"
        sitemapFile.writeText(merged, Charsets.UTF_8)
        GZIPOutputStream(siteRoot.resolve("sitemap.xml.gz").outputStream()).use { gzip ->
            gzip.write(merged.toByteArray(Charsets.UTF_8))
        }
    }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}

tasks.register<MergeDokkaSitemap>("docsSitemap") {
    group = "documentation"
    description = "Stages build/docs/public/deregex and merges Dokka API pages into sitemap.xml and sitemap.xml.gz."
    dependsOn("docsBuild")
    siteUrl = docsUrl
    sourceDir = layout.buildDirectory.dir("docs/site")
    siteDir = layout.buildDirectory.dir("docs/public/deregex")
}

tasks.register("docsFullBuild") {
    group = "documentation"
    description = "Builds the documentation site with Dokka API pages, merged sitemap, and Cloudflare asset layout."
    dependsOn("docsSitemap")
}

mavenPublishing {
    publishToMavenCentral()
    // Only the release workflow has the key. Maven Central rejects artifacts without a signature.
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }
    pom {
        name = project.name
        description = project.description
        url = docsUrl
        inceptionYear = "2026"
        licenses {
            license {
                name = "MIT License"
                url = "https://opensource.org/license/mit"
            }
        }
        developers {
            developer {
                id = "GalushkoArt"
                name = "Artem Galushko"
                url = "https://github.com/GalushkoArt"
            }
        }
        scm {
            url = repositoryUrl
            connection = "scm:git:$repositoryUrl.git"
            developerConnection = "scm:git:ssh://git@github.com/GalushkoArt/deregex.git"
        }
    }
}
