package eu.kanade.tachiyomi.extension.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import okio.BufferedSource
import okio.buffer
import okio.gzip
import yokai.domain.extension.repo.model.ExtensionRepo

/**
 * Protobuf schema for Keiyoushi/Mihon `index.pb` extension repositories.
 * Field numbers must match the repo `Index` message.
 */
@Serializable
data class ExtensionIndexDto(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val badgeLabel: String = "",
    @ProtoNumber(3) val signingKey: String = "",
    @ProtoNumber(4) val contact: Contact? = null,
    @ProtoNumber(101) val extensionList: ExtensionList? = null,
    @ProtoNumber(102) val extensionListUrl: String? = null,
) {
    @Serializable
    data class Contact(
        @ProtoNumber(1) val website: String = "",
        @ProtoNumber(2) val discord: String? = null,
    )

    @Serializable
    data class ExtensionList(
        @ProtoNumber(1) val extensions: List<Extension> = emptyList(),
    )

    @Serializable
    data class Extension(
        @ProtoNumber(1) val name: String = "",
        @ProtoNumber(2) val packageName: String = "",
        @ProtoNumber(3) val resources: Resources? = null,
        @ProtoNumber(4) val extensionLib: String = "",
        @ProtoNumber(5) val versionCode: Long = 0,
        @ProtoNumber(6) val versionName: String = "",
        @ProtoNumber(7) val contentWarning: ContentWarning = ContentWarning.UNSPECIFIED,
        @ProtoNumber(8) val sources: List<Source> = emptyList(),
    )

    @Serializable
    data class Resources(
        @ProtoNumber(1) val apkUrl: String = "",
        @ProtoNumber(2) val iconUrl: String = "",
    )

    @Serializable
    data class Source(
        @ProtoNumber(1) val id: Long = 0,
        @ProtoNumber(2) val name: String = "",
        @ProtoNumber(3) val language: String = "",
        @ProtoNumber(4) val homeUrl: String = "",
    )

    @Serializable
    enum class ContentWarning {
        @ProtoNumber(0)
        UNSPECIFIED,

        @ProtoNumber(1)
        SAFE,

        @ProtoNumber(2)
        MIXED,

        @ProtoNumber(3)
        NSFW,
    }
}

/** Decodes an `index.pb`, which may be gzipped, and closes [source]. */
fun ProtoBuf.decodeExtensionIndex(source: BufferedSource): ExtensionIndexDto =
    source.decompressIfGzipped().use { decodeFromByteArray<ExtensionIndexDto>(it.readByteArray()) }

/** The repo's own details, or null if the index doesn't say who signs its extensions. */
fun ExtensionIndexDto.toExtensionRepo(baseUrl: String): ExtensionRepo? {
    if (name.isBlank() || signingKey.isBlank()) return null
    return ExtensionRepo(
        baseUrl = baseUrl,
        name = name,
        shortName = badgeLabel.ifBlank { null },
        website = contact?.website.orEmpty(),
        signingKeyFingerprint = signingKey,
    )
}

private fun BufferedSource.decompressIfGzipped(): BufferedSource {
    val isGzip = peek().use { peeked ->
        try {
            peeked.readShort().toInt() and 0xFFFF == 0x1f8b
        } catch (_: Exception) {
            false
        }
    }
    return if (isGzip) gzip().buffer() else this
}
