package art.galushko.deregex.internal

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.io.path.walk

/** Checks which package may use which, as `docs/how-it-works.md` describes, and other rules that the compiler does not know. */
class ArchitectureTest {
    private class Source(val path: Path) {
        val name: String = path.name
        val lines: List<String> = path.readLines()

        /** Name of the package below `internal`, or `null` for a class of the public API. */
        val layer: String? = INTERNAL_NAME.find(lines.first { line -> line.startsWith("package ") })?.let(::layerOf)

        val usedLayers: Set<String> = lines
            .filterNot { line -> line.startsWith("package ") }
            .flatMap { line -> INTERNAL_NAME.findAll(line).map(::layerOf) }
            .toSet()

        private fun layerOf(match: MatchResult): String = match.groupValues[1].ifEmpty { SHARED_CONTEXT }
    }

    private val sources: List<Source> = SOURCE_ROOT.walk().filter { path -> path.extension == "kt" }.map(::Source).toList()

    @Test
    fun everyPackageIsInTheListOfLayers() {
        assertThat(sources.mapNotNull { source -> source.layer }.toSet()).containsExactlyInAnyOrderElementsOf(LAYERS)
    }

    @Test
    fun aLayerUsesOnlyTheLayersBelowIt() {
        val violations = sources.filter { source -> source.layer != null }.flatMap { source ->
            source.usedLayers
                .filter { used -> LAYERS.indexOf(used) > LAYERS.indexOf(source.layer) }
                .map { used -> "${source.name} is in ${source.layer} and uses $used" }
        }
        assertThat(violations).isEmpty()
    }

    @Test
    fun internalPackagesHaveNoPublicDeclarations() {
        val modifiers = "(?:(?:data|sealed|enum|abstract|open|value) )*"
        val publicDeclaration = Regex("^(?:public |$modifiers(?:class|interface|object|fun|val|var) )")
        val violations = sources.filter { source -> source.layer != null }.flatMap { source ->
            source.lines.filter(publicDeclaration::containsMatchIn).map { line -> "${source.name}: $line" }
        }
        assertThat(violations).isEmpty()
    }

    private companion object {
        val SOURCE_ROOT: Path = Path.of("src/main/kotlin")

        /** `CompileContext` is in the package `internal` itself. */
        const val SHARED_CONTEXT = "(context)"

        /** From the lowest layer to the highest. */
        val LAYERS = listOf(
            "limits", "collections", "charset", SHARED_CONTEXT, "parser", "normalizer", "automaton", "compiler", "generation",
        )

        /** Captures the package, and nothing for a class that is in `internal` itself. */
        val INTERNAL_NAME = Regex("""art\.galushko\.deregex\.internal(?:\.([a-z]+))?\b""")
    }
}
