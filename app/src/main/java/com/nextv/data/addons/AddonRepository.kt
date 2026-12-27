package com.nextv.data.addons

import com.nextv.core.crypto.SecretMasker
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.entity.AddonEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

data class AddonManifestPreviewResult(
    val ok: Boolean,
    val normalizedUrl: String = "",
    val maskedHost: String = "",
    val manifest: StremioManifest? = null,
    val errorMessage: String? = null,
)

data class AddonManifestRefreshItem(
    val addonId: String,
    val addonName: String,
    val succeeded: Boolean,
    val resources: List<String> = emptyList(),
    val errorMessage: String? = null,
)

data class AddonRefreshSummary(
    val items: List<AddonManifestRefreshItem> = emptyList(),
) {
    val updatedCount: Int get() = items.count { it.succeeded }
    val failedCount: Int get() = items.count { !it.succeeded }
}

data class AddonStreamGroup(
    val addonId: String,
    val addonName: String,
    val streams: List<StremioStream>,
)

data class AddonQueryError(
    val addonId: String,
    val addonName: String,
    val message: String,
)

data class StremioCatalogOption(
    val addonId: String,
    val addonName: String,
    val manifestUrl: String,
    val type: String,
    val catalogId: String,
    val catalogName: String,
    val genres: List<String> = emptyList(),
    val supportsSearch: Boolean = false,
) {
    val key: String get() = "$addonId::$type::$catalogId"
    val displayLabel: String get() = "$addonName • $catalogName"
}

data class AggregatedStreamsResult(
    val groups: List<AddonStreamGroup> = emptyList(),
    val errors: List<AddonQueryError> = emptyList(),
) {
    val allStreams: List<StremioStream>
        get() = groups.flatMap { it.streams }
}

/**
 * Coordinates BYO Stremio add-on manifest validation/persistence in Room
 * and bounded concurrent `/stream/` fan-out queries.
 */
