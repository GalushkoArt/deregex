package art.galushko.deregex

/** Decides which part of a string has to match the pattern. */
public enum class MatchMode {
    /** The whole string has to match, like [java.util.regex.Matcher.matches]. */
    FULL,

    /**
     * Any part of the string may match, like [java.util.regex.Matcher.find] and `RegExp.prototype.test` in JavaScript.
     *
     * Unless the pattern is anchored with `^` and `$`, generated strings can have characters around the match.
     */
    SUBSTRING,
}
