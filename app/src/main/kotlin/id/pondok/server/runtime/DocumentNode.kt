package id.pondok.server.runtime

import id.pondok.server.tr
import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import id.pondok.core.SourceNode
import java.io.IOException
import java.io.InputStream

/** A folder chosen with the system picker (Storage Access Framework). */
class DocumentNode(private val context: Context, private val document: DocumentFile) : SourceNode {
    override val name: String = document.name.orEmpty()
    override val isDirectory: Boolean = document.isDirectory
    override fun children(): List<SourceNode> = document.listFiles().map { DocumentNode(context, it) }
    override fun open(): InputStream =
        context.contentResolver.openInputStream(document.uri) ?: throw IOException(tr("Tidak dapat membaca $name", "Can't read $name"))

    companion object {
        fun fromTree(context: Context, uri: Uri) =
            DocumentNode(context, DocumentFile.fromTreeUri(context, uri) ?: throw IOException(tr("Folder tidak dapat dibuka", "The folder can't be opened")))
    }
}
