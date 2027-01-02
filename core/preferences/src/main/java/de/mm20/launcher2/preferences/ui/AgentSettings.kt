package de.mm20.launcher2.preferences.ui

import de.mm20.launcher2.preferences.LauncherDataStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class AgentSettings internal constructor(
    private val dataStore: LauncherDataStore,
) {
    val enabled
        get() = dataStore.data.map { it.agents.agentsEnabled }.distinctUntilChanged()

    fun setEnabled(enabled: Boolean) {
        dataStore.update { it.copy(agents = it.agents.copy(agentsEnabled = enabled)) }
    }

    val agentId
        get() = dataStore.data.map { it.agents.agentId }.distinctUntilChanged()

    fun setAgentId(id: String) {
        dataStore.update { it.copy(agents = it.agents.copy(agentId = id)) }
    }

    val transport
        get() = dataStore.data.map { it.agents.agentTransport }.distinctUntilChanged()

    fun setTransport(transport: String) {
        dataStore.update { it.copy(agents = it.agents.copy(agentTransport = transport)) }
    }

    val sendSentences
        get() = dataStore.data.map { it.agents.agentsSendSentences }.distinctUntilChanged()

    fun setSendSentences(send: Boolean) {
        dataStore.update { it.copy(agents = it.agents.copy(agentsSendSentences = send)) }
    }

    val searchBarVoice
        get() = dataStore.data.map { it.agents.searchBarVoice }.distinctUntilChanged()

    fun setSearchBarVoice(enabled: Boolean) {
        dataStore.update { it.copy(agents = it.agents.copy(searchBarVoice = enabled)) }
    }

    // Assistant chooser
    val assistantLastPackage get() = dataStore.data.map { it.agents.assistantLastPackage }.distinctUntilChanged()
    val assistantLastLaunchAt get() = dataStore.data.map { it.agents.assistantLastLaunchAtEpochMs }.distinctUntilChanged()
    val assistantOrder get() = dataStore.data.map { it.agents.assistantOrder }.distinctUntilChanged()
    val assistantPinned get() = dataStore.data.map { it.agents.assistantPinned }.distinctUntilChanged()
    val assistantHidden get() = dataStore.data.map { it.agents.assistantHidden }.distinctUntilChanged()
    val assistantLaunchModes get() = dataStore.data.map { it.agents.assistantLaunchModes }.distinctUntilChanged()
    val assistantDirectLaunchLast get() = dataStore.data.map { it.agents.assistantDirectLaunchLast }.distinctUntilChanged()
    val assistantCustomPackages get() = dataStore.data.map { it.agents.assistantCustomPackages }.distinctUntilChanged()
    val assistantLaunchCounts get() = dataStore.data.map { it.agents.assistantLaunchCounts }.distinctUntilChanged()
    val assistantRecentLaunches get() = dataStore.data.map { it.agents.assistantRecentLaunches }.distinctUntilChanged()

    fun recordAssistantLaunch(packageName: String, atEpochMs: Long) {
        dataStore.update { it.copy(agents = it.agents.copy(
            assistantLastPackage = packageName, assistantLastLaunchAtEpochMs = atEpochMs,
            assistantLaunchCounts = it.agents.assistantLaunchCounts +
                (packageName to ((it.agents.assistantLaunchCounts[packageName] ?: 0) + 1)),
            assistantRecentLaunches = (listOf("$packageName|$atEpochMs") +
                it.agents.assistantRecentLaunches).take(20))) }
    }
    fun setAssistantOrder(order: List<String>) {
        dataStore.update { it.copy(agents = it.agents.copy(assistantOrder = order.distinct())) }
    }
    fun setAssistantPinned(packageName: String, pinned: Boolean) {
        dataStore.update { it.copy(agents = it.agents.copy(assistantPinned =
            if (pinned) it.agents.assistantPinned + packageName else it.agents.assistantPinned - packageName)) }
    }
    fun setAssistantHidden(packageName: String, hidden: Boolean) {
        dataStore.update { it.copy(agents = it.agents.copy(assistantHidden =
            if (hidden) it.agents.assistantHidden + packageName else it.agents.assistantHidden - packageName)) }
    }
    fun setAssistantLaunchMode(packageName: String, mode: String) {
        require(mode in setOf("voice", "assist", "app"))
        dataStore.update { it.copy(agents = it.agents.copy(
            assistantLaunchModes = it.agents.assistantLaunchModes + (packageName to mode))) }
    }
    fun setAssistantCustom(packageName: String, custom: Boolean) {
        dataStore.update { it.copy(agents = it.agents.copy(assistantCustomPackages =
            if (custom) it.agents.assistantCustomPackages + packageName
            else it.agents.assistantCustomPackages - packageName)) }
    }
    /** Replace the whole chooser config (import). */
    fun importAssistantConfig(
        order: List<String>, pinned: Set<String>, hidden: Set<String>,
        modes: Map<String, String>, custom: Set<String>,
    ) {
        dataStore.update { it.copy(agents = it.agents.copy(
            assistantOrder = order.distinct(), assistantPinned = pinned,
            assistantHidden = hidden,
            assistantLaunchModes = modes.filterValues { it in setOf("voice", "assist", "app") },
            assistantCustomPackages = custom,
            // Imported files cannot give advance consent to repeat-gesture direct launch.
            assistantDirectLaunchLast = false)) }
    }
    fun setAssistantDirectLaunchLast(enabled: Boolean) {
        dataStore.update { it.copy(agents = it.agents.copy(assistantDirectLaunchLast = enabled)) }
    }
}
