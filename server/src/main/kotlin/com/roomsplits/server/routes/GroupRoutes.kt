package com.roomsplits.server.routes

import com.roomsplits.server.groups.FriendService
import com.roomsplits.server.groups.GroupService
import com.roomsplits.server.groups.InviteService
import com.roomsplits.server.plugins.AUTH_JWT
import com.roomsplits.server.plugins.ResourceNotFoundException
import com.roomsplits.server.plugins.userId
import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.UpdateGroupRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlin.uuid.Uuid

fun Route.groupRoutes(groups: GroupService, invites: InviteService, friends: FriendService) {
    authenticate(AUTH_JWT) {
        route("/groups") {
            get { call.respond(groups.list(call.userId())) }
            post {
                call.respond(HttpStatusCode.Created, groups.create(call.userId(), call.receive<CreateGroupRequest>()))
            }

            route("/{groupId}") {
                get { call.respond(groups.get(call.userId(), call.pathId("groupId"))) }
                patch {
                    call.respond(
                        groups.update(call.userId(), call.pathId("groupId"), call.receive<UpdateGroupRequest>()),
                    )
                }
                delete {
                    groups.delete(call.userId(), call.pathId("groupId"))
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/leave") {
                    groups.leave(call.userId(), call.pathId("groupId"))
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/invites") {
                    call.respond(HttpStatusCode.Created, invites.createInvite(call.userId(), call.pathId("groupId")))
                }
                route("/members") {
                    post {
                        val group = groups.addMember(
                            call.userId(),
                            call.pathId("groupId"),
                            call.receive<AddMemberRequest>(),
                        )
                        call.respond(HttpStatusCode.Created, group)
                    }
                    delete("/{memberId}") {
                        call.respond(
                            groups.removeMember(call.userId(), call.pathId("groupId"), call.pathId("memberId")),
                        )
                    }
                }
            }
        }
        post("/friends") {
            call.respond(HttpStatusCode.Created, friends.addFriend(call.userId(), call.receive<AddMemberRequest>()))
        }
        route("/invites/{code}") {
            get { call.respond(invites.preview(call.userId(), call.parameters["code"].orEmpty())) }
            post("/accept") { call.respond(invites.accept(call.userId(), call.parameters["code"].orEmpty())) }
        }
    }
}

/** Malformed ids are treated like unknown ones. */
fun ApplicationCall.pathId(name: String): Uuid =
    parameters[name]?.let { runCatching { Uuid.parse(it) }.getOrNull() } ?: throw ResourceNotFoundException()
