package art.galushko.deregex.testsupport

import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Runs a test entry point in new JVMs, so that their memory and their static state are the ones under test. */
internal object ChildJvm {
    private const val TIMEOUT_SECONDS: Long = 60L

    /** The smallest supported heap with each collector, because they differ in how much of it they can fill. */
    val SMALL_HEAPS: List<String> = listOf("G1", "Serial", "Parallel").map { gc -> "-Xmx32m -Xss256k -XX:+Use${gc}GC" }

    /** A quarter of the usual stack with all compilers and with the first one alone, because their stack frames differ. */
    val SMALL_STACKS: List<String> = listOf("-Xss256k", "-Xss256k -XX:TieredStopAtLevel=1")

    /** What [mainClass] prints with [argument] and its exit code, for each of [flags]. The JVMs run at the same time. */
    fun runWithEach(flags: List<String>, mainClass: Class<*>, argument: String): Map<String, Result> =
        flags.parallelStream().map { jvmFlags -> jvmFlags to run(jvmFlags, mainClass, argument) }.toList().toMap()

    private fun run(jvmFlags: String, mainClass: Class<*>, argument: String): Result {
        val java = File(System.getProperty("java.home"), "bin/java").absolutePath
        val command = listOf(java) + jvmFlags.split(' ') + listOf("-cp", System.getProperty("java.class.path"), mainClass.name, argument)
        val builder = ProcessBuilder(command).redirectErrorStream(true)
        // These variables can override the flags under test and print a banner into the output.
        builder.environment().keys.removeAll(setOf("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS"))
        val process = builder.start()
        val timedOut = AtomicBoolean(false)
        val watchdog = process.onExit().orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).exceptionally {
            timedOut.set(true)
            process.destroyForcibly()
        }
        val output = process.inputReader().readLines()
        val exitCode = process.waitFor()
        watchdog.cancel(false)
        return Result(exitCode, if (timedOut.get()) output + "timed out after ${TIMEOUT_SECONDS}s" else output)
    }

    /** A JVM that is stopped after [TIMEOUT_SECONDS] has another exit code than 0. */
    data class Result(val exitCode: Int, val output: List<String>)
}
