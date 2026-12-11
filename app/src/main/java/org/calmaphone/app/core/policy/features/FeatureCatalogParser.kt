package org.calmaphone.app.core.policy.features

import android.content.Context
import android.util.Log
import org.calmaphone.app.core.policy.features.model.FeatureDefinition
import org.calmaphone.app.core.policy.features.model.FeatureTier
import org.calmaphone.app.core.policy.features.model.FeatureUxMetadata
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.calmaphone.app.core.policy.features.model.PermissionUx
import org.calmaphone.app.core.policy.features.model.SpecialAccessType
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

/**
 * Immutable catalog of features and permissions parsed from configuration JSON.
 */
data class FeatureCatalog(
    val schemaVersion: Int,
    val permissions: Map<String, PermissionDefinition>,
    val features: Map<String, FeatureDefinition>
) {
    fun getPermission(id: String): PermissionDefinition? = permissions[id]
    fun getFeature(id: String): FeatureDefinition? = features[id]



    /**
     * Re-resolves localized titles and descriptions using [strings] without re-parsing JSON (RB-11 / T-138).
     */
    fun withResolvedStrings(strings: FeatureCatalogParser.StringResolver): FeatureCatalog {
        val updatedPermissions = permissions.mapValues { (_, perm) ->
            val newTitle = perm.ux.titleRes?.let { strings.resolve(it) } ?: perm.ux.fallbackTitle
            val newDesc = perm.ux.descriptionRes?.let { strings.resolve(it) } ?: perm.ux.fallbackDescription
            perm.copy(ux = perm.ux.copy(title = newTitle, description = newDesc))
        }
        val updatedFeatures = features.mapValues { (_, feat) ->
            val newTitle = feat.uxMetadata.titleRes?.let { strings.resolve(it) } ?: feat.uxMetadata.fallbackTitle
            val newDesc = feat.uxMetadata.descriptionRes?.let { strings.resolve(it) } ?: feat.uxMetadata.fallbackDescription
            feat.copy(uxMetadata = feat.uxMetadata.copy(title = newTitle, description = newDesc))
        }
        return copy(permissions = updatedPermissions, features = updatedFeatures)
    }
}

/**
 * Reader and parser for the declarative JSON feature and permission schema.
 */
object FeatureCatalogParser {

    private const val TAG = "FeatureCatalogParser"

    private const val DEFAULT_CONFIG_FILE = "features_config.json"

