package com.stroks.admin.util

import com.stroks.admin.model.AppEntry
import com.stroks.admin.model.ApkInfo

/** Resultado de comparar la firma de la APK nueva con la registrada en el manifest. */
sealed class SignatureCheck {
    /** No había firma registrada antes (primera subida) o no se pudo leer la nueva. */
    object NoPreviousSignature : SignatureCheck()
    /** Misma firma: la actualización se instalará sin problemas. */
    object Same : SignatureCheck()
    /** Firma distinta: Android NO permitirá actualizar; el usuario tendrá que desinstalar primero. */
    data class Different(val oldSha256: String, val newSha256: String) : SignatureCheck()
    /** No se pudo leer la firma de la APK nueva: avisar, pero no bloquear. */
    object UnknownNew : SignatureCheck()
}

object SignatureChecker {
    fun check(newInfo: ApkInfo, existing: AppEntry?): SignatureCheck {
        if (existing == null) return SignatureCheck.NoPreviousSignature
        val old = existing.signatureSha256
        if (old.isNullOrBlank()) return SignatureCheck.NoPreviousSignature
        val new = newInfo.signatureSha256 ?: return SignatureCheck.UnknownNew
        return if (old.equals(new, ignoreCase = true)) SignatureCheck.Same
        else SignatureCheck.Different(old, new)
    }

    const val DIFFERENT_SIGNATURE_WARNING =
        "⚠ Firma distinta: Android NO permitirá actualizar, los usuarios tendrán que desinstalar primero."
}
