package org.wepo2021.office.core.net

/**
 * 统一错误类型。UI 只认 kind，文案在展示层按中英文映射，避免把服务端原文直接丢给用户。
 */
enum class ApiErrorKind {
    /** 401：清会话回登录 */
    Unauthorized,
    /** 403：无权限 */
    Forbidden,
    NotFound,
    /** 409 + REVISION_CONFLICT：刷新后再让用户确认 */
    RevisionConflict,
    /** 其他 409（重复申请、上传偏移等） */
    Conflict,
    /** 412：条款未同意 */
    TermsRequired,
    /** 413：内容过大 */
    TooLarge,
    /** 426：强制升级 */
    UpgradeRequired,
    /** 429：限流 */
    RateLimited,
    /** 507：空间不足 */
    QuotaExceeded,
    /** 400/422：参数或业务校验 */
    Validation,
    /** 500/502/503/504：服务端异常 */
    Server,
    /** 网络不可用 / DNS 失败 */
    Network,
    /** 读超时 */
    Timeout,
    Unknown,
}

data class ApiError(
    val kind: ApiErrorKind,
    val httpStatus: Int = 0,
    val code: String? = null,
    val serverMessage: String? = null,
    val retryAfterSeconds: Int? = null,
) {
    /** 是否值得让用户点「重试」。 */
    val retryable: Boolean
        get() = kind in setOf(
            ApiErrorKind.Network,
            ApiErrorKind.Timeout,
            ApiErrorKind.Server,
            ApiErrorKind.RateLimited,
            ApiErrorKind.Conflict,
            ApiErrorKind.RevisionConflict,
        )
}

class ApiException(val error: ApiError) : Exception(error.serverMessage ?: error.kind.name)

object ApiErrors {
    val network = ApiError(ApiErrorKind.Network)
    val timeout = ApiError(ApiErrorKind.Timeout)
    val unknown = ApiError(ApiErrorKind.Unknown)

    /**
     * 纯函数：HTTP 状态码 + 业务 code + 服务端 message → 统一错误。
     * OA 直接返回 {error, code?}；GA 返回 {code, success, message}，这里两者都吃。
     */
    fun map(
        httpStatus: Int,
        code: String? = null,
        message: String? = null,
        retryAfterSeconds: Int? = null,
    ): ApiError {
        val normalizedCode = code?.uppercase()
        val kind = when {
            httpStatus == 401 -> ApiErrorKind.Unauthorized
            normalizedCode == "REVISION_CONFLICT" -> ApiErrorKind.RevisionConflict
            httpStatus == 403 -> ApiErrorKind.Forbidden
            httpStatus == 404 -> ApiErrorKind.NotFound
            httpStatus == 409 -> ApiErrorKind.Conflict
            httpStatus == 410 -> ApiErrorKind.NotFound
            httpStatus == 412 -> ApiErrorKind.TermsRequired
            httpStatus == 413 -> ApiErrorKind.TooLarge
            httpStatus == 415 -> ApiErrorKind.Validation
            httpStatus == 422 -> ApiErrorKind.Validation
            httpStatus == 426 -> ApiErrorKind.UpgradeRequired
            httpStatus == 429 -> ApiErrorKind.RateLimited
            httpStatus == 507 -> ApiErrorKind.QuotaExceeded
            httpStatus == 400 -> ApiErrorKind.Validation
            httpStatus in 500..599 -> ApiErrorKind.Server
            httpStatus == 0 -> ApiErrorKind.Network
            else -> ApiErrorKind.Unknown
        }
        return ApiError(
            kind = kind,
            httpStatus = httpStatus,
            code = normalizedCode,
            serverMessage = message,
            retryAfterSeconds = retryAfterSeconds,
        )
    }
}
