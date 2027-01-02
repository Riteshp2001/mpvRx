// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityCreditCounterTest {
  private val reporter = CommunityCreditActor("Reporter", null)
  private val feedback = CommunityCreditActor("Feedback", null)

  @Test
  fun countsReportsBeyondThreePagesWithoutDuplicates() {
    val counter = CommunityCreditCounter()
    for (number in 1..405) counter.recordIssue(number, reporter)
    counter.recordIssue(405, reporter)
    counter.recordIssue(406, reporter.copy(login = "REPORTER"))
    assertEquals(406, counter.members().single().issuesReported)
  }

  @Test
  fun onlyRealIssueCommentsCountEvenWhenIssueAuthorIsNotCredited() {
    val counter = CommunityCreditCounter()
    counter.recordIssue(1, reporter)
    counter.recordIssue(2, null)
    counter.recordComment(100L, 1, feedback)
    counter.recordComment(100L, 1, feedback)
    counter.recordComment(101L, 2, feedback)
    counter.recordComment(102L, 3, feedback) // PR or unavailable issue.
    counter.recordComment(103L, 1, null) // Bot.
    assertEquals(listOf(CommunityCredit(reporter, 1, 0), CommunityCredit(feedback, 0, 2)), counter.members())
  }

  @Test
  fun countsFeedbackBeyondThreePagesAndKeepsCaseInsensitiveIdentity() {
    val counter = CommunityCreditCounter()
    counter.recordIssue(1, reporter)
    for (id in 1L..450L) counter.recordComment(id, 1, feedback)
    counter.recordComment(450L, 1, feedback)
    counter.recordComment(451L, 1, feedback.copy(login = "feedback"))
    assertEquals(451, counter.members().last().feedbackComments)
  }

  @Test
  fun preservesGitHubsCursorAndStopsAtLastPage() {
    val url = "https://api.github.com/repositories/42/issues?page=2&after=abc%3D"
    assertEquals(
      url,
      nextGitHubCreditPage(
        "<$url>; rel=\"next\", <https://api.github.com/repositories/42/issues?page=9>; rel=\"last\"",
      ),
    )
    assertNull(nextGitHubCreditPage("<$url>; rel=\"prev\""))
  }

  @Test
  fun topFiftyExcludesLeadsBeforeTakingLimit() {
    val counter = CommunityCreditCounter()
    var issue = 1
    repeat(100) { counter.recordIssue(issue++, CommunityCreditActor("Riteshp2001", null)) }
    repeat(75) { counter.recordIssue(issue++, CommunityCreditActor("Marlboro-Advance", null)) }
    repeat(60) { index ->
      counter.recordIssue(issue++, CommunityCreditActor("member" + index.toString().padStart(2, '0'), null))
    }
    val results = counter.topMembers(50)
    assertEquals(50, results.size)
    assertEquals("member00", results.first().actor.login)
    assertEquals("member49", results.last().actor.login)
  }

  @Test
  fun communityRejectsAnonymousDeletedAndBotAccounts() {
    assertFalse(isCommunityCreditPerson("", null))
    assertFalse(isCommunityCreditPerson("ghost", "User"))
    assertFalse(isCommunityCreditPerson("build[bot]", "User"))
    assertFalse(isCommunityCreditPerson("Automation", "Bot"))
    assertTrue(isCommunityCreditPerson("WaruiDevil", "User"))
  }

  @Test
  fun requestBudgetAllowsCompleteHistoryAndProtectsRateReserve() {
    val budget = CommunityCreditRequestBudget(60, maxRequests = 52, reserve = 6)
    assertTrue(budget.canCover(45))
    assertFalse(budget.canCover(53))
    repeat(45) { assertTrue(budget.reservePage()) }
    assertTrue(budget.canCover(7))
    repeat(7) { assertTrue(budget.reservePage()) }
    assertFalse(budget.reservePage())
  }

  @Test
  fun requestBudgetNeverIncreasesFromOutOfOrderParallelResponse() {
    val budget = CommunityCreditRequestBudget(60, maxRequests = 52, reserve = 6)
    assertTrue(budget.reservePage())
    assertTrue(budget.reservePage())
    budget.observeRemaining(8)
    budget.observeRemaining(40) // older response delivered after the smaller quota
    assertTrue(budget.canCover(2))
    assertFalse(budget.canCover(3))
    repeat(2) { assertTrue(budget.reservePage()) }
    assertFalse(budget.reservePage())
  }

  @Test
  fun insufficientQuotaRejectsCompleteScanBeforeAnyPageIsFetched() {
    val budget = CommunityCreditRequestBudget(35, maxRequests = 52, reserve = 6)
    assertFalse(budget.canCover(45))
    assertTrue(budget.canCover(29))
  }
}
