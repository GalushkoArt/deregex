package art.galushko.deregex.testsupport

import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexGenerationException
import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.RegexSyntaxException
import art.galushko.deregex.UnsupportedRegexFeatureException

/** What compiling a pattern ends in, as text that a child JVM can print and a test can compare exactly. */
internal object CompileOutcomes {
    fun outcomeOf(pattern: String, options: RegexOptions): String = describe {
        Deregex.compile(pattern, options)
        "compiled"
    }

    /** Result of [action], or the exact exception class plus everything it reports except the pattern preview. */
    fun describe(action: () -> String): String = try {
        action()
    } catch (failure: RegexGenerationException) {
        val report = when (failure) {
            is RegexSyntaxException -> "@${failure.index}: ${failure.detail}"
            is UnsupportedRegexFeatureException -> "@${failure.index}: ${failure.feature}"
            is RegexLimitExceededException -> " ${failure.limitName} ${failure.limit}"
            else -> ": ${failure.message}"
        }
        failure.javaClass.simpleName + report
    }
}
