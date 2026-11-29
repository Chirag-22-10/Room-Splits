package com.roomsplits.server.users

import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.db.UsersTable
import com.roomsplits.server.db.fromDb
import com.roomsplits.server.db.toDb
import com.roomsplits.shared.model.User
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.uuid.Uuid

data class UserRecord(val user: User, val passwordHash: String)

class UserRepository(private val db: AppDatabase, private val clock: Clock) {
    /** Returns null when the email is already registered. */
    suspend fun create(name: String, email: String, passwordHash: String, currency: String): User? = db.query {
        val taken = UsersTable.selectAll().where { UsersTable.email eq email }.any()
        if (taken) return@query null
        val now = clock.now()
        val id = Uuid.random()
        UsersTable.insert {
            it[UsersTable.id] = id
            it[UsersTable.email] = email
            it[UsersTable.name] = name
            it[UsersTable.passwordHash] = passwordHash
            it[defaultCurrency] = currency
            it[createdAt] = now.toDb()
            it[updatedAt] = now.toDb()
        }
        User(id.toString(), name, email, currency, now)
    }

    /** Changes only the non-null fields; returns null if the user no longer exists. */
    suspend fun update(id: Uuid, name: String?, currency: String?): User? = db.query {
        UsersTable.update({ UsersTable.id eq id }) {
            name?.let { value -> it[UsersTable.name] = value }
            currency?.let { value -> it[defaultCurrency] = value }
            it[updatedAt] = clock.now().toDb()
        }
        UsersTable.selectAll().where { UsersTable.id eq id }.singleOrNull()?.toRecord()?.user
    }

    suspend fun findByEmail(email: String): UserRecord? = db.query {
        UsersTable.selectAll().where { UsersTable.email eq email }.singleOrNull()?.toRecord()
    }

    suspend fun findById(id: Uuid): UserRecord? = db.query {
        UsersTable.selectAll().where { UsersTable.id eq id }.singleOrNull()?.toRecord()
    }

    private fun ResultRow.toRecord() = UserRecord(
        user = User(
            id = this[UsersTable.id].toString(),
            name = this[UsersTable.name],
            email = this[UsersTable.email],
            defaultCurrency = this[UsersTable.defaultCurrency],
            createdAt = this[UsersTable.createdAt].fromDb(),
        ),
        passwordHash = this[UsersTable.passwordHash],
    )
}
