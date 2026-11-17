package com.blazify.video.core.account

import com.russhwolf.settings.MapSettings
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Several accounts kept on one device, one in use at a time. All cookies and names here are made up. */
class AccountListTest {

    private val first = "SAPISID=first111; SID=a"
    private val second = "SAPISID=second222; SID=b"
    private val third = "SAPISID=third333; SID=c"

    private fun store(settings: MapSettings = MapSettings()): AccountStore {
        var next = 0
        return AccountStore(settings) { "id${++next}" }
    }

    @Test
    fun anAccountSignedInByAnOlderVersionStaysSignedIn() {
        val settings = MapSettings()
        settings.putString("account", """{"cookies":"$first","name":"Test Person","handle":"@testperson","picture":"https://img.example/me"}""")
        val store = store(settings)
        val list = store.all
        assertEquals(1, list.accounts.size)
        assertEquals("id1", list.active)
        assertEquals(first, store.current?.cookies)
        assertEquals("Test Person", store.current?.name, "what was known about it comes along")
        assertNull(settings.getStringOrNull("account"), "the old copy goes once the list holds it")
        assertEquals("id1", store(settings).all.active, "and the list is kept for the next start")
    }

    @Test
    fun anOlderVersionsUnreadableOrEmptySignInIsDropped() {
        val settings = MapSettings()
        settings.putString("account", """{"cookies":"PREF=1"}""")
        val store = store(settings)
        assertNull(store.current)
        assertTrue(store.all.accounts.isEmpty())
        assertNull(settings.getStringOrNull("account"))
    }

    @Test
    fun addingAnotherAccountUsesItAndKeepsTheFirst() {
        val store = store()
        assertTrue(store.signIn(first))
        assertTrue(store.signIn(second))
        assertEquals(listOf("id1", "id2"), store.all.accounts.map { it.id })
        assertEquals(second, store.current?.cookies)
    }

    @Test
    fun signingInAgainWithTheSameSessionIsNotListedTwice() {
        val store = store()
        store.signIn(first)
        store.signIn(second)
        assertTrue(store.signIn("$first; NEW=1"))
        assertEquals(2, store.all.accounts.size)
        assertEquals("id1", store.all.active)
        assertEquals("$first; NEW=1", store.current?.cookies, "the fresher cookies are kept")
    }

    @Test
    fun switchingChangesTheAccountInUseAndTellsWatchers() {
        val store = store()
        store.signIn(first)
        store.signIn(second)
        val seen = mutableListOf<String?>()
        val watching = store.watch { seen += it?.id }
        assertTrue(store.switchTo("id1"))
        assertEquals(first, store.current?.cookies)
        assertFalse(store.switchTo("missing"))
        assertEquals("id1", store.current?.id)
        store.describe("id2", AccountInfo("Other", "@other", null))
        watching.close()
        assertEquals<List<String?>>(listOf("id2", "id1"), seen, "describing an account not in use changes nothing in use")
    }

    @Test
    fun describingTheSameAccountTwiceKeepsOneEntryInTheOlderPlace() {
        val store = store()
        store.signIn(first)
        store.describe("id1", AccountInfo("Test Person", "@testperson", null, "UCaaaaaaaaaaaaaaaaaaaaaa"))
        store.signIn(third)
        store.signIn(second)
        // The first account again, in a new sign-in with new cookies.
        store.describe("id3", AccountInfo("Test Person", "@testperson", "https://img.example/me", "UCaaaaaaaaaaaaaaaaaaaaaa"))
        val list = store.all
        assertEquals(listOf("id3", "id2"), list.accounts.map { it.id })
        assertEquals(second, list.accounts.first().cookies)
        assertEquals("id3", list.active)
        assertEquals("https://img.example/me", store.current?.picture)
    }

    @Test
    fun sameAccountGoesByChannelThenHandle() {
        fun account(channel: String?, handle: String?) = Account("SAPISID=x", handle = handle, channelId = channel)
        assertTrue(sameAccount(account("UC1", "@a"), account("UC1", "@b")))
        assertFalse(sameAccount(account("UC1", "@a"), account("UC2", "@a")), "two channels are two accounts even with one handle")
        assertTrue(sameAccount(account(null, "@a"), account("UC2", "@a")))
        assertFalse(sameAccount(account(null, null), account(null, null)), "nothing known, nothing joined")
    }

    @Test
    fun removingTheAccountInUseSignsOutAndKeepsTheOthers() {
        val settings = MapSettings()
        val store = store(settings)
        store.signIn(first)
        store.signIn(second)
        store.remove("id2")
        assertNull(store.current)
        assertEquals(listOf("id1"), store.all.accounts.map { it.id })
        assertTrue(store.switchTo("id1"))
        store.remove("missing")
        assertEquals("id1", store.current?.id, "an id not kept changes nothing")
        store.signIn(second)
        store.remove("id1")
        assertEquals(second, store.current?.cookies, "an account not in use goes without signing out")
        store.signOut()
        assertNull(store.current)
        assertTrue(store(settings).all.accounts.isEmpty())
    }

    @Test
    fun signingOutKeepsTheOtherAccountsToSwitchTo() {
        val store = store()
        store.signIn(first)
        store.signIn(second)
        store.signOut()
        assertNull(store.current)
        assertNull(store.account.value)
        assertEquals(listOf("id1"), store.all.accounts.map { it.id })
    }

    @Test
    fun readsTheAccountsOwnChannelFromTheMenu() {
        val answer = """
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{
          "header":{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Test Person"},"channelHandle":{"simpleText":"@testperson"}}},
          "sections":[{"multiPageMenuSectionRenderer":{"items":[
            {"compactLinkRenderer":{"title":{"runs":[{"text":"Purchases"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"SPpurchases"}}}},
            {"compactLinkRenderer":{"title":{"runs":[{"text":"Your channel"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"UCbbbbbbbbbbbbbbbbbbbbbb"}}}}
          ]}}]
        }}}}]}
        """
        assertEquals("UCbbbbbbbbbbbbbbbbbbbbbb", readAccountInfo(Json.parseToJsonElement(answer))?.channelId)
    }
}
