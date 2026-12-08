package app.fen.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

data class ApkInspection(
    val packageName: String,
    val versionCode: Long,
    val signerSha256: Set<String>,
)

sealed interface ApkCheck {
    data object Ok : ApkCheck
    data object Unreadable : ApkCheck
    data object WrongPackage : ApkCheck
    data class TooOld(val archiveVersionCode: Long) : ApkCheck
    data object WrongSignature : ApkCheck
}

fun compareArchive(
    info: ApkInspection?,
    appPackage: String,
    currentVersionCode: Long,
    installedSigners: Set<String>,
): ApkCheck {
    if (info == null) return ApkCheck.Unreadable
    if (info.packageName != appPackage) return ApkCheck.WrongPackage
    if (info.versionCode < currentVersionCode) return ApkCheck.TooOld(info.versionCode)
    if (info.signerSha256.intersect(installedSigners).isEmpty()) return ApkCheck.WrongSignature
    return ApkCheck.Ok
}

private val SHA256_PATTERN = Regex("[0-9a-fA-F]{64}")

fun parseSha256Text(text: String): String? =
    SHA256_PATTERN.find(text)?.value?.lowercase()

fun sha256Hex(bytes: ByteArray): String =
    digestHex(MessageDigest.getInstance("SHA-256").digest(bytes))

internal fun digestHex(bytes: ByteArray): String =
    bytes.joinToString("") { "%02x".format(it) }

object ApkArchive {

    @Suppress("DEPRECATION")
    fun inspect(context: Context, file: File): ApkInspection? {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return try {
            val info = manager.getPackageArchiveInfo(file.absolutePath, flags) ?: return null
            val packageName = info.packageName ?: return null
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                info.versionCode.toLong()
            }
            val signers = signerFingerprints(info) ?: return null
            ApkInspection(packageName, versionCode, signers)
        } catch (_: RuntimeException) {
            null
        }
    }

    @Suppress("DEPRECATION")
    fun installedSigners(context: Context): Set<String> {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return try {
            signerFingerprints(manager.getPackageInfo(context.packageName, flags)) ?: emptySet()
        } catch (_: PackageManager.NameNotFoundException) {
            emptySet()
        }
    }

    @Suppress("DEPRECATION")
    private fun signerFingerprints(info: PackageInfo): Set<String>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
                ?.map { sha256Hex(it.toByteArray()) }
                ?.toSet()
        } else {
            info.signatures
                ?.map { sha256Hex(it.toByteArray()) }
                ?.toSet()
        }
}
