package art.galushko.deregex.internal.charset

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class JavaPropertyNamesTest {
    @ParameterizedTest
    @ValueSource(strings = ["(?U)", "(?i)", "(?iU)"])
    fun flagsChangeAPropertyAsInJava(inlineFlags: String) {
        val cased = listOf("Lu", "Ll", "Lt", "IsLu", "IsLl", "IsLt", "javaLowerCase", "javaUpperCase", "javaTitleCase", "L", "IsAlphabetic") +
            listOf("IsUppercase", "IsUPPER", "IsLowercase", "Islower", "IsTitlecase", "gc=Lu", "gc=Ll", "gc=Lt", "gc=Lower", "general_category=Alpha")

        val different = (PropertyNames.POSIX_CLASSES + cased).parallelStream()
            .filter { name -> find(name, flagsOf(inlineFlags))?.computeCodePoints() != JavaRegex.charactersOf("$inlineFlags\\p{$name}") }
            .toList()

        assertThat(different).isEmpty()
    }

    @Test
    fun keysMeanTheSameAsInJava() {
        val names = listOf(
            "gc=Lu", "GC=Lu", "General_Category=Nd", "gc=javaDigit", "sc=Greek", "script=GREK", "SCRIPT=greek", "blk=Greek", "Block=BasicLatin",
        )

        assertThat(names).allSatisfy { name ->
            assertThat(find(name)?.computeCodePoints()).isEqualTo(JavaRegex.charactersOf("\\p{$name}"))
        }
    }

    @Test
    fun acceptsTheSameNamesAsJava() {
        val names = PropertyNames.PLAIN + PropertyNames.BINARY_PROPERTIES + listOf("Cs", "Greek", "Grek", "Old_Italic", "BasicLatin", "Foo", "")
        val spellings = names.flatMap { name -> listOf(name, name.lowercase(), name.uppercase()) }.distinct()
        val prefixes = listOf("", "Is", "In", "is", "IS", "gc=", "GC=", "general_category=", "sc=", "script=", "blk=", "block=", "Is=", "scx=", "=")
        val candidates = prefixes.flatMap { prefix -> spellings.map { spelling -> prefix + spelling } }

        val different = candidates.filter { name ->
            (JavaPropertyNames.find(name, RegexFlags.NONE) != null) != JavaRegex.accepts("\\p{$name}")
        }

        assertThat(different).isEmpty()
    }

    @Test
    fun theUnicodeFlagIgnoresTheCaseOfClassNames() {
        val spellings = PropertyNames.POSIX_CLASSES.flatMap { name -> listOf(name, name.lowercase(), name.uppercase()) }

        assertThat(spellings).allSatisfy { name ->
            assertThat(find(name, RegexFlags.UNICODE_CLASSES)?.computeCodePoints()).isEqualTo(JavaRegex.charactersOf("(?U)\\p{$name}"))
        }
    }

    @Test
    fun surrogatesAreUnsupported() {
        for (flags in listOf(RegexFlags.NONE, RegexFlags.UNICODE_CLASSES, RegexFlags.IGNORE_CASE)) {
            assertThat(listOf("Cs", "IsCs", "gc=Cs", "general_category=Cs").map { name -> JavaPropertyNames.find(name, flags) })
                .containsOnly(PropertyLookup.SURROGATES)
        }
    }

    private fun find(name: String, flags: RegexFlags = RegexFlags.NONE): UnicodeProperty? =
        (JavaPropertyNames.find(name, flags) as? PropertyLookup.Found)?.property
}
