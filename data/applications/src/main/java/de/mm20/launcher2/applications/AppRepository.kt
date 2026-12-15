package de.mm20.launcher2.applications

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import de.mm20.launcher2.ktx.getSerialNumber
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.preferences.freeze.FreezeSettings
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.profiles.ProfileManager
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.ResultScore
import de.mm20.launcher2.search.SearchableRepository
import de.mm20.launcher2.search.StringNormalizer
import de.mm20.launcher2.search.VirtualAppProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import de.mm20.launcher2.coroutines.TelosDispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

interface AppRepository : SearchableRepository<Application> {
    fun findOne(
        packageName: String,
        user: UserHandle,
    ): Flow<Application?>

    fun findMany(): Flow<ImmutableList<Application>>

    /**
     * One-shot scan for launchable activities that [findMany] skips because they have no icon
     * resource at all (see the `iconResource == 0` check in `getApplications`) - background
     * components and some system services resolve a MAIN/LAUNCHER activity but were never meant
     * to show up in an app list. Freeze Manager's "apps without icon" toggle needs to reach these
     * too, since anything with an activity can still be suspended/disabled like any other app.
     */
    suspend fun findIconlessApps(): List<Application>
}

internal class AppRepositoryImpl(
    private val context: Context,
    private val profileManager: ProfileManager,
    private val stringNormalizer: StringNormalizer,
    private val freezeSettings: FreezeSettings,
    private val commsSettings: de.mm20.launcher2.preferences.comms.CommsSettings,
    private val virtualAppProviders: List<VirtualAppProvider> = emptyList(),
) : AppRepository {
    private val scope = CoroutineScope(TelosDispatchers.Disk + Job())

    private val launcherApps =
        context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

    private val installedApps = MutableStateFlow<List<LauncherApp>>(emptyList())

    // All users, including OEM dual/clone profiles that stay unlocked but are not work/private.
    private val profiles = profileManager.profiles

    private val mutex = Mutex()

    init {
        launcherApps.registerCallback(object : LauncherApps.Callback() {
            override fun onPackagesUnavailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean
            ) {
                scope.launch {
                    mutex.withLock {
                        val apps = installedApps.value.toMutableList()
                        apps.removeAll { packageNames.contains(it.componentName.packageName) && it.user == user }
                        installedApps.value = apps
                    }
                }
            }

            override fun onPackageChanged(packageName: String, user: UserHandle) {
                scope.launch {
                    mutex.withLock {
                        val apps = installedApps.value.toMutableList()
                        apps.removeAll { packageName == it.componentName.packageName && it.user == user }
                        apps.addAll(getApplications(packageName, user))
                        installedApps.value = apps
                    }
                }
            }

            override fun onPackagesAvailable(
                packageNames: Array<out String>,
                user: UserHandle,
                replacing: Boolean
            ) {
                scope.launch {
                    mutex.withLock {
                        val apps = installedApps.value.toMutableList()
                        for (packageName in packageNames) {
                            apps.addAll(getApplications(packageName, user))
                        }
                        installedApps.value = apps
                    }
                }
            }

            override fun onPackageAdded(packageName: String, user: UserHandle) {
                scope.launch {
                    mutex.withLock {
                        val apps = installedApps.value.toMutableList()
                        apps.addAll(getApplications(packageName, user))
                        installedApps.value = apps
                    }
                }
            }

            override fun onPackageRemoved(packageName: String, user: UserHandle) {
                scope.launch {
                    mutex.withLock {
                        val apps = installedApps.value.toMutableList()
                        apps.removeAll { packageName == it.componentName.packageName && it.user == user }
                        installedApps.value = apps

                    }
                }
            }

            override fun onShortcutsChanged(
                packageName: String,
                shortcuts: MutableList<ShortcutInfo>,
                user: UserHandle
            ) {
                onPackageChanged(packageName, user)
            }

            override fun onPackagesSuspended(packageNames: Array<out String>?, user: UserHandle?) {
                packageNames ?: return
                scope.launch {
                    mutex.withLock {
                        val apps = installedApps.value.toMutableList()
                        apps.replaceAll {
                            if (packageNames.contains(it.componentName.packageName) && it.user == user) {
                                it.copy(isSuspended = true)
                            } else {
                                it
                            }
                        }
                        installedApps.value = apps
                    }
                }
            }

            override fun onPackagesUnsuspended(
                packageNames: Array<out String>?,
                user: UserHandle?
            ) {
                packageNames ?: return
                scope.launch {
                    mutex.withLock {
                        val apps = installedApps.value.toMutableList()
                        apps.replaceAll {
                            if (packageNames.contains(it.componentName.packageName) && it.user == user) {
                                it.copy(isSuspended = false)
                            } else {
                                it
                            }
                        }
                        installedApps.value = apps
                    }
                }
            }

        }, Handler(Looper.getMainLooper()))
        scope.launch {
            profiles.runningFold<List<Profile>, Pair<List<Profile>?, List<Profile>?>>(null to null) { acc, value ->
                acc.second to value
            }.collectLatest { (prev, curr) ->
                if (curr == null) return@collectLatest
                if (prev == null) {
                    curr.forEach { addProfile(it) }
                } else {
                    val added = curr - prev
                    val removed = prev - curr
                    added.forEach { addProfile(it) }
                    removed.forEach { removeProfile(it) }
                }
            }
        }
    }

    private suspend fun addProfile(profile: Profile) {
        mutex.withLock {
            val apps = installedApps.value.toMutableList()
            apps.addAll(getApplications(null, profile.userHandle))
            installedApps.value = apps
        }
    }

    private fun removeProfile(profile: Profile) {
        scope.launch {
            mutex.withLock {
                val apps = installedApps.value.toMutableList()
                apps.removeAll { it.user == profile.userHandle }
                installedApps.value = apps
            }
        }
    }

    private suspend fun getApplications(
        packageName: String?,
        userHandle: UserHandle,
        includeIconless: Boolean = false,
    ): List<LauncherApp> {
        if (packageName == context.packageName && !context.packageName.endsWith(".debug")) return emptyList()

        val apps = mutableListOf<LauncherApp>()
        val seenPackages = mutableSetOf<String>()
        val seenComponents = mutableSetOf<ComponentName>()

        // 1. Query LauncherApps directly for the specific profile/userHandle.
        // This is multi-user and profile aware (Dual Apps, Work Profiles, Private Space).
        val activityList = try {
            launcherApps.getActivityList(packageName, userHandle)
        } catch (e: Exception) {
            emptyList()
        }

        for (info in activityList) {
            val pkg = info.applicationInfo.packageName
            if (pkg == context.packageName && !context.packageName.endsWith(".debug")) continue

            // Dedupe by component, not package: a package can expose several launcher activities
            if (!seenComponents.add(info.componentName)) continue

            val app = LauncherApp(context, info)
            apps.add(app)
            seenPackages.add(pkg)
        }
        collapseIconAliases(apps)

        // 2. Only for the primary user, query PackageManager for disabled/frozen components
        // whose LauncherActivityInfo is null because they were disabled via pm disable.
        if (userHandle == Process.myUserHandle()) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            if (packageName != null) intent.`package` = packageName

            val flags = PackageManager.MATCH_DISABLED_COMPONENTS or
                    PackageManager.MATCH_DIRECT_BOOT_AWARE or
                    PackageManager.MATCH_DIRECT_BOOT_UNAWARE

            val allActivities = try {
                if (isAtLeastApiLevel(33)) {
                    pm.queryIntentActivities(
                        intent,
                        PackageManager.ResolveInfoFlags.of(flags.toLong())
                    )
                } else {
                    pm.queryIntentActivities(intent, flags)
                }
            } catch (e: Exception) {
                emptyList()
            }

            val previousComponents = installedApps.value.filter { it.user == userHandle }
                .map { it.componentName.flattenToString() }.toSet()
            val orderedActivities = orderFrozenLaunchers(allActivities, previousComponents,
                key = { row -> row.activityInfo?.let { ComponentName(it.packageName, it.name).flattenToString() }.orEmpty() },
                enabled = { it.activityInfo?.enabled == true })
            for (resolveInfo in orderedActivities) {
                val activityInfo = resolveInfo.activityInfo ?: continue
                val pkg = activityInfo.packageName
                
                if (pkg in seenPackages) continue
                if (pkg == context.packageName && !context.packageName.endsWith(".debug")) continue

                val compName = ComponentName(pkg, activityInfo.name)
                val label = resolveInfo.loadLabel(pm).toString()
                if (label.isEmpty()) continue
                if (!includeIconless && resolveInfo.iconResource == 0 && activityInfo.applicationInfo.icon == 0) continue

                val isAppEnabled = activityInfo.applicationInfo.enabled
                val isActivityEnabled = activityInfo.enabled
                val isSuspended = (activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SUSPENDED) != 0

                apps.add(
                    LauncherApp(
                        componentName = compName,
                        label = label,
                        user = userHandle,
                        launcherActivityInfo = null,
                        applicationInfo = activityInfo.applicationInfo,
                        versionName = LauncherApp.getPackageVersionName(context, pkg),
                        isSuspended = isSuspended || !isAppEnabled || !isActivityEnabled,
                        userSerialNumber = userHandle.getSerialNumber(context),
                        searchAliases = LauncherApp.extraSearchLabels(
                            context,
                            activityInfo.applicationInfo,
                            label,
                            activityInfo.labelRes,
                        ),
                        disabledActivityInfo = activityInfo,
                    )
                )
                seenPackages.add(pkg)
            }
        }

        return apps
    }


    private fun getApplication(
        launcherActivityInfo: LauncherActivityInfo
    ): LauncherApp? {
        if (launcherActivityInfo.applicationInfo.packageName == context.packageName && !context.packageName.endsWith(
                ".debug"
            )
        ) return null
        return LauncherApp(context, launcherActivityInfo)
    }

    /** Packages with several launcher aliases keep the one Android currently resolves. */
    private fun collapseIconAliases(apps: MutableList<LauncherApp>) {
        if (apps.size < 2) return
        val pm = context.packageManager
        val grouped = apps.groupBy { it.user to it.componentName.packageName }
        val keep = HashSet<Pair<UserHandle, ComponentName>>()
        for ((key, group) in grouped) {
            if (group.size == 1) {
                keep += group[0].user to group[0].componentName
                continue
            }
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(key.second)
            val resolved = runCatching { pm.resolveActivity(intent, 0)?.activityInfo }.getOrNull()
            val resolvedName = resolved?.let { ComponentName(it.packageName, it.name) }
            val match = group.firstOrNull { it.componentName == resolvedName } ?: group.first()
            keep += match.user to match.componentName
        }
        apps.removeAll { (it.user to it.componentName) !in keep }
    }

    override fun findOne(
        packageName: String,
        user: UserHandle,
    ): Flow<Application?> {
        return installedApps.map {
            it.firstOrNull {
                it.componentName.packageName == packageName && it.user == user
            }
        }
    }

    override fun findMany(): Flow<ImmutableList<Application>> {
        val virtualApps = virtualAppProviders.flatMap { it.getVirtualApps() }
        // Telos apps that were removed in the Store are left out until they are installed again
        return kotlinx.coroutines.flow.combine(installedApps, commsSettings.disabledVirtualApps) { apps, disabled ->
            (virtualApps.filter { it.key !in disabled } + apps).toImmutableList()
        }
    }

    override suspend fun findIconlessApps(): List<Application> = withContext(TelosDispatchers.Disk) {
        val existing = installedApps.value.map { it.componentName.packageName to it.user }.toSet()
        val pm = context.packageManager
        profiles.first().flatMap { profile ->
            // MATCH_UNINSTALLED_PACKAGES is required to see packages hidden via
            // DevicePolicyManager.setApplicationHidden (the Icebox/Island freeze mechanism) -
            // without it they're excluded just like truly uninstalled packages. Filter back down
            // to FLAG_INSTALLED so we don't surface stale data-only leftovers as noise.
            pm.getInstalledApplications(PackageManager.GET_META_DATA or PackageManager.MATCH_UNINSTALLED_PACKAGES).mapNotNull { appInfo ->
                if (appInfo.packageName == context.packageName) return@mapNotNull null
                if ((appInfo.flags and ApplicationInfo.FLAG_INSTALLED) == 0) return@mapNotNull null
                if ((appInfo.packageName to profile.userHandle) in existing) return@mapNotNull null

                val label = appInfo.loadLabel(pm).toString()
                if (label.isEmpty()) return@mapNotNull null

                val launchClassName = pm.getLaunchIntentForPackage(appInfo.packageName)?.component?.className ?: ""

                LauncherApp(
                    componentName = ComponentName(appInfo.packageName, launchClassName),
                    label = label,
                    user = profile.userHandle,
                    launcherActivityInfo = null,
                    applicationInfo = appInfo,
                    versionName = LauncherApp.getPackageVersionName(context, appInfo.packageName),
                    isSuspended = (appInfo.flags and ApplicationInfo.FLAG_SUSPENDED) != 0 || !appInfo.enabled,
                    userSerialNumber = profile.userHandle.getSerialNumber(context),
                    searchAliases = LauncherApp.extraSearchLabels(context, appInfo, label),
                    disabledActivityInfo = null,
                )
            }
        }
    }

    override fun search(query: String, allowNetwork: Boolean): Flow<ImmutableList<Application>> {
        return kotlinx.coroutines.flow.combine(installedApps, commsSettings.disabledVirtualApps) { apps, disabled -> apps to disabled }.map { (apps, disabled) ->
            withContext(Dispatchers.Default) {
                val appResults = mutableListOf<Application>()
                
                val virtualApps = virtualAppProviders.flatMap { it.getVirtualApps() }.filter { it.key !in disabled }

                if (query.isEmpty()) {
                    appResults.addAll(apps)
                    appResults.addAll(virtualApps)
                } else {
                    // INVARIANT: both installed and virtual apps use the same folded raw query.
                    val normalizerId = stringNormalizer.id
                    val normalizedQuery = stringNormalizer.normalize(query)
                    val foldedQuery = de.mm20.launcher2.search.GreekFold.fold(query)
                    val appQuery = AppSearchScorer(query, normalizedQuery)
                    val virtualQuery = ResultScore.prepare(normalizedQuery)
                    apps.mapNotNullTo(appResults) { app ->
                        val cachedLabel = app.cachedNormalizerResult
                        val labelStr = if (cachedLabel?.first == normalizerId) {
                            cachedLabel.second
                        } else {
                            stringNormalizer.normalize(app.label).also {
                                app.cachedNormalizerResult = normalizerId to it
                            }
                        }
                        val keywords = (app.keywords + de.mm20.launcher2.search.TelosAppKeywords.forKey(app.key)).map { stringNormalizer.normalize(it) }
                        val aliases = app.searchAliases.map { stringNormalizer.normalize(it) }
                        val score = appQuery.score(
                            primary = listOf(labelStr) + aliases,
                            secondary = keywords
                        )
                        if (score.score < ResultScore.MATCH_THRESHOLD &&
                            !(foldedQuery.length >= 2 && (
                                de.mm20.launcher2.search.GreekFold.matches(app.label, foldedQuery) ||
                                    aliases.any { de.mm20.launcher2.search.GreekFold.matches(it, foldedQuery) } ||
                                    keywords.any { de.mm20.launcher2.search.GreekFold.matches(it, foldedQuery) }
                                ))
                        ) return@mapNotNullTo null
                        app.copy(
                            score = score
                        )
                    }

                    val componentName = ComponentName.unflattenFromString(query)
                    getActivityByComponentName(componentName)?.let { appResults.add(it) }

                    // Also search virtual apps
                    virtualApps.forEach { vApp ->
                        // Central aliases also cover providers introduced without their own keywords.
                        val aliases = (vApp.keywords + de.mm20.launcher2.search.TelosAppKeywords.forKey(vApp.key)).distinct()
                        val score = virtualQuery.score(
                            primaryFields = listOf(stringNormalizer.normalize(vApp.label)) +
                                aliases.map { stringNormalizer.normalize(it) }
                        )
                        if (score.score >= ResultScore.MATCH_THRESHOLD) {
                            appResults.add(
                                (vApp as? de.mm20.launcher2.search.VirtualApplication)
                                    ?.withSearchMatch(query, score) ?: vApp
                            )
                        } else if (foldedQuery.length >= 2 && (
                                de.mm20.launcher2.search.GreekFold.matches(vApp.label, foldedQuery) ||
                                    aliases.any { de.mm20.launcher2.search.GreekFold.matches(it, foldedQuery) }
                                )
                        ) {
                            // Greek / accent-less / Greeklish spelling ("Τηλέφωνο", "tilefono", "klhseis")
                            appResults.add(
                                (vApp as? de.mm20.launcher2.search.VirtualApplication)
                                    ?.withSearchMatch(query, score) ?: vApp
                            )
                        }
                    }
                }
                appResults.sortByDescending { it.score.score }
                appResults.toImmutableList()
            }
        }
    }

    private fun getActivityByComponentName(componentName: ComponentName?): LauncherApp? {
        componentName ?: return null
        val intent = Intent().setComponent(componentName)
        val lai = launcherApps.resolveActivity(intent, Process.myUserHandle())
        return lai?.let {
            LauncherApp(context, lai)
        }
    }
}
