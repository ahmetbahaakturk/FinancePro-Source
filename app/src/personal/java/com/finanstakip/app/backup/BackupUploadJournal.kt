package com.finanstakip.app.backup

import android.content.SharedPreferences

/** An upload can reach PostgreSQL even when its response never reaches Android. */
internal class BackupUploadJournal(private val prefs: SharedPreferences) {
    fun prepare(candidate: BackupHead, localDigest: String, change: String?) {
        check(prefs.edit().putLong("upload_base", candidate.revision)
            .putString("upload_hash", candidate.sha256).putString("upload_digest", localDigest)
            .putString("upload_change", change).commit())
    }

    fun reconcile(remote: BackupHead) {
        val base = prefs.getLong("upload_base", -1)
        if (base < 0 || remote.revision != base + 1 || remote.sha256 != prefs.getString("upload_hash", null)) return
        val digest = checkNotNull(prefs.getString("upload_digest", null))
        // Only protect edits that belonged to this exact snapshot. A newer offline edit is still pending.
        confirm(remote, digest, prefs.getString("upload_change", ""))
    }

    fun confirm(head: BackupHead, localDigest: String, change: String?) {
        check(prefs.edit().putLong("revision", head.revision).putString("remote_hash", head.sha256)
            .putLong("saved", head.savedAt).putString("digest", localDigest).putString("protected", change)
            .remove("upload_base").remove("upload_hash").remove("upload_digest").remove("upload_change").commit())
    }
}
