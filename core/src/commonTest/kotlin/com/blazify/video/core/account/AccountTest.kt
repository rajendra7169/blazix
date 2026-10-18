package com.blazify.video.core.account

import com.blazify.video.core.net.Http
import com.blazify.video.core.service.Visitor
import com.blazify.video.core.service.WebApi
import com.russhwolf.settings.MapSettings
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountTest {

    // Made-up cookies shaped like the ones the sign-in page leaves.
    private val cookies = "PREF=f6=40; SAPISID=abc123/def; __Secure-1PAPISID=one111; __Secure-3PAPISID=three333; SID=xyz"

    @Test
    fun sha1MatchesTheStandardsExamples() {
        assertEquals("da39a3ee5e6b4b0d3255bfef95601890afd80709", sha1(ByteArray(0)).hex())
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", sha1("abc".encodeToByteArray()).hex())
        assertEquals(
            "84983e441c3bd26ebaae4aa1f95129e5e54670f1",
            sha1("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray()).hex(),
            "a message longer than one block",
        )
    }

    @Test
    fun readsCookiesByName() {
        assertEquals("abc123/def", cookie(cookies, "SAPISID"))
        assertEquals("xyz", cookie(cookies, "SID"))
        assertNull(cookie(cookies, "MISSING"))
        assertEquals("three333", sapisid("__Secure-3PAPISID=three333"), "the secure value stands in for SAPISID")
    }

    @Test
    fun signsTheWayTheServicesPageDoes() {
        val origin = "https://www.youtube.com"
        val header = authorization(cookies, origin, 1_700_000_000)!!
        val expected = sha1("1700000000 abc123/def $origin".encodeToByteArray()).hex()
        assertTrue(header.startsWith("SAPISIDHASH 1700000000_$expected "))
        assertTrue(" SAPISID1PHASH 1700000000_" in header)
        assertTrue(" SAPISID3PHASH 1700000000_" in header)
        assertNull(authorization("PREF=1", origin, 1), "no sign-in, no header")
    }

    @Test
    fun keepsTheAccountAndRefusesCookiesWithoutASignIn() {
        val settings = MapSettings()
        val store = AccountStore(settings)
        assertFalse(store.signIn("PREF=1; NID=2"))
        assertNull(store.current)
        assertTrue(store.signIn(cookies))
        store.describe("Test Person", "@testperson", "https://img.example/me")
        assertEquals("Test Person", AccountStore(settings).current?.name, "kept for the next start")
        store.signOut()
        assertNull(AccountStore(settings).current)
    }

    @Test
    fun readsWhoIsSignedIn() {
        val answer = """
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{
          "accountName":{"simpleText":"Test Person"},"channelHandle":{"simpleText":"@testperson"},
          "accountPhoto":{"thumbnails":[{"url":"https://img.example/s48","width":48,"height":48},{"url":"https://img.example/s88","width":88,"height":88}]}
        }}}}}}]}
        """
        val info = readAccountInfo(Json.parseToJsonElement(answer))!!
        assertEquals(AccountInfo("Test Person", "@testperson", "https://img.example/s88"), info)
        assertNull(readAccountInfo(Json.parseToJsonElement("{}")))
    }

    @Test
    fun signedInRequestsCarryTheSignInAndOthersDont() = runTest {
        withContext(Dispatchers.Default) {
            val sent = mutableListOf<Map<String, String?>>()
            val http = Http(MockEngine { request ->
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                if (request.url.encodedPath.endsWith("/visitor_id")) {
                    return@MockEngine respond("""{"responseContext":{"visitorData":"visitor-1"}}""", HttpStatusCode.OK, json)
                }
                sent += mapOf(
                    "cookie" to request.headers[HttpHeaders.Cookie],
                    "authorization" to request.headers[HttpHeaders.Authorization],
                )
                respond("{}", HttpStatusCode.OK, json)
            })
            var signedIn: String? = null
            val api = WebApi(http, Visitor(http), cookies = { signedIn })

            api.call("browse") {}
            signedIn = cookies
            api.call("browse") {}

            assertNull(sent[0]["cookie"])
            assertNull(sent[0]["authorization"])
            assertEquals(cookies, sent[1]["cookie"])
            assertTrue(sent[1]["authorization"]!!.startsWith("SAPISIDHASH "))
        }
    }
}
