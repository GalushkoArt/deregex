package art.galushko.deregex.internal.charset

/** A set of characters that a pattern can refer to by [name] in `\p{...}`. */
internal class UnicodeProperty(
    val name: String,
    private val computeMembers: () -> CodePointRangeSet,
) {
    /** For most properties this tests every character there is. [UnicodePropertyResolver] keeps the results. */
    fun computeCodePoints(): CodePointRangeSet = computeMembers()
}

/** What the name in a `\p{...}` refers to. */
internal sealed interface PropertyLookup {
    data class Found(val property: UnicodeProperty) : PropertyLookup

    /** The dialect has a property of this name, but the library cannot generate from it. */
    data class Unsupported(val feature: String) : PropertyLookup

    companion object {
        /** Surrogates are no characters, so no generated string can have them. */
        val SURROGATES: PropertyLookup = Unsupported("surrogate Unicode category \\p{Cs}")

        /** Returns `null` for a name that does not exist. */
        fun of(property: UnicodeProperty?): PropertyLookup? = property?.let { found -> Found(found) }
    }
}
