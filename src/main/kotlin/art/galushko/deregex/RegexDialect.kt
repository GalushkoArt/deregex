package art.galushko.deregex

/**
 * Regular expression syntax that a pattern is written in.
 *
 * Some constructs describe languages that a finite automaton cannot recognize, for example backreferences. Both
 * dialects reject them with [UnsupportedRegexFeatureException]. The
 * [syntax reference](https://github.com/GalushkoArt/deregex/blob/main/docs/syntax.md) lists what each dialect accepts.
 *
 * Unicode properties and case folding use the Unicode data of the running JVM, which is Unicode 15.0 on JDK 21. An
 * engine with newer tables can treat characters that were added later differently.
 */
public enum class RegexDialect {
    /** Syntax and meaning of [java.util.regex.Pattern]. */
    JAVA,

    /**
     * Syntax and meaning of JavaScript regular expressions (ECMA-262).
     *
     * Escapes that ECMA-262 does not define stand for the escaped character, as they do in JavaScript without the `u`
     * flag. The inline flag `(?i)` folds case like the JavaScript flags `iu`, so `(?i)k` also matches the Kelvin sign
     * `U+212A`.
     */
    ECMA_262,
}
