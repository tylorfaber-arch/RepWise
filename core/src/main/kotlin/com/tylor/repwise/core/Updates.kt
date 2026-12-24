package com.tylor.repwise.core

/** The release notes written by CI carry the build's "versionCode=N". */
fun releaseVersionCode(notes: String): Long? =
    Regex("""versionCode=(\d+)""").find(notes)?.groupValues?.get(1)?.toLongOrNull()
