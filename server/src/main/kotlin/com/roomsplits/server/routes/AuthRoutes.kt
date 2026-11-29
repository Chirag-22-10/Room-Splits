package com.roomsplits.server.routes

import com.roomsplits.server.auth.AuthService
import com.roomsplits.server.plugins.AUTH_JWT
import com.roomsplits.server.plugins.AuthRateLimit
import com.roomsplits.server.plugins.UnauthorizedException
import com.roomsplits.server.plugins.ValidationException
import com.roomsplits.server.plugins.userId
import com.roomsplits.server.users.UserRepository
import com.roomsplits.shared.api.LoginRequest
import com.roomsplits.shared.api.RefreshRequest
import com.roomsplits.shared.api.SignupRequest
import com.roomsplits.shared.api.UpdateProfileRequest
import com.roomsplits.shared.validation.AuthValidation
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route

fun Route.authRoutes(auth: AuthService) {
    rateLimit(AuthRateLimit) {
        route("/auth") {
            post("/signup") { call.respond(HttpStatusCode.Created, auth.signup(call.receive<SignupRequest>())) }
            post("/login") { call.respond(auth.login(call.receive<LoginRequest>())) }
            post("/refresh") { call.respond(auth.refresh(call.receive<RefreshRequest>())) }
            post("/logout") {
                auth.logout(call.receive<RefreshRequest>())
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

fun Route.meRoutes(users: UserRepository) {
    authenticate(AUTH_JWT) {
        get("/me") {
            val user = users.findById(call.userId())?.user ?: throw UnauthorizedException()
            call.respond(user)
        }
        patch("/me") {
            val request = call.receive<UpdateProfileRequest>()
            val errors = AuthValidation.profileErrors(request.name, request.defaultCurrency)
            if (errors.isNotEmpty()) throw ValidationException("Please fix the highlighted fields.", errors)
            val user = users.update(
                id = call.userId(),
                name = request.name?.let(AuthValidation::normalizeName),
                currency = request.defaultCurrency?.uppercase(),
            ) ?: throw UnauthorizedException()
            call.respond(user)
        }
    }
}
