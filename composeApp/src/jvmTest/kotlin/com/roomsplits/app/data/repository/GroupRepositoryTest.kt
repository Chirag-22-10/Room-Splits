package com.roomsplits.app.data.repository

import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.GroupApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.MemberRole
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.builtins.ListSerializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** A tiny in-memory stand-in for the groups API. */
class GroupRepositoryTest {
    private val now = Instant.fromEpochSeconds(1_800_000_000)
    private val server = mutableMapOf<String, Group>()
    private var offline = false

    private fun group(id: String, name: String, updatedAt: Instant = now) = Group(
        id = id,
        name = name,
        type = GroupType.HOME,
        currency = "INR",
        createdBy = "u1",
        createdAt = now,
        updatedAt = updatedAt,
        members = listOf(Member("m1", "u1", "Asha", role = MemberRole.OWNER, joinedAt = now)),
    )

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun repository(database: DatabaseProvider = DatabaseProvider(JvmSqlDriverFactory(null))): GroupRepository {
        val engine = MockEngine { request ->
            if (offline) throw IOException("offline")
            val path = request.url.encodedPath.removePrefix("/")
            val parts = path.split('/')
            when {
                path == "groups" && request.method == HttpMethod.Get ->
                    json(AppJson.encodeToString(ListSerializer(Group.serializer()), server.values.toList()))

                path == "groups" && request.method == HttpMethod.Post -> {
                    val body = AppJson.decodeFromString(
                        CreateGroupRequest.serializer(),
                        (request.body as TextContent).text,
                    )
                    val created = group(body.id, body.name)
                    server[created.id] = created
                    json(AppJson.encodeToString(Group.serializer(), created), HttpStatusCode.Created)
                }

                parts.size == 2 && request.method == HttpMethod.Get -> server[parts[1]]
                    ?.let { json(AppJson.encodeToString(Group.serializer(), it)) }
                    ?: json("""{"code":"not_found","message":"Gone"}""", HttpStatusCode.NotFound)

                parts.size == 2 && request.method == HttpMethod.Delete -> {
                    server.remove(parts[1])
                    respond("", HttpStatusCode.NoContent)
                }

                parts.size == 3 && request.method == HttpMethod.Post -> {
                    val body = AppJson.decodeFromString(
                        AddMemberRequest.serializer(),
                        (request.body as TextContent).text,
                    )
                    val updated = server.getValue(parts[1]).let {
                        it.copy(members = it.members + Member("m2", null, body.name!!, joinedAt = now))
                    }
                    server[updated.id] = updated
                    json(AppJson.encodeToString(Group.serializer(), updated), HttpStatusCode.Created)
                }

                else -> error("Unexpected ${request.method.value} $path")
            }
        }
        return GroupRepository(GroupApi(createHttpClient(engine, AppConfig("https://api.test", false))), database)
    }

    @Test
    fun refreshFillsTheCacheNewestFirst() = runTest {
        server["a"] = group("a", "Old flat", updatedAt = now)
        server["b"] = group("b", "Goa trip", updatedAt = now + kotlin.time.Duration.parse("1h"))
        val repo = repository()

        assertEquals(emptyList(), repo.observeGroups().first())
        repo.refresh()
        assertEquals(listOf("Goa trip", "Old flat"), repo.observeGroups().first().map { it.name })
    }

    @Test
    fun refreshDropsGroupsThatAreGoneOnTheServer() = runTest {
        server["a"] = group("a", "Flat")
        server["b"] = group("b", "Trip")
        val repo = repository()
        repo.refresh()

        server.remove("b")
        repo.refresh()
        assertEquals(listOf("a"), repo.observeGroups().first().map { it.id })
    }

    @Test
    fun offlineRefreshKeepsTheCache() = runTest {
        server["a"] = group("a", "Flat")
        val repo = repository()
        repo.refresh()

        offline = true
        assertEquals(AppResult.Failure(AppError.Network), repo.refresh())
        assertEquals(listOf("Flat"), repo.observeGroups().first().map { it.name })
    }

    @Test
    fun createValidatesThenCachesTheServerCopy() = runTest {
        val repo = repository()
        assertIs<AppError.Validation>((repo.create(" ", GroupType.HOME, "INR") as AppResult.Failure).error)
        assertTrue(server.isEmpty())

        val created = (repo.create("  Flat  4B ", GroupType.HOME, "INR") as AppResult.Success).value
        assertEquals("Flat 4B", created.name)
        assertEquals(created, repo.observeGroup(created.id).first())
    }

    @Test
    fun memberChangesUpdateTheCachedGroup() = runTest {
        server["a"] = group("a", "Flat")
        val repo = repository()
        repo.refresh()

        repo.addMember("a", name = "Priya", email = null)
        assertEquals(listOf("Asha", "Priya"), repo.observeGroup("a").first()!!.members.map { it.name })
    }

    @Test
    fun deletingOrLosingAccessRemovesTheLocalCopy() = runTest {
        server["a"] = group("a", "Flat")
        server["b"] = group("b", "Trip")
        val repo = repository()
        repo.refresh()

        repo.delete("a")
        assertNull(repo.observeGroup("a").first())

        server.remove("b") // e.g. someone removed us from the group
        repo.refreshGroup("b")
        assertNull(repo.observeGroup("b").first())
    }
}
