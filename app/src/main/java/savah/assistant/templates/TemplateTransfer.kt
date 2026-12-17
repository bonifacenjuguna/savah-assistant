package savah.assistant.templates

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import savah.assistant.backup.*
import savah.assistant.ui.appVersionName
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What opening a template file found. Nothing has been saved yet. */
class TemplateImport(val templates: List<FlowTemplate>, val signature: SignatureInfo?, val warnings: List<String>)

/**
 * Template files are ordinary signed .svx flow files (see docs/BACKUP_FORMAT.md): each flow carries an extra "template" block with
 * its title, blanks and category. An older Savah reads the same file as plain flows, and a plain flow file opens here as templates
 * with no blanks. Every check in [SvxCodec.read] still applies: checksums, size limits, safe names and the signature.
 */
object TemplateTransfer {

    fun fileName(t: FlowTemplate, now: Long = System.currentTimeMillis()): String {
        val slug = t.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(24).ifBlank { "template" }
        return "savah-template-$slug-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date(now)) + ".svx"
    }

    /** One or more templates as one file. Signed with the key that lives only on this phone. [signerName] may be empty to stay anonymous. */
    fun export(ctx: Context, list: List<FlowTemplate>, signerName: String, now: Long = System.currentTimeMillis()): CreatedBackup {
        require(list.isNotEmpty()) { "Nothing to export" }
        val content = BackupContent(BackupKind.FLOWS, list.map { it.toJson().toString() }, emptyMap())
        val bytes = SvxCodec.build(content, appVersionName(ctx), now, FlowSigner.signer(signerName))
        val check = SvxCodec.read(bytes)                      // it must open again before it is handed over
        if (check.flows.size != list.size) throw BackupException(BackupException.Code.CORRUPTED, "The file could not be verified, so it was not made.")
        val name = if (list.size == 1) fileName(list.first(), now) else "savah-templates-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date(now)) + ".svx"
        return CreatedBackup(bytes, name, list.size, 0, check.manifest.categories, false)
    }

    fun share(ctx: Context, made: CreatedBackup): Intent {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, made.name).also { it.writeBytes(made.bytes) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        return Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType(BackupManager.MIME).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Share template"
        )
    }

    /** Reads a template file. Throws [BackupException] with wording that is safe to show. Password-protected files are not accepted here. */
    fun parse(bytes: ByteArray): TemplateImport {
        if (BackupManager.isProtected(bytes)) throw BackupException(BackupException.Code.NEEDS_PASSWORD, "This file is password-protected. Open it from Backup and restore instead.")
        val parsed = BackupManager.load(bytes, null)
        if (parsed.flows.isEmpty()) throw BackupException(BackupException.Code.INVALID, "This file holds no flows or templates.")
        val warnings = ArrayList<String>(parsed.warnings)
        val out = ArrayList<FlowTemplate>()
        for (f in parsed.flows) {
            val t = runCatching { JSONObject(f.json).toTemplate(TemplateSource.IMPORTED, "imp." + f.id.take(40)) }.getOrNull()
            if (t == null) { warnings += "\"${f.name}\" uses a format this version cannot read, so it was left out."; continue }
            val bad = t.undeclaredTokens()
            if (bad.isNotEmpty()) { warnings += "\"${t.name}\" has blanks that are not described (${bad.joinToString()}), so it was left out."; continue }
            // an imported template can never take the id of a built-in or of one of your own
            out += t.copy(id = "imp." + t.id.removePrefix("imp.").removePrefix("builtin.").removePrefix("mine.").take(70), source = TemplateSource.IMPORTED)
        }
        if (out.isEmpty()) throw BackupException(BackupException.Code.INVALID, "None of the templates in this file could be used.")
        return TemplateImport(out, parsed.signature, warnings)
    }
}
