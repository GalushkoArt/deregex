package art.galushko.deregex.internal.generation

import art.galushko.deregex.internal.automaton.MintermOrderIndex
import art.galushko.deregex.internal.charset.OrderingSegment
import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.collections.IntSetTable
import art.galushko.deregex.internal.limits.ByteBudget

/**
 * Generates one string after another in shortlex order: by length, and within a length by the order of the
 * characters. It follows sets of states, so it works for ambiguous automata too and never repeats a string.
 *
 * Within a length this is a depth-first walk. Its path has one frame per chosen character plus the open frame that
 * chooses the next one. A frame is two `int`s, both reserved when a length starts. [positions] holds the character of
 * the frame, or the next one to try in the open frame, as a position of [MintermOrderIndex]. [stateSets] holds the
 * states that the frame starts from as an id of [distinctSets], so any number of frames can share a set. The set after
 * the character of the open frame, when it is known, is kept as one more entry.
 *
 * [text] holds the characters of the closed frames, so a finished path only has to be copied.
 */
internal class ShortlexWalk(private val context: GenerationContext) {
    private val automaton = context.automaton
    private val segments = context.alphabet.orderingSegments
    private val order = context.alphabet.orderIndex
    private val byteBudget =
        ByteBudget(context.compiled.pattern, "walkMemory", context.compiled.limits.maxWalkMemoryBytes)
    private var positions: IntBuffer
    private var stateSets: IntBuffer
    private val distinctSets: IntSetTable
    private val nextStates: IntBuffer
    private var text: StringBuilder = StringBuilder(0)
    private var textBytes: Long = 0L

    /** Ordering segment of the position in the open frame. */
    private var openSegment: Int = 0

    /** Shortest length that the walk has not started yet. */
    private var nextLength: Int = context.lengths.first
    private var completions: CompletionTable? = null

    /** Units that the walk still has to choose for the current length. */
    private var remaining: Int = 0

    init {
        byteBudget.reserve(automaton.estimatedBytes())
        positions = IntBuffer(byteBudget)
        stateSets = IntBuffer(byteBudget)
        distinctSets = IntSetTable(byteBudget)
        nextStates = IntBuffer(byteBudget)
    }

    /** The next string, or `null` after the last one. */
    fun next(): String? {
        if (!moveToNext()) {
            return null
        }
        context.workBudget.charge(text.length.toLong())
        return text.toString().also { popFrame() }
    }

    /** Skips [count] strings and tells whether there were that many. */
    fun skip(count: Long): Boolean {
        for (i in 0 until count) {
            if (!moveToNext()) {
                return false
            }
            popFrame()
        }
        return true
    }

    /** Moves to the next complete path. [text] is its string until [popFrame]. */
    private fun moveToNext(): Boolean {
        while (true) {
            context.workBudget.charge(1L)
            if (completePath()) {
                return true
            }
            val length = context.compiled.lengths.firstIn(nextLength..context.lengths.last) ?: return false
            startLength(length)
            nextLength = length + 1
        }
    }

    private fun startLength(length: Int) {
        // The table of the previous length must not be alive next to the new one.
        completions = null
        val table = context.completions(length, countsStrings = false)
        completions = table
        nextStates.clear()
        automaton.initialStates.filter { state -> table.canComplete(state, length) }.forEach(nextStates::add)
        positions.release()
        stateSets.release()
        positions = IntBuffer(byteBudget, length + 1)
        stateSets = IntBuffer(byteBudget, length + 1)
        resetText(length)
        pushStateSet()
        openFrame()
        remaining = length
    }

    private fun resetText(capacity: Int) {
        text = StringBuilder(0)
        byteBudget.release(textBytes)
        textBytes = capacity * TEXT_BYTES_PER_UNIT
        byteBudget.reserve(textBytes)
        text = StringBuilder(capacity)
    }

    private fun openFrame() {
        positions.add(0)
        openSegment = 0
    }

    /** Extends the current path to the full length, or goes back to try other characters. */
    private fun completePath(): Boolean {
        while (positions.size > 0) {
            context.workBudget.charge(1L)
            if (remaining == 0) {
                return true
            }
            if (!stepOpenFrame()) {
                popFrame()
            }
        }
        return false
    }

    /** Chooses the next character that can still be completed, or returns `false` when none is left. */
    private fun stepOpenFrame(): Boolean {
        val open = positions.size - 1
        while (openSegment < segments.size) {
            val segment = segments[openSegment]
            if (segment.utf16Width <= remaining && findNextSet(segment)) {
                text.appendCodePoint(segment.startCodePoint + (positions.getAt(open) - order.segmentStart(openSegment)))
                remaining -= segment.utf16Width
                openFrame()
                return true
            }
            context.workBudget.charge(1L)
            openSegment++
            positions.setAt(open, order.segmentStart(openSegment))
        }
        return false
    }

    /** Whether some state is left after a character of [segment], in which case their set is the last entry. */
    private fun findNextSet(segment: OrderingSegment): Boolean {
        if (stateSets.size > positions.size) {
            return true
        }
        nextStates.clear()
        val table = requireNotNull(completions)
        val current = setIdAt(stateSets.size - 1)
        for (i in distinctSets.startOf(current) until distinctSets.startOf(current + 1)) {
            automaton.forEachTarget(distinctSets.memberAt(i), segment.mintermId, context.workBudget) { target ->
                if (table.canComplete(target, remaining - segment.utf16Width)) {
                    nextStates.add(target)
                }
            }
        }
        if (nextStates.size == 0) {
            return false
        }
        nextStates.sortDistinct()
        pushStateSet()
        return true
    }

    /** Closes the open frame and moves the frame before it to its next character. */
    private fun popFrame() {
        positions.removeLast()
        val open = positions.size - 1
        if (open < 0) {
            popStateSet()
            return
        }
        val position = positions.getAt(open)
        openSegment = order.segmentAt(position)
        val width = segments[openSegment].utf16Width
        text.setLength(text.length - width)
        remaining += width
        positions.setAt(open, position + 1)
        // Characters of one segment lead to the same states, so the set of the closed frame is still wanted.
        if (position + 1 == order.segmentStart(openSegment + 1)) {
            openSegment++
            popStateSet()
        }
    }

    /** Appends the set in [nextStates]. An entry that brought its set into the table is stored inverted. */
    private fun pushStateSet() {
        val known = distinctSets.idOf(nextStates)
        if (known != IntSetTable.NONE) {
            stateSets.add(known)
        } else {
            distinctSets.add(nextStates)
            stateSets.add((distinctSets.size - 1).inv())
        }
    }

    private fun popStateSet() {
        if (stateSets.removeLast() < 0) {
            distinctSets.removeLast()
        }
    }

    private fun setIdAt(index: Int): Int {
        val entry = stateSets.getAt(index)
        return if (entry < 0) entry.inv() else entry
    }

    private companion object {
        /** Two bytes per UTF-16 unit, in [text] and in the string made from it. */
        const val TEXT_BYTES_PER_UNIT: Long = 4L
    }
}