@Singleton
class AddonRepository internal constructor(
    private val addonDao: AddonDao,
    private val addonClient: StremioAddonClient,
    private val json: Json,
    private val perAddonTimeoutMillis: Long = DEFAULT_PER_ADDON_TIMEOUT_MILLIS,
) : AddonRepositoryContract {

    @Inject
    constructor(
        addonDao: AddonDao,
        addonClient: StremioAddonClient,
        json: Json,
    ) : this(
        addonDao = addonDao,
        addonClient = addonClient,
        json = json,
        perAddonTimeoutMillis = DEFAULT_PER_ADDON_TIMEOUT_MILLIS,
    )

    override suspend fun validateManifest(manifestUrl: String): Boolean =
        previewManifest(manifestUrl).ok

    suspend fun previewManifest(rawUrl: String): AddonManifestPreviewResult {
        val normalized = SecretMasker.normalizeAddonUrl(rawUrl)
        if (normalized.isEmpty()) {
            return AddonManifestPreviewResult(
                ok = false,
                errorMessage = "Enter a valid http://, https://, or stremio:// add-on URL.",
            )
        }
        val maskedHost = SecretMasker.maskUrlForDisplay(normalized)
        return try {
            val manifest = withTimeout(perAddonTimeoutMillis) {
                addonClient.fetchManifest(normalized)
            }
            AddonManifestPreviewResult(
                ok = true,
                normalizedUrl = normalized,
                maskedHost = maskedHost,
                manifest = manifest,
            )
        } catch (te: TimeoutCancellationException) {
            AddonManifestPreviewResult(
                ok = false,
                normalizedUrl = normalized,
                maskedHost = maskedHost,
                errorMessage = SafeNetworkError.summarize(te),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AddonManifestPreviewResult(
                ok = false,
                normalizedUrl = normalized,
                maskedHost = maskedHost,
                errorMessage = SafeNetworkError.summarize(t),
            )
        }
    }

    suspend fun refreshManifestById(addonId: String): AddonManifestRefreshItem? {
        val addon = addonDao.getById(addonId) ?: return null
        return refreshManifest(addon)
    }

    suspend fun refreshManifestsForUrls(normalizedUrls: List<String>): AddonRefreshSummary {
        if (normalizedUrls.isEmpty()) return AddonRefreshSummary()
        val urlSet = normalizedUrls.toSet()
        val matchingAddons = addonDao.getAllOnce().filter { it.manifestUrl in urlSet }
        if (matchingAddons.isEmpty()) return AddonRefreshSummary()
        val results = supervisorScope {
            matchingAddons.map { addon ->
                async { refreshManifest(addon) }
            }.awaitAll()
        }
        return AddonRefreshSummary(items = results)
    }

    suspend fun refreshManifest(addon: AddonEntity): AddonManifestRefreshItem =
        try {
            val manifest = withTimeout(perAddonTimeoutMillis) {
                addonClient.fetchManifest(addon.manifestUrl)
            }
            val resourcesJson = if (manifest.resources.isNotEmpty()) {
                json.encodeToString(manifest.resources)
            } else {
                null
            }
            val catalogsJson = if (manifest.catalogs.isNotEmpty()) {
                json.encodeToString(manifest.catalogs)
            } else {
                null
            }
            addonDao.updateManifestMetadata(
                id = addon.id,
                name = manifest.name,
                version = manifest.version,
                description = manifest.description,
                resourcesJson = resourcesJson,
                catalogsJson = catalogsJson,
            )
            AddonManifestRefreshItem(
                addonId = addon.id,
                addonName = manifest.name,
                succeeded = true,
                resources = manifest.resources,
            )
        } catch (te: TimeoutCancellationException) {
            AddonManifestRefreshItem(
                addonId = addon.id,
                addonName = addon.name,
                succeeded = false,
                errorMessage = SafeNetworkError.summarize(te),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AddonManifestRefreshItem(
                addonId = addon.id,
                addonName = addon.name,
                succeeded = false,
                errorMessage = SafeNetworkError.summarize(t),
            )
        }

    suspend fun refreshAllManifests(): AddonRefreshSummary {
        val allAddons = addonDao.getAllOnce()
        if (allAddons.isEmpty()) return AddonRefreshSummary()

        val results = supervisorScope {
            allAddons.map { addon ->
                async { refreshManifest(addon) }
            }.awaitAll()
        }
        return AddonRefreshSummary(items = results)
    }

    suspend fun fetchAggregatedStreams(
        type: String,
        id: String,
    ): AggregatedStreamsResult {
        val enabledAddons = addonDao.getEnabledOnce()
        if (enabledAddons.isEmpty()) return AggregatedStreamsResult()

        val groups = mutableListOf<AddonStreamGroup>()
        val errors = mutableListOf<AddonQueryError>()

        val outcomes = supervisorScope {
            enabledAddons.map { addon ->
                async {
                    try {
                        val streams = withTimeout(perAddonTimeoutMillis) {
                            addonClient.fetchStreams(
                                manifestOrBaseUrl = addon.manifestUrl,
                                type = type,
                                id = id,
                            )
                        }
                        Result.success(AddonStreamGroup(addonId = addon.id, addonName = addon.name, streams = streams))
                    } catch (te: TimeoutCancellationException) {
                        Result.failure<AddonStreamGroup>(te)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        Result.failure<AddonStreamGroup>(t)
                    } to addon
                }
            }.awaitAll()
        }

        outcomes.forEach { (result, addon) ->
            result.fold(
                onSuccess = { group ->
                    if (group.streams.isNotEmpty()) {
                        groups.add(group)
                    }
                },
                onFailure = { error ->
                    errors.add(
                        AddonQueryError(
                            addonId = addon.id,
                            addonName = addon.name,
                            message = SafeNetworkError.summarize(error),
                        ),
                    )
                },
            )
        }

        return AggregatedStreamsResult(groups = groups, errors = errors)
    }

    suspend fun fetchAggregatedSubtitles(
        type: String,
        id: String,
    ): List<StremioSubtitle> {
        val enabledAddons = addonDao.getEnabledOnce()
            .filter { addon ->
                val resources = parseResources(addon.resourcesJson)
                resources.any { it.equals("subtitles", ignoreCase = true) }
            }
        if (enabledAddons.isEmpty()) return emptyList()

        val collected = supervisorScope {
            enabledAddons.map { addon ->
                async {
                    try {
                        withTimeout(perAddonTimeoutMillis) {
                            addonClient.fetchSubtitles(
                                manifestOrBaseUrl = addon.manifestUrl,
                                type = type,
                                id = id,
                            ).map { sub ->
                                sub.copy(
                                    addonId = sub.addonId.ifBlank { addon.id },
                                    addonName = sub.addonName.ifBlank { addon.name },
                                )
                            }
                        }
                    } catch (_: TimeoutCancellationException) {
                        emptyList()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }
            }.awaitAll().flatten()
        }

        return StremioSubtitleUtils.filterAndPrioritize(collected)
    }

    suspend fun getCatalogOptions(mediaType: String): List<StremioCatalogOption> {
        val enabledAddons = addonDao.getEnabledOnce()
        return buildCatalogOptions(enabledAddons, mediaType)
    }

    fun observeCatalogOptions(mediaType: String): Flow<List<StremioCatalogOption>> =
        addonDao.getEnabled().map { enabledAddons ->
            buildCatalogOptions(enabledAddons, mediaType)
        }

    suspend fun fetchCatalogItems(
        option: StremioCatalogOption,
        genre: String? = null,
        search: String? = null,
    ): List<StremioMetaPreview> = try {
        withTimeout(perAddonTimeoutMillis) {
            addonClient.fetchCatalog(
                manifestOrBaseUrl = option.manifestUrl,
                type = option.type,
                catalogId = option.catalogId,
                searchQuery = search?.trim()?.takeIf { it.isNotEmpty() },
                genre = genre?.trim()?.takeIf { it.isNotEmpty() && !it.equals("All", ignoreCase = true) },
            )
        }
    } catch (ce: CancellationException) {
        if (ce is TimeoutCancellationException) {
            throw IllegalStateException(SafeNetworkError.summarize(ce), ce)
        }
        throw ce
    } catch (t: Throwable) {
        throw IllegalStateException(SafeNetworkError.summarize(t), t)
    }

    suspend fun fetchMetaFallback(
        type: String,
        id: String,
        preferredAddonId: String? = null,
    ): StremioMetaDetail? {
        val stremioType = normalizeStremioMediaType(type)
        val enabledAddons = addonDao.getEnabledOnce()
        if (enabledAddons.isEmpty()) return null

        val orderedAddons = buildList {
            if (!preferredAddonId.isNullOrBlank()) {
                enabledAddons.firstOrNull { it.id == preferredAddonId }?.let(::add)
            }
            val metaDeclared = enabledAddons.filter { addon ->
                parseResources(addon.resourcesJson).any { it.equals("meta", ignoreCase = true) }
            }
            val candidates = if (metaDeclared.isNotEmpty()) metaDeclared else enabledAddons
            candidates.forEach { addon ->
                if (none { it.id == addon.id }) add(addon)
            }
        }

        for (addon in orderedAddons) {
            val detail = try {
                withTimeout(perAddonTimeoutMillis) {
                    addonClient.fetchMeta(
                        manifestOrBaseUrl = addon.manifestUrl,
                        type = stremioType,
                        id = id,
                    )
                }
            } catch (ce: CancellationException) {
                if (ce is TimeoutCancellationException) null else throw ce
            } catch (_: Throwable) {
                null
            }
            if (detail != null) return detail
        }
        return null
    }

    private fun buildCatalogOptions(
        enabledAddons: List<AddonEntity>,
        mediaType: String,
    ): List<StremioCatalogOption> {
        val stremioType = normalizeStremioMediaType(mediaType)
        return enabledAddons.flatMap { addon ->
            parseCatalogs(addon.catalogsJson)
                .filter { catalog ->
                    catalog.type.equals(stremioType, ignoreCase = true) &&
                        catalog.extra.none { it.name.equals("search", ignoreCase = true) && it.isRequired }
                }
                .map { catalog ->
                    val genreExtra = catalog.extra.firstOrNull { it.name.equals("genre", ignoreCase = true) }
                    val supportsSearch = catalog.extra.any { it.name.equals("search", ignoreCase = true) }
                    val displayName = catalog.name?.trim()?.takeIf { it.isNotEmpty() }
                        ?: catalog.id.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() }
                    StremioCatalogOption(
                        addonId = addon.id,
                        addonName = addon.name,
                        manifestUrl = addon.manifestUrl,
                        type = catalog.type,
                        catalogId = catalog.id,
                        catalogName = displayName,
                        genres = genreExtra?.options.orEmpty(),
                        supportsSearch = supportsSearch,
                    )
                }
        }
    }

    private fun normalizeStremioMediaType(raw: String): String =
        when (raw.trim().lowercase()) {
            "tv", "series", "show" -> "series"
            else -> "movie"
        }

    fun parseResources(resourcesJson: String?): List<String> {
        val raw = resourcesJson?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    fun parseCatalogs(catalogsJson: String?): List<StremioCatalogDescriptor> {
        val raw = catalogsJson?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return runCatching { json.decodeFromString<List<StremioCatalogDescriptor>>(raw) }.getOrDefault(emptyList())
    }

    companion object {
        const val DEFAULT_PER_ADDON_TIMEOUT_MILLIS = 8_000L
    }
}
