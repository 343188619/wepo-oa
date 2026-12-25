package org.wepo2021.office.core.net

/** 轻量结果类型：成功带值，失败带统一错误。 */
sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Err(val error: ApiError) : ApiResult<Nothing>
}

inline fun <T> runApi(block: () -> T): ApiResult<T> = try {
    ApiResult.Ok(block())
} catch (e: ApiException) {
    ApiResult.Err(e.error)
} catch (e: Exception) {
    ApiResult.Err(ApiErrors.unknown)
}

suspend fun <T> runApiSuspend(block: suspend () -> T): ApiResult<T> = try {
    ApiResult.Ok(block())
} catch (e: ApiException) {
    ApiResult.Err(e.error)
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Exception) {
    ApiResult.Err(ApiErrors.unknown)
}
