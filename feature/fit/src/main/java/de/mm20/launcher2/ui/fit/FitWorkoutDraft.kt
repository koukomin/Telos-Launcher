package de.mm20.launcher2.ui.fit

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
internal data class FitDraftSet(val name: String, val reps: String, val kg: String, val done: Boolean = false, val moveKey: String? = null)

@Serializable
internal data class FitWorkoutDraft(
    val id: String,
    val routine: FitRoutine,
    val startedAt: Long,
    val sets: List<FitDraftSet>,
    val restSeconds: Int = 60,
    val restUntil: Long = 0,
) {
    companion object {
        fun start(routine: FitRoutine, history: List<FitTraining>, now: Long = System.currentTimeMillis()): FitWorkoutDraft {
            val sets = routine.moves.flatMap { move ->
                val previous = FitPlanningCodec.previousSets(history, move.name, move.moveKey)
                List(move.sets) { index ->
                    val old = previous.getOrNull(index)
                    FitDraftSet(move.name, (if (move.moveKey == null) old?.reps ?: move.reps else move.reps).toString(), FitServing.display(old?.kg ?: move.kg), moveKey = move.moveKey)
                }
            }
            return FitWorkoutDraft(UUID.randomUUID().toString(), routine, now, sets, restSeconds = if (routine.moves.any { it.moveKey != null }) 120 else 60)
        }
    }
}

internal object FitWorkoutDraftStore {
    private const val KEY = "active_workout_draft"
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(draft: FitWorkoutDraft): String = json.encodeToString(FitWorkoutDraft.serializer(), draft)
    fun decode(raw: String?): FitWorkoutDraft? = runCatching {
        requireNotNull(raw)
        require(raw.length <= 100_000)
        json.decodeFromString(FitWorkoutDraft.serializer(), raw).also { draft ->
            require(draft.id.isNotBlank() && draft.id.length <= 300 && FitPlanningCodec.validRoutine(draft.routine))
            require(draft.startedAt > 0 && draft.sets.size in 1..200 && draft.restSeconds in 1..120)
            require(draft.restUntil in 0..(draft.startedAt + 8L * 24 * 60 * 60 * 1000))
            require(draft.sets.all { it.name.isNotBlank() && it.name.length <= 160 && it.reps.length <= 12 &&
                it.kg.length <= 12 && (it.moveKey == null || (it.moveKey.isNotBlank() && it.moveKey.length <= 64)) })
        }
    }.getOrNull()

    fun load(context: Context): FitWorkoutDraft? = decode(FitDiary.prefs(context).getString(KEY, null))
    fun save(context: Context, draft: FitWorkoutDraft) {
        FitDiary.prefs(context).edit().putString(KEY, encode(draft)).apply()
    }
    fun clear(context: Context, expectedId: String) {
        if (load(context)?.id == expectedId) FitDiary.prefs(context).edit().remove(KEY).apply()
    }
}
