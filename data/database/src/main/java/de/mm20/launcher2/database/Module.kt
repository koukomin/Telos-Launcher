package de.mm20.launcher2.database
import de.mm20.launcher2.backup.FullSnapshotComponent
import org.koin.core.qualifier.named
import org.koin.dsl.module

val databaseModule = module {
    single { AppDatabase.getInstance(get()) }
    factory<FullSnapshotComponent>(named<RoomFullSnapshot>()) { RoomFullSnapshot(get()) }
}