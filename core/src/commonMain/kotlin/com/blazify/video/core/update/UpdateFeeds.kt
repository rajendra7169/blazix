package com.blazify.video.core.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Which app is asking: each reads its own note on the website. */
enum class UpdatePlatform(val note: String) {
    Android("android.json"),
    Iphone("ios.json"),
    Desktop("desktop.json"),
}

/** How a place describes its newest version: the website's own note, a GitHub-shaped release, or a GitLab one. */
enum class FeedShape { Website, Github, Gitlab }

/** One place to ask about the newest version: its name, for the problem report and the settings row, and its address. */
data class UpdateSource(val name: String, val url: String, val shape: FeedShape)

/**
 * Where new versions are published, and how each place's answer is read.
 *
 * The website comes first, because it is ours and works whatever happens to any code host: GitHub suspended
 * the account twice, and every copy that only asked GitHub lost its updates until it came back. Then GitHub,
 * then the GitLab and Codeberg copies of the repository. The first that answers is used.
 *
 * A wrong answer can't put anything else on the phone: Android only installs an update signed with the same
 * key, and the app checks that, and the checksum where one is given, before handing the file to the system.
 */
object UpdateFeeds {
    /** The website's folder of notes, one per platform: [UpdatePlatform.note]. */
    const val WEBSITE = "https://rajendrapandey.info.np/blazix"

    /**
     * The repository on GitHub, as owner/name. Change only this when it moves, such as to an organisation:
     * GitHub sends the old address on for a while, but not for ever.
     */
    const val GITHUB_REPO = "rajendra7169/blazix"

    /** The copies of the repository elsewhere, with their releases. Codeberg's "rajaindra" is spelt so on purpose. */
    const val GITLAB_REPO = "hackerraja7169/blazix"
    const val CODEBERG_REPO = "rajaindra7169/blazix"

    /** The releases page on GitHub, for a link where nothing better is known. */
    const val RELEASES_PAGE = "https://github.com/$GITHUB_REPO/releases"

    /** Every place to ask, in order: the website's note for [platform], or [website] instead where given, as for a test. */
    fun sources(platform: UpdatePlatform, website: String?): List<UpdateSource> = listOf(
        UpdateSource("website", website?.takeIf { it.isNotBlank() } ?: "$WEBSITE/${platform.note}", FeedShape.Website),
        UpdateSource("GitHub", "https://api.github.com/repos/$GITHUB_REPO/releases/latest", FeedShape.Github),
        UpdateSource("GitLab", "https://gitlab.com/api/v4/projects/${GITLAB_REPO.replace("/", "%2F")}/releases/permalink/latest", FeedShape.Gitlab),
        // Codeberg runs Forgejo, whose releases read as GitHub's do.
        UpdateSource("Codeberg", "https://codeberg.org/api/v1/repos/$CODEBERG_REPO/releases/latest", FeedShape.Github),
    )

    /**
     * Reads [text], [source]'s answer, as a version, or null when it isn't one. What's new is picked in
     * [language] where the website has it. Only https addresses are kept, unless [allowHttp], for a test on the
     * desk.
     */
    fun parse(text: String, source: UpdateSource, language: String, allowHttp: Boolean): AppRelease? = runCatching {
        val root = Json.parseToJsonElement(text) as? JsonObject ?: return null
        when (source.shape) {
            FeedShape.Website -> website(root, language, allowHttp)
            FeedShape.Github -> github(root, source.name, allowHttp)
            FeedShape.Gitlab -> gitlab(root, allowHttp)
        }
    }.getOrNull()

