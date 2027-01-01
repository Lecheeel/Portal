package com.system.location.service.backend.native

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.content.Context
import android.os.Build
import com.system.location.service.core.backend.BackendResult
import java.io.File
import java.util.concurrent.TimeUnit

/** Explicit experimental path; never changes SELinux policy or grants world write access. */
object NativeLibraryInstaller {
    private const val DIRECTORY = "/data/local/ext-lib"
    const val DESTINATION = "$DIRECTORY/liblocationext.so"
    private const val ASSET = "liblocationext.bin"
    private val checkParentDirectory = """
        test ! -L /data/local
        case "${'$'}(stat -c '%u:%a' /data/local)" in
            0:[0-7][0145][0145]) ;;
            *) exit 1 ;;
        esac
    """.trimIndent()
    private val KEY = byteArrayOf(
        0xA7.toByte(), 0x3C, 0x91.toByte(), 0x5E,
        0xD2.toByte(), 0x44, 0xBB.toByte(), 0x6F,
    )

    private fun bundledLibrary(context: Context) =
        File(context.applicationInfo.nativeLibraryDir, "liblocationext.so")

    internal fun hasPackagedLibrary(context: Context): Boolean {
        val hasAsset = runCatching { context.assets.open(ASSET).use { it.available() > 64 } }.getOrDefault(false)
        return hasAsset || bundledLibrary(context).isFile
    }

    /** Decode encrypted payload to app-private cache; removed after the privileged copy. */
    private fun decodedAsset(context: Context): File? = runCatching {
        val encoded = context.assets.open(ASSET).use { it.readBytes() }
        require(encoded.size > 64)
        val decoded = ByteArray(encoded.size) { index ->
            (encoded[index].toInt() xor KEY[index % KEY.size].toInt()).toByte()
        }
        File(context.cacheDir, "liblocationext.so").apply { writeBytes(decoded) }
    }.getOrNull()

    fun install(context: Context): BackendResult {
        if (Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a") return BackendResult.Failure("NATIVE_ABI",
            ContextCompat.getString(context, R.string.native_arm), ContextCompat.getString(context, R.string.native_alternative))
        val decoded = decodedAsset(context)
        val source = decoded ?: bundledLibrary(context)
        if (!source.isFile) {
            decoded?.delete()
            return BackendResult.Failure("NATIVE_LIBRARY", ContextCompat.getString(context, R.string.native_missing), ContextCompat.getString(context, R.string.native_abi))
        }
        fun quote(path: String) = "'" + path.replace("'", "'\\''") + "'"
        // Stage the payload inside the root-owned directory and publish it after metadata is set.
        val script = """
            set -e
            $checkParentDirectory
            umask 077
            test ! -L '$DIRECTORY'
            if [ ! -e '$DIRECTORY' ]; then
                mkdir -m 0700 '$DIRECTORY'
            fi
            test -d '$DIRECTORY'
            case "${'$'}(stat -c '%u:%g:%a' '$DIRECTORY')" in
                0:*:700|0:1000:710) ;;
                *) exit 1 ;;
            esac
            chown 0:1000 '$DIRECTORY'
            chmod 0710 '$DIRECTORY'
            temporary=${'$'}(mktemp '$DIRECTORY/.liblocationext.XXXXXXXX')
            trap 'rm -f "${'$'}temporary"' EXIT
            cp ${quote(source.absolutePath)} "${'$'}temporary"
            chown 0:1000 "${'$'}temporary"
            chmod 0650 "${'$'}temporary"
            chcon u:object_r:system_file:s0 "${'$'}temporary" 2>/dev/null || true
            mv -fT "${'$'}temporary" '$DESTINATION'
        """.trimIndent()
        return try {
            val process = ProcessBuilder("su", "-c", script).redirectErrorStream(true).start()
            try {
                if (!process.waitFor(20, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    BackendResult.Failure("NATIVE_ROOT", ContextCompat.getString(context, R.string.native_timeout), ContextCompat.getString(context, R.string.native_retry))
                } else if (process.exitValue() == 0) BackendResult.Success
                else BackendResult.Failure("NATIVE_COPY", process.inputStream.bufferedReader().readText().take(1000),
                    ContextCompat.getString(context, R.string.native_root))
            } finally { process.inputStream.close(); process.outputStream.close(); process.errorStream.close() }
        } catch (error: Exception) { BackendResult.Failure("NATIVE_ROOT", error.message ?: ContextCompat.getString(context, R.string.native_su), ContextCompat.getString(context, R.string.native_setup)) }
        finally { decoded?.delete() }
    }

    /** Remove the named copy after System.load; the mapping remains valid but the file is gone. */
    fun removeInstalled(): Boolean = runCatching {
        val script = """
            set -e
            $checkParentDirectory
            test ! -L '$DIRECTORY'
            if [ ! -e '$DIRECTORY' ]; then
                exit 0
            fi
            test -d '$DIRECTORY'
            test "${'$'}(stat -c '%u:%g:%a' '$DIRECTORY')" = 0:1000:710
            rm -f '$DESTINATION'
            rmdir '$DIRECTORY' 2>/dev/null || true
        """.trimIndent()
        val process = ProcessBuilder("su", "-c", script).redirectErrorStream(true).start()
        process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0
    }.getOrDefault(false)
}
