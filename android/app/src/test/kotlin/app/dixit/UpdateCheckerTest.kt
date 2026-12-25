package app.dixit

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals

class UpdateCheckerTest {
    private var remembered: String? = null

    private fun check(installed: String, answer: () -> String): String? = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body(answer().toResponseBody()).build()
        }.build()
        UpdateChecker(installed, remembered, { remembered = it }, client).apply { check() }.version.value
    }

    @Test fun `nouvelle version signalée, puis retenue sans réseau`() {
        assertEquals("1.1", check("1.0") { """{"tag_name":"v1.1"}""" })
        assertEquals("1.1", check("1.0") { throw UnknownHostException() })
        assertEquals("1.1", check("1.0") { """{"message":"API rate limit exceeded"}""" })
    }

    @Test fun `rien à signaler une fois installée`() {
        remembered = "1.1"
        assertEquals(null, check("1.1") { throw UnknownHostException() })
        assertEquals(null, check("1.1") { """{"tag_name":"v1.1"}""" })
    }
}
