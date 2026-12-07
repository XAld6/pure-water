package com.water.pure.data

import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.net.URLEncoder

/**
 * 统一注入服务端要求的协议头，并修正表单编码。
 *
 * 安全说明（对比原项目）：
 * - 刻意不打印任何请求日志。原 qiekj-android 使用 HttpLoggingInterceptor(BASIC)，
 *   wash 的 SigningInterceptor 更是把完整请求（含 Authorization/token/sign）写进 logcat。
 *   本实现彻底移除日志输出，杜绝凭证泄漏。
 *
 * ───────────────────────── 表单编码修正 ─────────────────────────
 * OkHttp 的 FormBody 不会把 `+` 编码成 `%2B`（它保留 `+` 原样输出），
 * 而服务端按 `application/x-www-form-urlencoded` 解码时会把 `+` 当成空格。
 * 于是任何含 `+` 的参数（例如带加号的设备编号、订单号）都会在服务端变成另一个值。
 *
 * iOS 端已经做过同样修正，Android 端此前遗漏。这里只在「确实含有 +」时重写请求体，
 * 其余请求保持原样，尽量降低对未验证协议的影响。
 * ────────────────────────────────────────────────────────────────
 */
class HeaderInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val path = original.url.encodedPath

        // 登录相关接口走 LOGIN_CHANNEL，其余走 API_CHANNEL，混用会被服务端拒绝
        val isLoginApi = path.startsWith("/common/") || path.startsWith("/user/reg")

        val builder = original.newBuilder()
            .header("Version", ApiConfig.VERSION)
            .header("channel", if (isLoginApi) ApiConfig.LOGIN_CHANNEL else ApiConfig.API_CHANNEL)
            .header("phoneBrand", ApiConfig.PHONE_BRAND)
            .header("User-Agent", ApiConfig.USER_AGENT)
            .header("Content-Type", ApiConfig.CONTENT_TYPE)
            .header("timestamp", System.currentTimeMillis().toString())
            // Host 与 Connection 头：与原项目保持一致，服务端可能校验
            .header("Host", "userapi.qiekj.com")
            .header("Connection", "Keep-Alive")

        // 【关键】不要手动设置 Accept-Encoding。
        // 一旦手动设置，OkHttp 会跳过自动解压，服务端返回的 gzip 响应体
        // 会以压缩字节形式交给 Gson，导致解析失败（这是「获取不到验证码」的主因）。
        // 保持不设置，OkHttp 会自动协商 gzip 并透明解压。

        val form = original.body as? FormBody
        if (form != null) {
            val tokenIndex = (0 until form.size).firstOrNull { form.name(it) == "token" }
            if (tokenIndex != null) {
                val token = form.value(tokenIndex)
                builder.header("token", token)
                builder.header("Authorization", token)
            }

            if ((0 until form.size).any { form.name(it).contains('+') || form.value(it).contains('+') }) {
                val encoded = (0 until form.size).joinToString("&") { index ->
                    val name = encodeFormComponent(form.name(index))
                    val value = encodeFormComponent(form.value(index))
                    "$name=$value"
                }
                builder.method(original.method, encoded.toRequestBody(FORM_MEDIA_TYPE))
            }
        }

        return chain.proceed(builder.build())
    }

    internal companion object {
        val FORM_MEDIA_TYPE = "application/x-www-form-urlencoded;charset=UTF-8".toMediaType()

        /** 与 OkHttp 保持空格用 %20，同时将 + 编码为 %2B，避免服务端把 + 解成空格 */
        fun encodeFormComponent(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
