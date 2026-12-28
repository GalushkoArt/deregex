package art.galushko.deregex.packaging

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.io.File
import java.net.URI
import java.nio.file.Path
import java.util.Locale
import javax.tools.Diagnostic
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import javax.tools.ToolProvider

/** Java code that must not compile, checked with the compiler of the JDK. */
class JavaApiRestrictionsTest {
    @TempDir
    lateinit var outputDirectory: Path

    /** Shows that the snippets below fail for the reason they name, and not because of the class path. */
    @Test
    fun publicApiCompiles() {
        val errors = errorsOf(
            """
            class Snippet {
                RegexOptions options = RegexOptions.builder().maxStates(100).charUniverse(CharUniverse.ofChars("ab")).build();
                Deregex generator = Deregex.compile("a", options);
            }
            """,
        )

        assertThat(errors).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        "Deregex, final",
        "RegexOptions, final",
        "RegexOptionsBuilder, final",
        "CharUniverse, final",
        "RegexSyntaxException, final",
        "UnsupportedRegexFeatureException, final",
        "RegexLimitExceededException, final",
        "UnsatisfiablePatternException, final",
        "RegexGenerationException, sealed",
        "Cardinality, sealed",
        "SelectionMode, sealed",
    )
    fun publicTypesCannotBeExtended(type: String, reason: String) {
        assertThat(errorsOf("abstract class Snippet extends $type { }")).anySatisfy { error -> assertThat(error).contains(reason) }
    }

    /** Java code has `RegexOptions.builder()` for this. */
    @Test
    fun builderFunctionForKotlinIsNotVisible() {
        assertThat(errorsOf("class Snippet { Object value = RegexOptions.Companion.build(builder -> null); }"))
            .singleElement().asString().contains("cannot find symbol")
    }

    @Test
    fun modulesCannotUseInternalClasses() {
        val snippet = "class Snippet { Object type = art.galushko.deregex.internal.limits.WorkBudget.class; }"

        assertThat(errorsOf(snippet)).isEmpty()
        assertThat(errorsOf(snippet, asModule = true))
            .singleElement().asString().contains("package art.galushko.deregex.internal.limits is not visible")
    }

    /** What the Java compiler reports for a file with the class `Snippet`, if the library is on the class path or [asModule]. */
    private fun errorsOf(source: String, asModule: Boolean = false): List<String> {
        val file = object : SimpleJavaFileObject(URI.create("string:///Snippet.java"), JavaFileObject.Kind.SOURCE) {
            override fun getCharContent(ignoreEncodingErrors: Boolean): CharSequence = "import art.galushko.deregex.*;\n${source.trimIndent()}"
        }
        val library = if (asModule) {
            val modulePath = System.getProperty("deregex.jar") + File.pathSeparator + System.getProperty("deregex.runtimeClasspath")
            listOf("--module-path", modulePath, "--add-modules", "art.galushko.deregex", "--class-path", outputDirectory.toString())
        } else {
            listOf("--class-path", System.getProperty("java.class.path"))
        }
        val options = library + listOf("-d", outputDirectory.toString())
        val diagnostics = DiagnosticCollector<JavaFileObject>()
        ToolProvider.getSystemJavaCompiler().getTask(null, null, diagnostics, options, null, listOf(file)).call()
        return diagnostics.diagnostics
            .filter { diagnostic -> diagnostic.kind == Diagnostic.Kind.ERROR }
            .map { diagnostic -> diagnostic.getMessage(Locale.ENGLISH) }
    }
}
