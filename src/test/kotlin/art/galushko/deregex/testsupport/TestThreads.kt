package art.galushko.deregex.testsupport

import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask

/** Runs code on other threads and hands its result or failure to the caller. */
internal object TestThreads {
    private const val SMALL_STACK_BYTES: Long = 256L * 1024

    /** Result of [action] on a thread with a stack of 256 KiB, where recursion over a long pattern overflows. */
    fun <T> onSmallStack(action: () -> T): T {
        val task = FutureTask(action)
        Thread(null, task, "small-stack", SMALL_STACK_BYTES).start()
        return unwrapped { task.get() }
    }

    /** Results of [action] on [threads] threads that start at the same moment, in the order of their numbers. */
    fun <T> race(threads: Int, action: (thread: Int) -> T): List<T> {
        val start = CyclicBarrier(threads)
        val racers = List(threads) { thread ->
            Callable {
                start.await()
                action(thread)
            }
        }
        return Executors.newFixedThreadPool(threads).use { pool ->
            pool.invokeAll(racers).map { racer -> unwrapped { racer.get() } }
        }
    }

    private fun <T> unwrapped(result: () -> T): T = try {
        result()
    } catch (failure: ExecutionException) {
        throw failure.cause ?: failure
    }
}
