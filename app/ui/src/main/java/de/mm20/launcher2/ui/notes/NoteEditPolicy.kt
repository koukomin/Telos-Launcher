package de.mm20.launcher2.ui.notes

internal fun noteToSaveOnClose(draft: Note?, changed: Boolean): Note? = draft.takeIf { changed }

/** An archive action should only change the archive flag of the latest eligible note. */
internal fun archiveChange(current: Note, expectedArchived: Boolean, archived: Boolean): Note? =
    current.takeIf { !it.trashed && it.archived == expectedArchived && it.archived != archived }
        ?.copy(archived = archived)
