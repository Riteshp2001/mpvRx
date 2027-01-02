// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository

import java.util.Locale

/** Lead cards are displayed separately from the community's top 50. */
internal val hallOfFameLeadLogins = setOf("marlboro-advance", "riteshp2001")

internal fun isCommunityCreditPerson(
  login: String,
  type: String?,
): Boolean =
  login.isNotBlank() && !login.equals("ghost", ignoreCase = true) &&
    !type.equals("Bot", ignoreCase = true) && !login.endsWith("[bot]", ignoreCase = true)

internal data class CommunityCreditActor(
  val login: String,
  val avatarUrl: String?,
)

internal data class CommunityCredit(
  val actor: CommunityCreditActor,
  val issuesReported: Int = 0,
  val feedbackComments: Int = 0,
)

/** Counts distinct real issues and their comments, independent of API page boundaries. */
internal class CommunityCreditCounter {
  private val issueNumbers = mutableSetOf<Int>()
  private val commentIds = mutableSetOf<Long>()
  private val members = linkedMapOf<String, CommunityCredit>()

  fun recordIssue(
    number: Int,
    actor: CommunityCreditActor?,
  ) {
    // A bot/ghost-authored issue still has real community feedback.
    if (issueNumbers.add(number)) credit(actor, issue = true)
  }

  fun recordComment(
    id: Long,
    issueNumber: Int?,
    actor: CommunityCreditActor?,
  ) {
    if (issueNumber in issueNumbers && commentIds.add(id)) credit(actor, issue = false)
  }

  private fun credit(
    actor: CommunityCreditActor?,
    issue: Boolean,
  ) {
    if (actor == null) return
    val key = actor.login.lowercase(Locale.ROOT)
    val current = members[key] ?: CommunityCredit(actor)
    members[key] =
      if (issue) {
        current.copy(issuesReported = current.issuesReported + 1)
      } else {
        current.copy(feedbackComments = current.feedbackComments + 1)
      }
  }

  fun members(): List<CommunityCredit> =
    members.values.sortedWith(
      compareByDescending<CommunityCredit> { it.issuesReported }
        .thenByDescending { it.feedbackComments }
        .thenBy { it.actor.login.lowercase(Locale.ROOT) },
    )

  fun topMembers(limit: Int): List<CommunityCredit> =
    members()
      .filterNot { it.actor.login.lowercase(Locale.ROOT) in hallOfFameLeadLogins }
      .take(limit)
}

/** GitHub may return cursor-based next links; rebuilding page=N would lose the cursor. */
internal fun nextGitHubCreditPage(linkHeader: String?): String? =
  linkHeader?.let { Regex("<([^>]+)>\\s*;\\s*rel=\"next\"").find(it)?.groupValues?.get(1) }

/**
 * Shared budget for the two paginated community endpoints. A full scan may finish only if
 * both endpoints reach the last page; otherwise the old complete snapshot remains authoritative.
 * Requests are reserved before sending and the remaining quota can only decrease within a scan.
 */
internal class CommunityCreditRequestBudget(
  remainingFromGitHub: Int,
  private val maxRequests: Int,
  private val reserve: Int,
) {
  private var remaining = remainingFromGitHub.coerceAtLeast(0)
  private var used = 0

  @Synchronized
  fun canCover(pages: Int): Boolean =
    pages >= 0 && pages <= maxRequests - used && pages <= (remaining - reserve).coerceAtLeast(0)

  @Synchronized
  fun reservePage(): Boolean {
    if (!canCover(1)) return false
    used++
    remaining--
    return true
  }

  @Synchronized
  fun observeRemaining(serverRemaining: Int?) {
    if (serverRemaining != null) remaining = minOf(remaining, serverRemaining.coerceAtLeast(0))
  }
}
