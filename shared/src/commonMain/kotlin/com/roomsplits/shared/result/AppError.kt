package com.roomsplits.shared.result

/** Every failure the UI can show; [message] is safe to display to the user. */
sealed class AppError(open val message: String) {
    data object Network : AppError("You're offline or the server can't be reached. Try again in a moment.")
    data class Unauthorized(override val message: String = "Your session has expired. Please log in again.") :
        AppError(message)
    data class TooManyRequests(override val message: String = "Too many attempts. Wait a minute and try again.") :
        AppError(message)
    data class Forbidden(override val message: String = "You don't have access to this.") : AppError(message)
    data class NotFound(override val message: String = "We couldn't find that. It may have been deleted.") :
        AppError(message)
    data class Conflict(override val message: String) : AppError(message)

    /** Input was rejected; [fields] maps field names to their problems. */
    data class Validation(override val message: String, val fields: Map<String, String> = emptyMap()) :
        AppError(message)

    data class Server(override val message: String = "Something went wrong on our side. Please try again.") :
        AppError(message)

    data class Unexpected(override val message: String = "Something unexpected happened. Please try again.") :
        AppError(message)
}
