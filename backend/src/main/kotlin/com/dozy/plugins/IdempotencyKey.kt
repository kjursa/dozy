package com.dozy.plugins

import com.dozy.domain.id.IdempotencyKey
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.BadRequestException

internal fun ApplicationCall.idempotencyKey(): IdempotencyKey? {
    val values = request.headers.getAll("Idempotency-Key")
    if (values == null) return null
    return IdempotencyKey.parse(values.singleOrNull())
        ?: throw BadRequestException("Invalid Idempotency-Key")
}

internal fun ApplicationCall.requireIdempotencyKey(): IdempotencyKey =
    idempotencyKey() ?: throw BadRequestException("Missing Idempotency-Key")
