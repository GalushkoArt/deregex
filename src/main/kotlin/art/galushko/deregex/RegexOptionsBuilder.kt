package art.galushko.deregex

/**
 * Builder of [RegexOptions]. [RegexOptions.builder], [RegexOptions.ecma262Builder] and [RegexOptions.toBuilder] create it.
 *
 * [RegexOptions] describes the options and their defaults.
 */
public class RegexOptionsBuilder private constructor(dialect: RegexDialect) {
    @get:JvmSynthetic
    internal var dialect: RegexDialect = dialect
        private set

    /** The dialect decides as long as the caller has not. */
    private var explicitMatchMode: MatchMode? = null

    @get:JvmSynthetic
    internal val matchMode: MatchMode
        get() = explicitMatchMode ?: when (dialect) {
            RegexDialect.JAVA -> MatchMode.FULL
            RegexDialect.ECMA_262 -> MatchMode.SUBSTRING
        }

    @get:JvmSynthetic
    internal var charUniverse: CharUniverse = CharUniverse.ASCII_PRINTABLE
        private set

    @get:JvmSynthetic
    internal var charOrdering: CharOrdering = CharOrdering.READABLE
        private set

    @get:JvmSynthetic
    internal var selection: SelectionMode = SelectionMode.Sequential
        private set

    @get:JvmSynthetic
    internal var customSpaceChars: String? = null
        private set

    @get:JvmSynthetic
    internal var maxPatternLength: Int = RegexOptions.DEFAULT_MAX_PATTERN_LENGTH
        private set

    @get:JvmSynthetic
    internal var maxOutputLength: Int = RegexOptions.DEFAULT_MAX_OUTPUT_LENGTH
        private set

    @get:JvmSynthetic
    internal var maxStates: Int = RegexOptions.DEFAULT_MAX_STATES
        private set

    /** Sets [RegexOptions.dialect]. The match mode follows the dialect, unless [matchMode] was called. */
    public fun dialect(dialect: RegexDialect): RegexOptionsBuilder = apply { this.dialect = dialect }

    /** Sets [RegexOptions.matchMode]. */
    public fun matchMode(matchMode: MatchMode): RegexOptionsBuilder = apply { explicitMatchMode = matchMode }

    /** Sets [RegexOptions.charUniverse]. */
    public fun charUniverse(charUniverse: CharUniverse): RegexOptionsBuilder = apply { this.charUniverse = charUniverse }

    /** Sets [RegexOptions.charOrdering]. */
    public fun charOrdering(charOrdering: CharOrdering): RegexOptionsBuilder = apply { this.charOrdering = charOrdering }

    /** Sets [RegexOptions.selection]. */
    public fun selection(selection: SelectionMode): RegexOptionsBuilder = apply { this.selection = selection }

    /** Sets [RegexOptions.customSpaceChars], or goes back to the characters of the dialect if [chars] is `null`. */
    public fun customSpaceChars(chars: String?): RegexOptionsBuilder = apply { customSpaceChars = chars }

    /** Sets [RegexOptions.maxPatternLength]. */
    public fun maxPatternLength(limit: Int): RegexOptionsBuilder = apply { maxPatternLength = limit }

    /** Sets [RegexOptions.maxOutputLength]. */
    public fun maxOutputLength(limit: Int): RegexOptionsBuilder = apply { maxOutputLength = limit }

    /** Sets [RegexOptions.maxStates]. */
    public fun maxStates(limit: Int): RegexOptionsBuilder = apply { maxStates = limit }

    /**
     * Creates the options.
     *
     * @throws IllegalArgumentException if a value is not allowed
     */
    public fun build(): RegexOptions = RegexOptions.fromBuilder(this)

    internal companion object {
        @JvmSynthetic
        internal fun create(dialect: RegexDialect): RegexOptionsBuilder = RegexOptionsBuilder(dialect)
    }
}
