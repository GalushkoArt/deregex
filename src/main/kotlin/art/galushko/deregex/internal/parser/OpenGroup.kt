package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.charset.RegexFlags

/** A group whose closing parenthesis was not read yet, or the whole pattern. */
internal class OpenGroup(
    private val cursor: ParserCursor,
    val kind: GroupKind,
    val start: Int,
    /** Position in [GroupNames] where the group starts. */
    val names: Int,
) {
    /** The flags in effect around the group. */
    val outerFlags: RegexFlags = cursor.activeFlags

    /** The branches that end before the current position. */
    val branches = ArrayList<RegexAst>()

    /** The branch at the current position. */
    var branch = SequenceBuilder(cursor)
        private set

    /** Position in [GroupNames] where [branch] starts. */
    var branchNames: Int = names

    fun endBranch() {
        branches.add(branch.build())
        branch = SequenceBuilder(cursor)
    }
}