    /**
     * Loads the feature catalog, degrading to an empty one rather than throwing.
     *
     * C-06: this is reached from a `by lazy` that is first touched during the Home launcher's very
     * first composition. `parse` uses throwing accessors, so a missing, renamed or malformed asset
     * threw on the main thread inside composition -- and Kotlin's SYNCHRONIZED `lazy` does not
     * memoize a failed initializer, so every recomposition retried and rethrew: an unrecoverable
     * crash loop on the Home screen of a device the user cannot escape.
     *
     * An empty catalog degrades instead: the features whose visibility defaults to true (phone,
     * SMS, camera, gallery) keep working, the ones that must opt in stay hidden. A reduced but
     * usable phone beats a Home app that cannot start.
     *
     * [excludedFeatureIds] removes features the current distribution cannot back (for instance the
     * SMS app in the Play build, which declares no SMS permission): a feature that is absent from
     * the catalog is absent from Home, the wizard and the admin screens alike, instead of being
     * offered and then failing its permission request forever.
     *
     * [excludedPermissionIds] removes permissions that the current distribution deliberately does
     * not declare (for instance `perm_read_call_log` in the Play build, which uses on-device local
     * call history instead of `READ_CALL_LOG`), stripping them from both the permissions map and
     * every feature's requirements and vendor overrides.
     */
    fun loadFromAssets(
        context: Context,
        fileName: String = DEFAULT_CONFIG_FILE,
        excludedFeatureIds: Set<String> = emptySet(),
        excludedPermissionIds: Set<String> = emptySet()
    ): FeatureCatalog {
        return try {
            val jsonString = context.assets.open(fileName).bufferedReader().use { it.readText() }
            val catalog = parse(jsonString, StringResolver.of(context))
            if (excludedFeatureIds.isEmpty() && excludedPermissionIds.isEmpty()) {
                catalog
            } else {
                val filteredPermissions = if (excludedPermissionIds.isEmpty()) {
                    catalog.permissions
                } else {
                    catalog.permissions.filterKeys { it !in excludedPermissionIds }
                }
                val filteredFeatures = catalog.features
                    .filterKeys { it !in excludedFeatureIds }
                    .mapValues { (_, feat) ->
                        if (excludedPermissionIds.isEmpty()) {
                            feat
                        } else {
                            feat.copy(
                                requiredPermissions = feat.requiredPermissions.filter { it !in excludedPermissionIds },
                                vendorOverrides = feat.vendorOverrides.mapValues { (_, perms) ->
                                    perms.filter { it !in excludedPermissionIds }
                                }
                            )
                        }
                    }
                catalog.copy(
                    permissions = filteredPermissions,
                    features = filteredFeatures
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not load the feature catalog from assets/$fileName; continuing with an empty catalog", e)
            FeatureCatalog(schemaVersion = 1, permissions = emptyMap(), features = emptyMap())
        }
    }

    fun parse(inputStream: InputStream, strings: StringResolver = StringResolver.Literal): FeatureCatalog {
        val jsonString = inputStream.bufferedReader().use { it.readText() }
        return parse(jsonString, strings)
    }

    /**
     * Resolves the catalog's user-facing text (D-04).
     *
     * Every title and description in `features_config.json` was written in Spanish, so the setup
     * wizard and the permission screens -- the ones a caregiver reads while setting the phone up
     * -- could not be translated at all, whatever the device language. A JSON entry may now name a
     * string resource instead of carrying the text, and the literal remains as the fallback for a
     * configuration pushed from outside the app, which has no resources to name.
     */
    fun interface StringResolver {
        /** The text for a resource name, or null when there is no such resource. */
        fun resolve(resourceName: String): String?

        companion object {
            /** No resources available: entries must carry their own literals. */
            val Literal = StringResolver { null }

            fun of(context: Context) = StringResolver { name ->
                val id = context.resources.getIdentifier(name, "string", context.packageName)
                if (id != 0) context.getString(id) else null
            }
        }
    }

    /**
     * The text for a UX field: the named resource if it resolves, else the literal, else [orElse].
     */
    private fun JSONObject.uxText(
        literalKey: String,
        resourceKey: String,
        strings: StringResolver,
        orElse: String
    ): String {
        val resourceName = optNullableString(resourceKey)
        val fromResources = resourceName?.let { strings.resolve(it) }
        return fromResources ?: optString(literalKey, orElse).ifBlank { orElse }
    }

    fun parse(jsonString: String, strings: StringResolver = StringResolver.Literal): FeatureCatalog {
        val root = JSONObject(jsonString)
        val schemaVersion = root.optInt("schemaVersion", 1)

        val permissionsMap = mutableMapOf<String, PermissionDefinition>()
        val permissionsArray = root.optJSONArray("permissions") ?: JSONArray()
        for (i in 0 until permissionsArray.length()) {
            val pObj = permissionsArray.getJSONObject(i)
            val id = pObj.getString("id")
            val typeStr = pObj.optString("type", "RUNTIME")
            val type = try {
                PermissionType.valueOf(typeStr)
            } catch (e: Exception) {
                PermissionType.RUNTIME
            }

            val manifestPermission = pObj.optNullableString("manifestPermission")
            val fallbackPermission = pObj.optNullableString("fallbackManifestPermission")
            val roleName = pObj.optNullableString("roleName")

            val specialTypeStr = pObj.optString("specialType", "NONE")
            val specialType = try {
                SpecialAccessType.valueOf(specialTypeStr)
            } catch (e: Exception) {
                SpecialAccessType.NONE
            }

            val vendor = pObj.optNullableString("vendor")
            val minSdk = pObj.optInt("minSdk", 23)
            val maxSdk = pObj.optInt("maxSdk", 999)

            val uxObj = pObj.optJSONObject("ux")
            val ux = if (uxObj != null) {
                val tRes = uxObj.optNullableString("titleRes")
                val dRes = uxObj.optNullableString("descriptionRes")
                val fTitle = uxObj.optString("title", id).ifBlank { id }
                val fDesc = uxObj.optString("description", "")
                val resolvedTitle = tRes?.let { strings.resolve(it) } ?: fTitle
                val resolvedDesc = dRes?.let { strings.resolve(it) } ?: fDesc
                PermissionUx(
                    title = resolvedTitle,
                    description = resolvedDesc,
                    icon = uxObj.optString("icon", "Settings"),
                    titleRes = tRes,
                    descriptionRes = dRes,
                    fallbackTitle = fTitle,
                    fallbackDescription = fDesc
                )
            } else {
                PermissionUx(title = id, description = "", icon = "Settings")
            }

            permissionsMap[id] = PermissionDefinition(
                id = id,
                type = type,
                manifestPermission = manifestPermission,
                fallbackManifestPermission = fallbackPermission,
                roleName = roleName,
                specialType = specialType,
                vendor = vendor,
                minSdk = minSdk,
                maxSdk = maxSdk,
                ux = ux
            )
        }

        val featuresMap = mutableMapOf<String, FeatureDefinition>()
        val featuresArray = root.optJSONArray("features") ?: JSONArray()
        for (i in 0 until featuresArray.length()) {
            val fObj = featuresArray.getJSONObject(i)
            val id = fObj.getString("id")
            val category = fObj.optString("category", "OPTIONAL")
            val enabledByDefault = fObj.optBoolean("enabledByDefault", true)

            val reqPerms = mutableListOf<String>()
            val reqArray = fObj.optJSONArray("requiredPermissions") ?: JSONArray()
            for (j in 0 until reqArray.length()) {
                reqPerms.add(reqArray.getString(j))
            }

            val vendorOverrides = mutableMapOf<String, List<String>>()
            val overridesObj = fObj.optJSONObject("vendorOverrides")
            if (overridesObj != null) {
                val keys = overridesObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val arr = overridesObj.optJSONArray(key) ?: JSONArray()
                    val list = mutableListOf<String>()
                    for (k in 0 until arr.length()) {
                        list.add(arr.getString(k))
                    }
                    vendorOverrides[key] = list
                }
            }

            val uxObj = fObj.optJSONObject("uxMetadata")
            val ux = if (uxObj != null) {
                val tRes = uxObj.optNullableString("titleRes")
                val dRes = uxObj.optNullableString("descriptionRes")
                val fTitle = uxObj.optString("title", id).ifBlank { id }
                val fDesc = uxObj.optString("description", "")
                val resolvedTitle = tRes?.let { strings.resolve(it) } ?: fTitle
                val resolvedDesc = dRes?.let { strings.resolve(it) } ?: fDesc
                FeatureUxMetadata(
                    title = resolvedTitle,
                    description = resolvedDesc,
                    animationAssetId = uxObj.optString("animationAssetId", ""),
                    iconName = uxObj.optString("iconName", "Settings"),
                    titleRes = tRes,
                    descriptionRes = dRes,
                    fallbackTitle = fTitle,
                    fallbackDescription = fDesc
                )
            } else {
                FeatureUxMetadata(title = id, description = "", animationAssetId = "", iconName = "Settings")
            }

            val constraints = mutableListOf<String>()
            val constArray = fObj.optJSONArray("constraints") ?: JSONArray()
            for (c in 0 until constArray.length()) {
                constraints.add(constArray.getString(c))
            }

            featuresMap[id] = FeatureDefinition(
                id = id,
                category = category,
                enabledByDefault = enabledByDefault,
                requiredPermissions = reqPerms,
                vendorOverrides = vendorOverrides,
                uxMetadata = ux,
                constraints = constraints,
                tier = FeatureTier.parse(fObj.optNullableString("tier"))
            )
        }

        return FeatureCatalog(schemaVersion, permissionsMap, featuresMap)
    }

    private fun JSONObject.optNullableString(name: String): String? {
        if (!has(name) || isNull(name)) return null
        val value = optString(name)
        return if (value.isBlank() || value == "null") null else value
    }
}
