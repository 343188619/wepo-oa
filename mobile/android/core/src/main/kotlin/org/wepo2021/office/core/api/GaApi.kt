package org.wepo2021.office.core.api

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.net.WeHttp

/**
 * GA（全球加速）后端：与 OA 是两套 Token，这里只放本期要用的版本检查与加速账号接口。
 */
class GaApi(private val http: WeHttp) {

    /** /api/app/version 是扁平对象，不需要登录。 */
    suspend fun appVersion(): JsonElement =
        http.publicJson("${http.gaBaseUrl.trimEnd('/')}/api/app/version?platform=android")

    suspend fun terms(accelToken: String): JsonElement =
        http.ga("GET", "/api/terms", accelToken)

    suspend fun acceptTerms(accelToken: String): JsonElement =
        http.ga("POST", "/api/terms", accelToken, body = buildJsonObject { put("accepted", true) })

    suspend fun me(accelToken: String): JsonElement =
        http.ga("GET", "/api/me", accelToken)

    suspend fun accelState(accelToken: String): JsonElement =
        http.ga("GET", "/api/accel/state", accelToken)

    suspend fun notice(accelToken: String): JsonElement =
        http.ga("GET", "/api/notice", accelToken)

    /** /api/sub/{token} 返回 text/plain 的 YAML，不是 JSON。 */
    suspend fun subscriptionYaml(accelToken: String): String =
        http.publicText("${http.gaBaseUrl.trimEnd('/')}/api/sub/$accelToken", accelToken)
}
