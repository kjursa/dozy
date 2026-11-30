package com.dozy.features.auth.api.v1

import com.dozy.api.contracts.v1.auth.AnonymousSessionResponseV1
import com.dozy.api.contracts.v1.auth.AuthError
import com.dozy.api.contracts.v1.auth.EmailCodeRequestResponseV1
import com.dozy.api.contracts.v1.auth.EmailCodeVerificationResponseV1
import com.dozy.api.contracts.v1.auth.LogoutResponseV1
import com.dozy.api.contracts.v1.auth.TokenRefreshResponseV1
import com.dozy.plugins.accepted
import com.dozy.plugins.created
import com.dozy.plugins.noContent
import com.dozy.plugins.ok
import com.dozy.plugins.tooManyRequests
import com.dozy.plugins.unauthorized
import com.dozy.plugins.unprocessableEntity
import io.ktor.server.application.ApplicationCall

internal suspend fun ApplicationCall.respond(response: AnonymousSessionResponseV1) {
    when (response) {
        is AnonymousSessionResponseV1.Created -> created(response.body)
    }
}

internal suspend fun ApplicationCall.respond(response: EmailCodeRequestResponseV1) {
    when (response) {
        is EmailCodeRequestResponseV1.Accepted -> accepted(response.body)
        EmailCodeRequestResponseV1.InvalidEmail -> unprocessableEntity(AuthError.InvalidEmail)
        EmailCodeRequestResponseV1.RateLimited -> tooManyRequests(AuthError.RateLimited)
    }
}

internal suspend fun ApplicationCall.respond(response: EmailCodeVerificationResponseV1) {
    when (response) {
        is EmailCodeVerificationResponseV1.Verified -> ok(response.body)
        EmailCodeVerificationResponseV1.SessionExpired -> unauthorized(AuthError.SessionExpired)
        EmailCodeVerificationResponseV1.InvalidCode -> unauthorized(AuthError.InvalidCode)
        EmailCodeVerificationResponseV1.TooManyAttempts -> tooManyRequests(AuthError.TooManyAttempts)
    }
}

internal suspend fun ApplicationCall.respond(response: TokenRefreshResponseV1) {
    when (response) {
        is TokenRefreshResponseV1.Refreshed -> ok(response.body)
        TokenRefreshResponseV1.InvalidRefreshToken -> unauthorized(AuthError.InvalidRefreshToken)
    }
}

internal suspend fun ApplicationCall.respond(response: LogoutResponseV1) {
    when (response) {
        LogoutResponseV1.LoggedOut -> noContent()
    }
}
