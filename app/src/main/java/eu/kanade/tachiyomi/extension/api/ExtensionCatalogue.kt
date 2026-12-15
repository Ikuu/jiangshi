package eu.kanade.tachiyomi.extension.api

import eu.kanade.tachiyomi.extension.model.Extension

/** Only successful responses can establish that a package has disappeared. */
internal class ExtensionCatalogue(
    val available: List<Extension.Available>,
    val failed: Set<String>,
    private val configured: Set<String>,
) {
    // Preserve the first match when repositories carry the same package.
    private val byPackage = available.asReversed().associateBy { it.pkgName }

    fun displayList(previous: List<Extension.Available>): List<Extension.Available> =
        available + previous.filter { it.repoUrl in failed && it.pkgName !in byPackage }

    fun availableUpdate(installed: Extension.Installed): Extension.Available? =
        byPackage[installed.pkgName]?.takeIf {
            it.versionCode > installed.versionCode || it.libVersion > installed.libVersion
        }

    fun refresh(installed: Extension.Installed): Extension.Installed {
        val match = byPackage[installed.pkgName]
        if (match != null) {
            return installed.copy(
                isObsolete = false,
                hasUpdate = availableUpdate(installed) != null,
                repoUrl = match.repoUrl,
                apkUrl = match.apkUrl,
            )
        }
        if (installed.repoUrl in failed || (installed.repoUrl == null && failed.isNotEmpty())) return installed
        return installed.copy(hasUpdate = false, isObsolete = configured.isNotEmpty(), apkUrl = null)
    }
}
