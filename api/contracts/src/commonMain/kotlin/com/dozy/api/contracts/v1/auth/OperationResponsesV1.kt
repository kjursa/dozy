package com.dozy.api.contracts.v1.auth

/** Known outcomes of `POST /api/v1/auth/anonymous`. */
sealed interface AnonymousSessionResponseV1 {
    data class Created(
        val body: AnonymousOwnerResponse,
    ) : AnonymousSessionResponseV1
}

/** Known outcomes of `POST /api/v1/auth/email`. */
sealed interface EmailCodeRequestResponseV1 {
    data class Accepted(
        val body: RequestEmailCodeResponse,
    ) : EmailCodeRequestResponseV1

    data object InvalidEmail : EmailCodeRequestResponseV1

    data object RateLimited : EmailCodeRequestResponseV1
}

/** Known outcomes of `POST /api/v1/auth/email/code`. */
sealed interface EmailCodeVerificationResponseV1 {
    data class Verified(
        val body: AuthTokensResponse,
    ) : EmailCodeVerificationResponseV1

    data object SessionExpired : EmailCodeVerificationResponseV1

    data object InvalidCode : EmailCodeVerificationResponseV1

    data object TooManyAttempts : EmailCodeVerificationResponseV1
}

/** Known outcomes of `POST /api/v1/auth/refresh`. */
sealed interface TokenRefreshResponseV1 {
    data class Refreshed(
        val body: RefreshTokensResponse,
    ) : TokenRefreshResponseV1

    data object InvalidRefreshToken : TokenRefreshResponseV1
}

/** Known outcomes of `POST /api/v1/auth/logout`. */
sealed interface LogoutResponseV1 {
    data object LoggedOut : LogoutResponseV1
}
