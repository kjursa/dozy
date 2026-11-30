package com.dozy.api.client.auth.v1

import com.dozy.api.contracts.v1.auth.AnonymousOwnerResponse
import com.dozy.api.contracts.v1.auth.AnonymousSessionResponseV1
import com.dozy.api.contracts.v1.auth.AuthError
import com.dozy.api.contracts.v1.auth.AuthTokensResponse
import com.dozy.api.contracts.v1.auth.EmailCodeRequestResponseV1
import com.dozy.api.contracts.v1.auth.EmailCodeVerificationResponseV1
import com.dozy.api.contracts.v1.auth.LogoutResponseV1
import com.dozy.api.contracts.v1.auth.RefreshTokensResponse
import com.dozy.api.contracts.v1.auth.RequestEmailCodeResponse
import com.dozy.api.contracts.v1.auth.TokenRefreshResponseV1
import com.dozy.api.client.TechnicalError as ClientTechnicalError

interface AuthClient {
    suspend fun anonymous(): AnonymousResult

    suspend fun requestEmailCode(email: String): RequestEmailCodeResult

    suspend fun verifyEmailCode(
        sessionId: String,
        code: String,
    ): VerifyEmailCodeResult

    suspend fun refresh(
        ownerId: String,
        refreshToken: String,
    ): RefreshResult

    suspend fun logout(): LogoutResult
}

sealed interface AnonymousResult {
    val responseV1: AnonymousSessionResponseV1?
        get() =
            when (this) {
                is Success -> AnonymousSessionResponseV1.Created(AnonymousOwnerResponse(ownerId, accessToken, refreshToken))
                is ApiError -> null
                is TechnicalError -> null
            }

    data class Success(
        val ownerId: String,
        val accessToken: String,
        val refreshToken: String,
    ) : AnonymousResult

    data class ApiError(
        val error: AuthError,
    ) : AnonymousResult

    data class TechnicalError(
        val error: ClientTechnicalError,
    ) : AnonymousResult
}

sealed interface RequestEmailCodeResult {
    val responseV1: EmailCodeRequestResponseV1?
        get() =
            when (this) {
                is Success -> EmailCodeRequestResponseV1.Accepted(RequestEmailCodeResponse(sessionId))
                is ApiError ->
                    when (error) {
                        AuthError.InvalidEmail -> EmailCodeRequestResponseV1.InvalidEmail
                        AuthError.RateLimited -> EmailCodeRequestResponseV1.RateLimited
                        AuthError.InvalidCode,
                        AuthError.SessionExpired,
                        AuthError.TooManyAttempts,
                        AuthError.InvalidAccessToken,
                        AuthError.InvalidRefreshToken,
                        is AuthError.Unknown,
                        -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val sessionId: String,
    ) : RequestEmailCodeResult

    data class ApiError(
        val error: AuthError,
    ) : RequestEmailCodeResult

    data class TechnicalError(
        val error: ClientTechnicalError,
    ) : RequestEmailCodeResult
}

sealed interface VerifyEmailCodeResult {
    val responseV1: EmailCodeVerificationResponseV1?
        get() =
            when (this) {
                is Success -> EmailCodeVerificationResponseV1.Verified(AuthTokensResponse(ownerId, accessToken, refreshToken))
                is ApiError ->
                    when (error) {
                        AuthError.SessionExpired -> EmailCodeVerificationResponseV1.SessionExpired
                        AuthError.InvalidCode -> EmailCodeVerificationResponseV1.InvalidCode
                        AuthError.TooManyAttempts -> EmailCodeVerificationResponseV1.TooManyAttempts
                        AuthError.InvalidEmail,
                        AuthError.RateLimited,
                        AuthError.InvalidAccessToken,
                        AuthError.InvalidRefreshToken,
                        is AuthError.Unknown,
                        -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val ownerId: String,
        val accessToken: String,
        val refreshToken: String,
    ) : VerifyEmailCodeResult

    data class ApiError(
        val error: AuthError,
    ) : VerifyEmailCodeResult

    data class TechnicalError(
        val error: ClientTechnicalError,
    ) : VerifyEmailCodeResult
}

sealed interface RefreshResult {
    val responseV1: TokenRefreshResponseV1?
        get() =
            when (this) {
                is Success -> TokenRefreshResponseV1.Refreshed(RefreshTokensResponse(accessToken, refreshToken))
                is ApiError ->
                    when (error) {
                        AuthError.InvalidRefreshToken -> TokenRefreshResponseV1.InvalidRefreshToken
                        AuthError.InvalidEmail,
                        AuthError.InvalidCode,
                        AuthError.SessionExpired,
                        AuthError.TooManyAttempts,
                        AuthError.RateLimited,
                        AuthError.InvalidAccessToken,
                        is AuthError.Unknown,
                        -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val accessToken: String,
        val refreshToken: String,
    ) : RefreshResult

    data class ApiError(
        val error: AuthError,
    ) : RefreshResult

    data class TechnicalError(
        val error: ClientTechnicalError,
    ) : RefreshResult
}

sealed interface LogoutResult {
    val responseV1: LogoutResponseV1?
        get() =
            when (this) {
                Success -> LogoutResponseV1.LoggedOut
                is ApiError -> null
                is TechnicalError -> null
            }

    data object Success : LogoutResult

    data class ApiError(
        val error: AuthError,
    ) : LogoutResult

    data class TechnicalError(
        val error: ClientTechnicalError,
    ) : LogoutResult
}
