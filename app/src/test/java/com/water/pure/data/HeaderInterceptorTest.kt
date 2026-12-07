package com.water.pure.data

import okhttp3.Call
import okhttp3.Connection
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit

class HeaderInterceptorTest {
    private val interceptor = HeaderInterceptor()

    @Test fun loginRoutesUseLoginChannelAndBusinessRoutesUseApiChannel() {
        val smsReq = runIntercept(
            Request.Builder()
                .url("${ApiConfig.BASE_URL}common/sms/sendCode")
                .post(FormBody.Builder().add("phone", "13800138000").build())
                .build(),
        )
        assertEquals(ApiConfig.LOGIN_CHANNEL, smsReq.header("channel"))

        val regReq = runIntercept(
            Request.Builder()
                .url("${ApiConfig.BASE_URL}user/reg")
                .post(FormBody.Builder().add("phone", "13800138000").build())
                .build(),
        )
        assertEquals(ApiConfig.LOGIN_CHANNEL, regReq.header("channel"))

        val apiReq = runIntercept(
            Request.Builder()
                .url("${ApiConfig.BASE_URL}goods/water/unlock")
                .post(FormBody.Builder().add("skuId", "1").add("token", "t1").build())
                .build(),
        )
        assertEquals(ApiConfig.API_CHANNEL, apiReq.header("channel"))
    }

    @Test fun tokenFieldIsMirroredIntoHeadersAndAcceptEncodingIsNotForced() {
        val captured = runIntercept(
            Request.Builder()
                .url("${ApiConfig.BASE_URL}user/balance")
                .post(FormBody.Builder().add("token", "secret-token").build())
                .build(),
        )
        assertEquals("secret-token", captured.header("token"))
        assertEquals("secret-token", captured.header("Authorization"))
        assertEquals(ApiConfig.VERSION, captured.header("Version"))
        assertEquals(ApiConfig.USER_AGENT, captured.header("User-Agent"))
        assertNotNull(captured.header("timestamp"))
        assertNull("不能手动设置 Accept-Encoding，以免跳过 OkHttp 自动解压", captured.header("Accept-Encoding"))
    }

    @Test fun plusSignIsPercentEncodedWhileSpacesStayPercent20() {
        val captured = runIntercept(
            Request.Builder()
                .url("${ApiConfig.BASE_URL}goods/scan/v2")
                .post(
                    FormBody.Builder()
                        .add("NQT", "abc+def ghi")
                        .add("token", "tok+1")
                        .build(),
                )
                .build(),
        )
        val buffer = Buffer()
        captured.body!!.writeTo(buffer)
        assertEquals("NQT=abc%2Bdef%20ghi&token=tok%2B1", buffer.readUtf8())
        assertEquals("tok+1", captured.header("token"))
    }

    private fun runIntercept(request: Request): Request {
        var proceeded: Request? = null
        val chain = object : Interceptor.Chain {
            override fun request(): Request = request
            override fun proceed(request: Request): Response {
                proceeded = request
                return Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody(null))
                    .build()
            }
            override fun connection(): Connection? = null
            override fun call(): Call = error("unused")
            override fun connectTimeoutMillis(): Int = 15_000
            override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
            override fun readTimeoutMillis(): Int = 20_000
            override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
            override fun writeTimeoutMillis(): Int = 20_000
            override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        }
        interceptor.intercept(chain)
        return checkNotNull(proceeded)
    }
}
