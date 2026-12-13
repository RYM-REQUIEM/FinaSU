package me.weishu.kernelsu.ui.screen.install

import android.content.Context
import android.net.Uri
import android.os.Parcelable
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.weishu.kernelsu.R
import java.io.File

@Parcelize
internal sealed class InstallMethod : Parcelable {
    data class AnyKernel(
        val uri: Uri? = null,
        @get:StringRes override val label: Int = R.string.install_anykernel,
        override val summary: String?,
        val displayName: String? = null,
        val sizeBytes: Long? = null,
        val inactiveSlot: Boolean = false,
        val kernelBanner: String? = null,
        val kernelString: String? = null,
        val checksBootVersion: Boolean = false,
        val skipVersionCheck: Boolean = false,
        val backupBoot: Boolean = true,
    ) : InstallMethod()

    data class SelectFile(
        val uri: Uri? = null,
        @get:StringRes override val label: Int = R.string.select_file,
        override val summary: String?
    ) : InstallMethod()

    data class DownloadFile(
        val url: String? = null,
        val partition: String? = null,
        @get:StringRes override val label: Int = R.string.download_file,
        override val summary: String?
    ) : InstallMethod()

    data object DirectInstall : InstallMethod() {
        override val label: Int
            get() = R.string.direct_install
    }

    data object DirectInstallToInactiveSlot : InstallMethod() {
        override val label: Int
            get() = R.string.install_inactive_slot
    }

    abstract val label: Int

    @IgnoredOnParcel
    open val summary: String? = null
}

internal data class AnyKernelFileInfo(
    val displayName: String?,
    val sizeBytes: Long?,
    val kernelBanner: String? = null,
    val kernelString: String? = null,
    val checksBootVersion: Boolean = false,
)

private fun scanLinuxVersionBanner(stream: java.io.InputStream): String? {
    val needle = "Linux version ".toByteArray(Charsets.US_ASCII)
    val buf = ByteArray(64 * 1024)
    var carry = ByteArray(0)
    var totalScanned = 0L
    val maxScanBytes = 48L * 1024L * 1024L
    while (totalScanned < maxScanBytes) {
        val read = stream.read(buf)
        if (read <= 0) break
        totalScanned += read
        val combined = ByteArray(carry.size + read)
        System.arraycopy(carry, 0, combined, 0, carry.size)
        System.arraycopy(buf, 0, combined, carry.size, read)
        outer@ for (i in 0..(combined.size - needle.size)) {
            for (j in needle.indices) {
                if (combined[i + j] != needle[j]) continue@outer
            }
            val start = i + needle.size
            var end = start
            while (end < combined.size && end - start < 96) {
                val b = combined[end].toInt() and 0xFF
                if (b <= 0x20 || b >= 0x7F) break
                end++
            }
            if (end > start) {
                return String(combined, start, end - start, Charsets.US_ASCII)
            }
        }
        val keep = minOf(128, combined.size)
        carry = combined.copyOfRange(combined.size - keep, combined.size)
    }
    return null
}

private fun inspectAnyKernelZip(context: Context, uri: Uri): Triple<String?, String?, Boolean> {
    var banner: String? = null
    var kernelString: String? = null
    var checksBootVersion = false
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { raw ->
            java.util.zip.ZipInputStream(raw.buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    when (entry.name) {
                        "anykernel.sh" -> {
                            val text = zis.readBytes().toString(Charsets.UTF_8)
                            kernelString = Regex("""^kernel\.string=(.+)$""", RegexOption.MULTILINE)
                                .find(text)?.groupValues?.getOrNull(1)?.trim()
                            checksBootVersion = Regex("""^do\.check_boot_version=1\b""", RegexOption.MULTILINE)
                                .containsMatchIn(text)
                        }
                        "Image" -> {
                            banner = scanLinuxVersionBanner(zis)
                        }
                    }
                    zis.closeEntry()
                    if (banner != null && kernelString != null) break
                    entry = zis.nextEntry
                }
            }
        }
    }
    return Triple(banner, kernelString, checksBootVersion)
}

internal suspend fun readAnyKernelFileInfo(context: Context, uri: Uri): AnyKernelFileInfo =
    withContext(Dispatchers.IO) {
        val (banner, kernelString, checksBoot) = inspectAnyKernelZip(context, uri)
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File)
            return@withContext AnyKernelFileInfo(
                displayName = file?.name,
                sizeBytes = file?.takeIf(File::exists)?.length(),
                kernelBanner = banner,
                kernelString = kernelString,
                checksBootVersion = checksBoot,
            )
        }

        var displayName: String? = null
        var sizeBytes: Long? = null
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1 && !cursor.isNull(nameIndex)) {
                        displayName = cursor.getString(nameIndex)?.takeIf(String::isNotBlank)
                    }
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                        sizeBytes = cursor.getLong(sizeIndex).takeIf { it >= 0 }
                    }
                }
            }
        } catch (_: Throwable) {
        }
        AnyKernelFileInfo(
            displayName = displayName ?: uri.lastPathSegment,
            sizeBytes = sizeBytes,
            kernelBanner = banner,
            kernelString = kernelString,
            checksBootVersion = checksBoot,
        )
    }

fun isKoFile(context: Context, uri: Uri): Boolean {
    val seg = uri.lastPathSegment ?: ""
    if (seg.endsWith(".ko", ignoreCase = true)) return true

    return try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx != -1 && cursor.moveToFirst()) {
                val name = cursor.getString(idx)
                name?.endsWith(".ko", ignoreCase = true) == true
            } else {
                false
            }
        } ?: false
    } catch (_: Throwable) {
        false
    }
}
