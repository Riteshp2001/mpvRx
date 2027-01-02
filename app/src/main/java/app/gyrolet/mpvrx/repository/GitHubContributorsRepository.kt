/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.repository

import android.content.Context
import android.util.Patterns
import app.gyrolet.mpvrx.network.awaitResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale

@Serializable
internal data class GitHubContributor(
  val displayName: String,
  val avatarUrl: String?,
  val profileUrl: String?,
  val contributions: Int,
)

@Serializable
internal data class GitHubCommunityMember(
  val login: String,
  val avatarUrl: String?,
  val profileUrl: String,
  val issuesReported: Int = 0,
  val feedbackComments: Int = 0,
)

/** A complete, dated public GitHub community ranking, never a capped page scan. */
@Serializable
internal data class GitHubCommunitySnapshot(
  val asOfEpochMs: Long,
  val issuePages: Int,
  val commentPages: Int,
  val entries: List<GitHubCommunityMember>,
)

internal class GitHubContributorsRepository(
  private val client: OkHttpClient,
  private val json: Json,
  context: Context,
) {
  private val applicationContext = context.applicationContext
  private val preferences = applicationContext.getSharedPreferences("hall_of_fame", Context.MODE_PRIVATE)
  private val cacheMutex = Mutex()
  private val communityRefreshMutex = Mutex()
  private val bundledCommunity by lazy {
    runCatching {
      applicationContext.assets
        .open(COMMUNITY_ASSET)
        .bufferedReader()
        .use {
          json.decodeFromString(GitHubCommunitySnapshot.serializer(), it.readText())
        }.takeIf(::isValidCommunitySnapshot)
    }.getOrNull()
  }

  suspend fun contributors(forceRefresh: Boolean = false): Result<List<GitHubContributor>> =
    cachedCredits("contributors", GitHubContributor.serializer(), forceRefresh) {
      fetchPages("contributors", GitHubContributorResponse.serializer(), mapOf("anon" to "1"))
        .entries
        .filterNot {
          it.type.equals("Bot", ignoreCase = true) ||
            it.login?.endsWith("[bot]", ignoreCase = true) == true ||
            it.name?.endsWith("[bot]", ignoreCase = true) == true
        }.mapNotNull { contributor ->
          val login = contributor.login?.trim()?.takeIf(String::isNotBlank)
          val name =
            login ?: contributor.name
              ?.trim()
              ?.takeIf(String::isNotBlank)
              ?.takeUnless { Patterns.EMAIL_ADDRESS.matcher(it).find() }
          name?.let {
            GitHubContributor(
              displayName = it,
              avatarUrl = avatarThumbnail(contributor.avatarUrl),
              profileUrl = login?.let { user -> "https://github.com/$user" },
              contributions = contributor.contributions.coerceAtLeast(0),
            )
          }
        }.groupBy { it.profileUrl ?: "anonymous:${it.displayName}" }
        .values
        .map { entries -> entries.first().copy(contributions = entries.sumOf { it.contributions }) }
        .sortedWith(contributorOrder)
    }

  suspend fun activeContributors(forceRefresh: Boolean = false): Result<List<GitHubContributor>> =
    cachedCredits("active_contributors", GitHubContributor.serializer(), forceRefresh) {
      val since = Instant.now().minus(RECENT_WINDOW_DAYS, ChronoUnit.DAYS).toString()
      fetchPages(
        "commits",
        GitHubCommitResponse.serializer(),
        mapOf("since" to since),
        maxPages = CREDIT_PAGE_LIMIT,
      ).entries
        .distinctBy { it.sha }
        .mapNotNull { it.author?.takeIf(GitHubUserResponse::isPerson) }
        .groupBy { it.login.lowercase(Locale.ROOT) }
        .values
        .map { commits ->
          val author = commits.first()
          GitHubContributor(
            displayName = author.login,
            avatarUrl = avatarThumbnail(author.avatarUrl),
            profileUrl = "https://github.com/${author.login}",
            contributions = commits.size,
          )
        }.sortedWith(contributorOrder)
    }

  /**
   * Render the newest known complete ranking immediately, including offline and on first launch.
   * The old community_top50_v3 cache was built from truncated pages; never read or migrate it.
   */
  suspend fun cachedCommunitySnapshot(): GitHubCommunitySnapshot? =
    withContext(Dispatchers.IO) { latestCommunitySnapshot() }

  suspend fun communityMembers(forceRefresh: Boolean = false): Result<GitHubCommunitySnapshot> =
    withContext(Dispatchers.IO) {
      // A long two-endpoint scan must not block the other Hall of Fame cache lookups.
      communityRefreshMutex.withLock {
        val fallback = latestCommunitySnapshot()
        val now = System.currentTimeMillis()
        val lastAttempt = preferences.getLong(COMMUNITY_LAST_ATTEMPT, 0L)
        if (!forceRefresh && fallback != null &&
          (
            now - fallback.asOfEpochMs < COMMUNITY_REFRESH_INTERVAL_MS ||
              now - lastAttempt in 0L until COMMUNITY_RETRY_INTERVAL_MS
          )
        ) {
          return@withLock Result.success(fallback)
        }

        // A refresh can require close to the unauthenticated 60-requests/hour quota.
        // Check the reported core budget up front and protect other in-app requests.
        preferences.edit().putLong(COMMUNITY_LAST_ATTEMPT, now).apply()
        try {
          val budget =
            CommunityCreditRequestBudget(
              remainingFromGitHub = readCoreRateLimit(),
              maxRequests = COMMUNITY_REQUEST_LIMIT,
              reserve = COMMUNITY_RATE_RESERVE,
            )
          val estimatedPages = fallback?.let { it.issuePages + it.commentPages } ?: COMMUNITY_REQUEST_LIMIT
          check(budget.canCover(estimatedPages)) { "Not enough GitHub API quota for a complete credits refresh" }

          // Stable oldest-first scans avoid new issues moving earlier page boundaries.
          // The two independent streams share the same budget and are committed only together.
          val startedAt = Instant.now()
          val (issues, comments) =
            coroutineScope {
              val issuesDeferred =
                async {
                  fetchPages(
                    "issues",
                    GitHubIssueResponse.serializer(),
                    mapOf("state" to "all", "sort" to "created", "direction" to "asc"),
                    budget = budget,
                  )
                }
              val commentsDeferred =
                async {
                  fetchPages(
                    "issues/comments",
                    GitHubCommentResponse.serializer(),
                    mapOf("sort" to "created", "direction" to "asc"),
                    budget = budget,
                  )
                }
              issuesDeferred.await() to commentsDeferred.await()
            }
          val credits = CommunityCreditCounter()
          issues.entries.forEach { issue ->
            if (issue.pullRequest == null && !Instant.parse(issue.createdAt).isAfter(startedAt)) {
              credits.recordIssue(issue.number, issue.user?.toCreditActor())
            }
          }
          comments.entries.forEach { comment ->
            if (!Instant.parse(comment.createdAt).isAfter(startedAt)) {
              credits.recordComment(
                comment.id,
                comment.issueUrl.substringAfterLast('/').toIntOrNull(),
                comment.user?.toCreditActor(),
              )
            }
          }
          val snapshot =
            GitHubCommunitySnapshot(
              asOfEpochMs = startedAt.toEpochMilli(),
              issuePages = issues.pages,
              commentPages = comments.pages,
              entries =
                credits.topMembers(COMMUNITY_LIMIT).map { member ->
                  GitHubCommunityMember(
                    login = member.actor.login,
                    avatarUrl = avatarThumbnail(member.actor.avatarUrl),
                    profileUrl = "https://github.com/${member.actor.login}",
                    issuesReported = member.issuesReported,
                    feedbackComments = member.feedbackComments,
                  )
                },
            )
          check(isValidCommunitySnapshot(snapshot)) { "Invalid complete community ranking" }
          // A clock adjustment must not replace a newer known snapshot with an older one.
          if (fallback != null && snapshot.asOfEpochMs < fallback.asOfEpochMs) {
            return@withLock Result.success(fallback)
          }
          preferences
            .edit()
            .putString(COMMUNITY_CACHE_KEY, json.encodeToString(GitHubCommunitySnapshot.serializer(), snapshot))
            .apply()
          Result.success(snapshot)
        } catch (cancellation: CancellationException) {
          throw cancellation
        } catch (error: Exception) {
          // Rate limits, interrupted pagination, and HTTP errors never advance the date or
          // promote a partial ranking. The UI keeps the original snapshot's exact timestamp.
          if (fallback != null) Result.success(fallback) else Result.failure(error)
        }
      }
    }

  private fun latestCommunitySnapshot(): GitHubCommunitySnapshot? {
    val cached =
      preferences.getString(COMMUNITY_CACHE_KEY, null)?.let { encoded ->
        runCatching { json.decodeFromString(GitHubCommunitySnapshot.serializer(), encoded) }
          .getOrNull()
          ?.takeIf(::isValidCommunitySnapshot)
      }
    return listOfNotNull(cached, bundledCommunity).maxByOrNull { it.asOfEpochMs }
  }

  private fun isValidCommunitySnapshot(snapshot: GitHubCommunitySnapshot): Boolean {
    val entries = snapshot.entries
    return snapshot.asOfEpochMs > 0L && snapshot.issuePages > 0 && snapshot.commentPages > 0 &&
      entries.size == COMMUNITY_LIMIT &&
      entries.map { it.login.lowercase(Locale.ROOT) }.distinct().size == entries.size &&
      entries.all {
        isCommunityCreditPerson(it.login, null) &&
          it.login.lowercase(Locale.ROOT) !in hallOfFameLeadLogins &&
          it.issuesReported >= 0 && it.feedbackComments >= 0 &&
          (it.issuesReported > 0 || it.feedbackComments > 0) &&
          it.profileUrl == "https://github.com/${it.login}"
      } &&
      entries ==
      entries.sortedWith(
        compareByDescending<GitHubCommunityMember> { it.issuesReported }
          .thenByDescending { it.feedbackComments }
          .thenBy { it.login.lowercase(Locale.ROOT) },
      )
  }

  private suspend fun readCoreRateLimit(): Int =
    client
      .newCall(
        Request
          .Builder()
          .url("https://api.github.com/rate_limit")
          .header("Cache-Control", "no-cache")
          .header("Accept", "application/vnd.github+json")
          .header("X-GitHub-Api-Version", "2022-11-28")
          .header("User-Agent", "mpvRx-Android")
          .build(),
      ).awaitResponse()
      .use { response ->
        check(response.isSuccessful) { "Could not read GitHub API quota" }
        response.header("X-RateLimit-Remaining")?.toIntOrNull()
          ?: error("GitHub API quota is unknown")
      }

  private fun avatarThumbnail(url: String?): String? =
    url
      ?.toHttpUrlOrNull()
      ?.takeIf { it.isHttps && it.host == "avatars.githubusercontent.com" }
      ?.newBuilder()
      ?.setQueryParameter("s", "160")
      ?.build()
      ?.toString()

  private suspend fun <T> cachedCredits(
    key: String,
    serializer: KSerializer<T>,
    forceRefresh: Boolean,
    fetch: suspend () -> List<T>,
  ): Result<List<T>> =
    withContext(Dispatchers.IO) {
      cacheMutex.withLock {
        val listSerializer = ListSerializer(serializer)
        val cached =
          preferences.getString(key, null)?.let { encoded ->
            runCatching { json.decodeFromString(listSerializer, encoded) }.getOrNull()
          }
        val age = System.currentTimeMillis() - preferences.getLong("${key}_updated", 0L)
        if (!forceRefresh && cached != null && age in 0L until CACHE_TTL_MS) {
          return@withLock Result.success(cached)
        }
        try {
          val entries = fetch()
          if (entries.isEmpty() && !cached.isNullOrEmpty()) return@withLock Result.success(cached)
          preferences
            .edit()
            .putString(key, json.encodeToString(listSerializer, entries))
            .putLong("${key}_updated", System.currentTimeMillis())
            .apply()
          Result.success(entries)
        } catch (cancellation: CancellationException) {
          throw cancellation
        } catch (error: Exception) {
          if (cached != null) Result.success(cached) else Result.failure(error)
        }
      }
    }

  private data class PagedCredits<T>(
    val entries: List<T>,
    val pages: Int,
  )

  private suspend fun <T> fetchPages(
    endpoint: String,
    serializer: KSerializer<T>,
    parameters: Map<String, String> = emptyMap(),
    maxPages: Int = Int.MAX_VALUE,
    budget: CommunityCreditRequestBudget? = null,
  ): PagedCredits<T> {
    val entries = mutableListOf<T>()
    var pageNumber = 1
    val initialUrl =
      "$API_URL/$endpoint"
        .toHttpUrl()
        .newBuilder()
        .addQueryParameter("per_page", PAGE_SIZE.toString())
        .addQueryParameter("page", pageNumber.toString())
    parameters.forEach { (name, value) -> initialUrl.addQueryParameter(name, value) }
    var nextUrl = initialUrl.build()
    val visited = mutableSetOf(nextUrl)
    do {
      check(budget?.reservePage() != false) { "Community credits request budget exhausted" }
      val request =
        Request
          .Builder()
          .url(nextUrl)
          .header("Accept", "application/vnd.github+json")
          .header("X-GitHub-Api-Version", "2022-11-28")
          .header("User-Agent", "mpvRx-Android")
          .build()
      val next =
        client.newCall(request).awaitResponse().use { response ->
          budget?.observeRemaining(response.header("X-RateLimit-Remaining")?.toIntOrNull())
          check(response.isSuccessful && response.code != 202) {
            if (response.header("x-ratelimit-remaining") == "0") {
              "GitHub API rate limit reached while loading credits"
            } else {
              "GitHub credits request failed with HTTP ${response.code}"
            }
          }
          val pageEntries = json.decodeFromString(ListSerializer(serializer), response.body.string())
          entries += pageEntries
          val linkHeader = response.header("Link")
          val nextLink = nextGitHubCreditPage(linkHeader)
          when {
            pageEntries.isEmpty() -> {
              check(budget == null || nextLink == null) { "Unexpected empty GitHub credits page" }
              null
            }
            nextLink != null ->
              nextLink
                .toHttpUrlOrNull()
                ?.takeIf { it.isHttps && it.host == "api.github.com" }
                ?: error("Invalid GitHub credits pagination link")
            linkHeader == null && pageEntries.size == PAGE_SIZE ->
              initialUrl.setQueryParameter("page", (pageNumber + 1).toString()).build()
            else -> null
          }
        }
      if (next == null) break
      if (pageNumber >= maxPages) {
        check(budget == null) { "Incomplete community credits scan" }
        break
      }
      check(visited.add(next)) { "Repeated GitHub credits page" }
      nextUrl = next
      pageNumber++
    } while (true)
    return PagedCredits(entries, pageNumber)
  }

  @Serializable
  private data class GitHubContributorResponse(
    val login: String? = null,
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val contributions: Int = 0,
    val type: String? = null,
  )

  @Serializable
  private data class GitHubUserResponse(
    val login: String,
    val type: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
  ) {
    fun isPerson(): Boolean =
      login.isNotBlank() && !type.equals("Bot", true) && !login.endsWith("[bot]", ignoreCase = true)

    fun toCreditActor(): CommunityCreditActor? =
      if (isCommunityCreditPerson(login, type)) CommunityCreditActor(login, avatarUrl) else null
  }

  @Serializable
  private data class GitHubCommitResponse(
    val sha: String,
    val author: GitHubUserResponse? = null,
  )

  @Serializable
  private data class GitHubIssueResponse(
    val number: Int,
    @SerialName("created_at") val createdAt: String,
    val user: GitHubUserResponse? = null,
    @SerialName("pull_request") val pullRequest: kotlinx.serialization.json.JsonObject? = null,
  )

  @Serializable
  private data class GitHubCommentResponse(
    val id: Long,
    @SerialName("created_at") val createdAt: String,
    val user: GitHubUserResponse? = null,
    @SerialName("issue_url") val issueUrl: String,
  )

  private companion object {
    const val API_URL = "https://api.github.com/repos/Riteshp2001/mpvRx"
    const val PAGE_SIZE = 100
    const val RECENT_WINDOW_DAYS = 90L
    const val CREDIT_PAGE_LIMIT = 3
    const val COMMUNITY_LIMIT = 50
    const val COMMUNITY_ASSET = "hall_of_fame_community.json"
    const val COMMUNITY_CACHE_KEY = "community_complete_v4"
    const val COMMUNITY_LAST_ATTEMPT = "community_complete_v4_attempt"
    const val COMMUNITY_REQUEST_LIMIT = 52
    const val COMMUNITY_RATE_RESERVE = 6
    const val COMMUNITY_REFRESH_INTERVAL_MS = 7L * 24L * 60L * 60L * 1_000L
    const val COMMUNITY_RETRY_INTERVAL_MS = 24L * 60L * 60L * 1_000L
    const val CACHE_TTL_MS = 24L * 60L * 60L * 1_000L
    val contributorOrder =
      compareByDescending<GitHubContributor> { it.contributions }
        .thenBy { it.displayName.lowercase(Locale.ROOT) }
  }
}
