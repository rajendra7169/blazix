package com.blazify.video.core.update

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateFeedsTest {

    private val sources = UpdateFeeds.sources(UpdatePlatform.Android, null)
    private val website = sources[0]
    private val github = sources[1]
    private val gitlab = sources[2]
    private val codeberg = sources[3]

    private val note = """
        {
          "versionName": "1.0.1",
          "versionCode": 10001,
          "date": "2026-12-20",
          "notes": { "en": "Faster start", "ne": "छिटो सुरु", "pt-BR": "Início mais rápido" },
          "page": "https://rajendrapandey.info.np/blazix",
          "files": [
            {
              "name": "blazix-1.0.1.apk",
              "urls": ["https://gitlab.com/a/blazix-1.0.1.apk", "http://plain.example/blazix-1.0.1.apk", "https://codeberg.org/b/blazix-1.0.1.apk"],
              "sha256": "ABCDEF",
              "size": 31457280
            }
          ],
          "somethingNew": true
        }
    """.trimIndent()

    @Test
    fun asksTheWebsiteFirstThenGithubThenTheMirrors() {
        assertEquals(listOf("website", "GitHub", "GitLab", "Codeberg"), sources.map { it.name })
        assertEquals("https://rajendrapandey.info.np/blazix/android.json", website.url)
        assertEquals("https://rajendrapandey.info.np/blazix/ios.json", UpdateFeeds.sources(UpdatePlatform.Iphone, null)[0].url)
        assertEquals("https://api.github.com/repos/${UpdateFeeds.GITHUB_REPO}/releases/latest", github.url)
        assertEquals("https://gitlab.com/api/v4/projects/hackerraja7169%2Fblazix/releases/permalink/latest", gitlab.url)
        assertEquals("https://codeberg.org/api/v1/repos/rajaindra7169/blazix/releases/latest", codeberg.url)
        // A test note stands in for the website only.
        assertEquals("http://127.0.0.1:8000/android.json", UpdateFeeds.sources(UpdatePlatform.Android, "http://127.0.0.1:8000/android.json")[0].url)
    }

    @Test
    fun readsTheWebsitesNote() {
        val release = UpdateFeeds.parse(note, website, "en", allowHttp = false)!!
        assertEquals("1.0.1", release.versionName)
        assertEquals(10001, release.versionCode)
        assertEquals("Faster start", release.notes)
        assertEquals("https://rajendrapandey.info.np/blazix", release.page)
        val file = release.files.single()
        assertEquals("blazix-1.0.1.apk", file.name)
        // Plain http is left out of a real note.
        assertEquals(listOf("https://gitlab.com/a/blazix-1.0.1.apk", "https://codeberg.org/b/blazix-1.0.1.apk"), file.urls)
        assertEquals("abcdef", file.sha256)
        assertEquals(31457280L, file.size)
        // A test on the desk may serve over plain http.
        assertEquals(3, UpdateFeeds.parse(note, website, "en", allowHttp = true)!!.files.single().urls.size)
    }

    @Test
    fun picksWhatsNewInThePersonsLanguage() {
        assertEquals("छिटो सुरु", UpdateFeeds.parse(note, website, "ne", false)!!.notes)
        assertEquals("छिटो सुरु", UpdateFeeds.parse(note, website, "ne-NP", false)!!.notes)
        assertEquals("Início mais rápido", UpdateFeeds.parse(note, website, "pt_BR", false)!!.notes)
        assertEquals("Faster start", UpdateFeeds.parse(note, website, "fr", false)!!.notes)
        assertEquals("Plain words", UpdateFeeds.parse("""{"versionName":"1.0.1","notes":"Plain words"}""", website, "ne", false)!!.notes)
    }

    @Test
    fun readsTheDesktopsOlderShapeToo() {
        val desktop = """{"version":"1.0.37","notes":"Fixes","page":"https://example.com/blazix","files":[{"name":"blazix_1.0.37_amd64.deb","urls":["https://example.com/a.deb"]}]}"""
        val release = UpdateFeeds.parse(desktop, website, "en", false)!!
        assertEquals("1.0.37", release.versionName)
        assertEquals(0, release.versionCode)
        assertEquals("blazix_1.0.37_amd64.deb", release.files.single().name)
        assertNull(release.files.single().sha256)
    }

    @Test
    fun somethingElseIsNoVersion() {
        assertNull(UpdateFeeds.parse("<html>Not found</html>", website, "en", false))
        assertNull(UpdateFeeds.parse("""{"message":"Not Found"}""", github, "en", false))
        assertNull(UpdateFeeds.parse("[]", website, "en", false))
        assertNull(UpdateFeeds.parse("""{"notes":"no version"}""", website, "en", false))
    }

    @Test
    fun readsAGithubRelease() {
        val answer = """
            {"tag_name":"v1.0.1","name":"Blazix 1.0.1","body":"What's new\n- Faster","html_url":"https://github.com/o/r/releases/tag/v1.0.1",
             "draft":false,"prerelease":false,
             "assets":[{"name":"blazix-1.0.1.apk","size":42,"browser_download_url":"https://github.com/o/r/releases/download/v1.0.1/blazix-1.0.1.apk",
                        "digest":"sha256:ABC123"}]}
        """.trimIndent()
        val release = UpdateFeeds.parse(answer, github, "en", false)!!
        assertEquals("1.0.1", release.versionName)
        assertEquals(0, release.versionCode)
        assertEquals("GitHub", release.source)
        assertEquals("What's new\n- Faster", release.notes)
        assertEquals("https://github.com/o/r/releases/tag/v1.0.1", release.page)
        assertEquals("abc123", release.files.single().sha256)
        assertEquals(42L, release.files.single().size)
        // Codeberg answers in the same shape, without the digest.
        val codebergRelease = UpdateFeeds.parse(answer.replace(Regex(",\\s*\"digest\":\"sha256:ABC123\""), ""), codeberg, "en", false)!!
        assertEquals("Codeberg", codebergRelease.source)
        assertNull(codebergRelease.files.single().sha256)
        // A test release is never offered.
        assertNull(UpdateFeeds.parse(answer.replace("\"prerelease\":false", "\"prerelease\":true"), github, "en", false))
    }

    @Test
    fun readsAGitlabRelease() {
        val answer = """
            {"tag_name":"v1.0.1","description":"Fixes","_links":{"self":"https://gitlab.com/o/r/-/releases/v1.0.1"},
             "assets":{"count":2,"sources":[{"format":"zip","url":"https://gitlab.com/o/r/-/archive/v1.0.1/r.zip"}],
                       "links":[{"name":"blazix-1.0.1.apk","url":"https://gitlab.com/api/v4/projects/1/packages/generic/blazix/1.0.1/blazix-1.0.1.apk",
                                 "direct_asset_url":"https://gitlab.com/o/r/-/releases/v1.0.1/downloads/blazix-1.0.1.apk"}]}}
        """.trimIndent()
        val release = UpdateFeeds.parse(answer, gitlab, "en", false)!!
        assertEquals("1.0.1", release.versionName)
        assertEquals("GitLab", release.source)
        assertEquals("Fixes", release.notes)
        assertEquals("https://gitlab.com/o/r/-/releases/v1.0.1", release.page)
        assertEquals(listOf("https://gitlab.com/o/r/-/releases/v1.0.1/downloads/blazix-1.0.1.apk"), release.files.single().urls)
    }

    @Test
    fun theVersionFoundIsKeptAndReadBack() {
        val release = UpdateFeeds.parse(note, website, "ne", false)!!.copy(source = "GitLab")
        assertEquals(release, UpdateFeeds.fromKept(UpdateFeeds.toWebsiteJson(release)))
        assertNull(UpdateFeeds.fromKept("not json"))
    }

    @Test
    fun theFirstPlaceThatAnswersIsUsed() = runTest {
        val asked = mutableListOf<String>()
        val githubAnswer = """{"tag_name":"v1.0.2","body":"","assets":[{"name":"b.apk","browser_download_url":"https://h/b.apk"}]}"""
        val finder = UpdateFinder { url ->
            asked += url
            when {
                url == website.url -> throw IllegalStateException("No connection to the website")
                url == github.url -> githubAnswer
                else -> error("Asked past the first answer: $url")
            }
        }
        val release = finder.latest(UpdatePlatform.Android, "en", null, allowHttp = false)!!
        assertEquals("GitHub", release.source)
        assertEquals("1.0.2", release.versionName)
        assertEquals(listOf(website.url, github.url), asked)
    }

    @Test
    fun aRefusalOrNonsenseMovesOnToTheNextPlace() = runTest {
        val asked = mutableListOf<String>()
        val finder = UpdateFinder { url ->
            asked += url
            when (url) {
                website.url -> null // a 404
                github.url -> """{"message":"API rate limit exceeded"}"""
                gitlab.url -> "<html>down</html>"
                else -> """{"tag_name":"v1.0.3","assets":[]}"""
            }
        }
        val release = finder.latest(UpdatePlatform.Android, "en", null, false)!!
        assertEquals("Codeberg", release.source)
        assertEquals(sources.map { it.url }, asked)
    }

    @Test
    fun nothingAnsweringIsNull() = runTest {
        assertNull(UpdateFinder { null }.latest(UpdatePlatform.Android, "en", null, false))
    }

    @Test
    fun aReleaseWithoutAFileForThisDeviceGivesWayToOneWithIt() = runTest {
        val finder = UpdateFinder { url ->
            when (url) {
                website.url -> """{"versionName":"1.0.4","files":[]}"""
                github.url -> """{"tag_name":"v1.0.4","assets":[{"name":"b.apk","browser_download_url":"https://h/b.apk"}]}"""
                else -> null
            }
        }
        val usable = finder.latestFrom(sources, "en", false) { release -> release.files.any { it.name.endsWith(".apk") } }!!
        assertEquals("GitHub", usable.source)
        // With none usable, the first answer still comes back, for its page.
        val any = finder.latestFrom(sources, "en", false) { false }!!
        assertEquals("website", any.source)
        assertTrue(any.files.isEmpty())
    }
}
