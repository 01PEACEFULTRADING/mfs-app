package com.mallepu.peacefultrading

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/** Lets WhatsApp, Gmail, Drive etc. read a PDF the app made (statements in My Funds). Read-only, files in cache/share only. */
class ShareFiles : ContentProvider() {
    companion object {
        fun dir(c: android.content.Context) = File(c.cacheDir, "share").apply { mkdirs() }
        fun uri(c: android.content.Context, name: String): Uri = Uri.parse("content://${c.packageName}.share/" + Uri.encode(name))
    }
    private fun file(u: Uri): File? {
        val n = u.lastPathSegment ?: return null
        val f = File(dir(context!!), n)
        return if (f.canonicalPath.startsWith(dir(context!!).canonicalPath) && f.exists()) f else null
    }
    override fun onCreate() = true
    override fun getType(uri: Uri) = "application/pdf"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? =
        file(uri)?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
        val f = file(uri) ?: return null
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(f.name, f.length())) }
    }
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
