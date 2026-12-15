package com.blazify.video.core.update

/**
 * A version of the app as one of the places that publish it describes it: the website's note, or a release on
 * GitHub, GitLab or Codeberg. Read the same way from each, so the rest of the app never asks where it came from.
 */
data class AppRelease(
    /** The version people see, such as 1.0.1, without a leading "v". */
    val versionName: String,
    /** The number Android compares, where the source gives it; 0 where it doesn't, and the name decides. */
    val versionCode: Int,
    /** What's new, in the language asked for where the source has it, otherwise in English. */
    val notes: String,
    /** A web page about the version, to open where the app can't install it itself, such as on the iPhone. */
    val page: String?,
    /** The files of the version, each with every address it can be fetched from. */
    val files: List<ReleaseFile>,
    /** Which place answered: "website", "GitHub", "GitLab" or "Codeberg". */
    val source: String,
)

/** One file of a version: its name, the same file at several addresses tried in order, and its checksum where known. */
data class ReleaseFile(
    val name: String,
    val urls: List<String>,
    /** The file's SHA-256 as lower-case hex, or null where the source gives none. */
    val sha256: String?,
    /** Its size in bytes, 0 where the source doesn't say. */
    val size: Long,
)