    /**
     * The website's note. Its shape, written down in docs/UPDATES.md:
     *
     * ```
     * { "versionName": "1.0.1", "versionCode": 10001, "notes": "…" or { "en": "…", "ne": "…" },
     *   "page": "https://…", "files": [ { "name": "…apk", "urls": ["https://…", …], "sha256": "…", "size": 123 } ] }
     * ```
     *
     * "version" is read as well as "versionName", and "url" as well as "urls", as the desktop's note has them.
     */
    internal fun website(root: JsonObject, language: String, allowHttp: Boolean): AppRelease? {
        val name = (root.text("versionName") ?: root.text("version"))?.let(::cleanVersion) ?: return null
        val files = (root["files"] as? JsonArray).orEmpty().mapNotNull { element ->
            val file = element as? JsonObject ?: return@mapNotNull null
            val urls = ((file["urls"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content } +
                listOfNotNull(file.text("url"))).filter { allowed(it, allowHttp) }.distinct()
            val fileName = file.text("name") ?: urls.firstOrNull()?.substringAfterLast('/')?.substringBefore('?') ?: return@mapNotNull null
            ReleaseFile(fileName, urls, file.text("sha256")?.removePrefix("sha256:")?.lowercase(), file.number("size") ?: 0L)
        }
        return AppRelease(
            versionName = name,
            versionCode = root.number("versionCode")?.toInt() ?: 0,
            notes = notesIn(root["notes"], language),
            page = root.text("page")?.takeIf { allowed(it, allowHttp) },
            files = files,
            source = "website",
        )
    }

    /** A release as GitHub's API, and Codeberg's, give it. GitHub adds each file's checksum as its "digest". */
    internal fun github(root: JsonObject, source: String, allowHttp: Boolean): AppRelease? {
        if (root.flag("draft") || root.flag("prerelease")) return null
        val name = root.text("tag_name")?.let(::cleanVersion)?.takeIf { it.isNotEmpty() } ?: return null
        val files = (root["assets"] as? JsonArray).orEmpty().mapNotNull { element ->
            val asset = element as? JsonObject ?: return@mapNotNull null
            val url = asset.text("browser_download_url")?.takeIf { allowed(it, allowHttp) } ?: return@mapNotNull null
            val digest = asset.text("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase()
            ReleaseFile(asset.text("name") ?: url.substringAfterLast('/'), listOf(url), digest, asset.number("size") ?: 0L)
        }
        return AppRelease(name, 0, root.text("body").orEmpty().trim(), root.text("html_url")?.takeIf { allowed(it, allowHttp) }, files, source)
    }

    /** A release as GitLab's API gives it: its files are links, often to the project's package registry. */
    internal fun gitlab(root: JsonObject, allowHttp: Boolean): AppRelease? {
        val name = root.text("tag_name")?.let(::cleanVersion)?.takeIf { it.isNotEmpty() } ?: return null
        if (root.flag("upcoming_release")) return null
        val links = ((root["assets"] as? JsonObject)?.get("links") as? JsonArray).orEmpty()
        val files = links.mapNotNull { element ->
            val link = element as? JsonObject ?: return@mapNotNull null
            val url = (link.text("direct_asset_url") ?: link.text("url"))?.takeIf { allowed(it, allowHttp) } ?: return@mapNotNull null
            ReleaseFile(link.text("name") ?: url.substringAfterLast('/'), listOf(url), null, 0L)
        }
        val page = ((root["_links"] as? JsonObject)?.text("self"))?.takeIf { allowed(it, allowHttp) }
        return AppRelease(name, 0, root.text("description").orEmpty().trim(), page, files, "GitLab")
    }

    /** [release] written in the website's shape, to keep the version found until the next look, and read back with [website]. */
    fun toWebsiteJson(release: AppRelease): String = buildJsonObject {
        put("versionName", release.versionName)
        put("versionCode", release.versionCode)
        put("notes", release.notes)
        release.page?.let { put("page", it) }
        put("source", release.source)
        put("files", buildJsonArray {
            release.files.forEach { file ->
                add(buildJsonObject {
                    put("name", file.name)
                    put("urls", buildJsonArray { file.urls.forEach { add(JsonPrimitive(it)) } })
                    file.sha256?.let { put("sha256", it) }
                    put("size", file.size)
                })
            }
        })
    }.toString()

    /** What [toWebsiteJson] wrote, read back with the place it came from, or null. */
    fun fromKept(text: String): AppRelease? = runCatching {
        val root = Json.parseToJsonElement(text) as? JsonObject ?: return null
        website(root, "en", allowHttp = true)?.copy(source = root.text("source") ?: "website")
    }.getOrNull()

    /** What's new: plain words, or words by language, picked as [language], then its main language, then English, then any. */
    internal fun notesIn(notes: JsonElement?, language: String): String = when (notes) {
        is JsonPrimitive -> notes.takeIf { it.isString }?.content.orEmpty().trim()
        is JsonObject -> {
            val asked = language.replace('_', '-')
            val keys = listOf(asked, asked.substringBefore('-'), "en")
            (keys.firstNotNullOfOrNull { key -> notes.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value?.let(::stringOf) }
                ?: notes.values.firstNotNullOfOrNull(::stringOf)).orEmpty().trim()
        }
        else -> ""
    }

    private fun stringOf(element: JsonElement): String? = (element as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    /** "v1.0.1" and "blazix-1.0.1" as "1.0.1": the version starts at its first digit. */
    private fun cleanVersion(tag: String): String {
        val trimmed = tag.trim()
        val first = trimmed.indexOfFirst(Char::isDigit)
        return if (first < 0) "" else trimmed.substring(first)
    }

    private fun allowed(url: String, allowHttp: Boolean) = url.startsWith("https://") || (allowHttp && url.startsWith("http://"))

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    private fun JsonObject.number(key: String): Long? = (get(key) as? JsonPrimitive)?.content?.toLongOrNull()

    private fun JsonObject.flag(key: String): Boolean = (get(key) as? JsonPrimitive)?.content == "true"
}
