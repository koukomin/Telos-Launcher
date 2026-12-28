---
files:
  - "data/database/src/main/**/*.kt"
  - "data/database/schemas/**"
  - "data/database/build.gradle.kts"
  - "data/comms/src/main/**/*Database.kt"
  - "data/comms/src/main/**/SecretVaultModels.kt"
---

# Room schema changes need a version bump, a migration and the exported schema

Telos stores user data (favorites, widgets, icon customizations, themes, Store
items, fitness journal, radio/TV lists, blocked numbers, vault) in Room
databases: `AppDatabase` and `FitJournalDatabase` in `data/database`, and
`SpamDatabase`, `TelosVaultDatabase`, `RadioDatabase` and `TvDatabase` in
`data/comms`. Room checks the schema hash on open, so any schema change that
ships without a matching migration either crashes the launcher on update
(`IllegalStateException: Room cannot verify the data integrity` /
`A migration from X to Y was required but not found`) or, with a destructive
fallback, silently deletes the user's data.

CI only compiles `:data:database`; it does not test migrations or compare
schemas. AGENTS.md lists this as a hard guardrail ("Room Database Safety").

When a change adds, removes or renames an `@Entity`, a column, a primary key,
an index or a foreign key, or changes a column type or nullability, the same
change must:

1. increase `version` in that `@Database` annotation by one;
2. add a `Migration(old, new)` that transforms existing data with SQL matching
   the new entity exactly (column names, types, `NOT NULL`, defaults, indices),
   and register it in `.addMigrations(...)` of that database's builder;
3. for `AppDatabase` and `FitJournalDatabase` (`exportSchema = true`), commit
   the new `data/database/schemas/<database class>/<new version>.json`.

Also flag a change that:

- edits an existing `Migration_X_Y` class or existing migration object, or
  rewrites an already committed schema JSON — users have already run them;
- adds `fallbackToDestructiveMigration()` (or uncomments it in
  `AppDatabase`), or a destructive fallback that is not limited to downgrades;
- bumps a version without any migration for the new step, or skips a version;
- adds a `NOT NULL` column with `ALTER TABLE ... ADD COLUMN` and no
  `DEFAULT`, which fails on tables that already have rows. This does not
  apply to a table rebuild (create the new table, `INSERT INTO ... SELECT`,
  drop the old table, rename) whose `SELECT` supplies a non-null value for the
  new column in every copied row, as `Migration_7_8` does with
  `-1 as rainPropability`. Do flag a rebuild that leaves a new `NOT NULL`
  column without a value or copies a column that may hold `NULL` into one.

Incorrect — new column on an entity with no version bump or migration:

```kotlin
@Entity(tableName = "StoreItem")
data class StoreItemEntity(
    @PrimaryKey val id: String,
    // ...
    val pinned: Boolean = false, // new
)
// AppDatabase: version = 35 (unchanged)
```

Correct:

```kotlin
// AppDatabase: version = 36, .addMigrations(..., Migration_34_35(), Migration_35_36())
class Migration_35_36 : Migration(35, 36) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `StoreItem` ADD COLUMN `pinned` INTEGER NOT NULL DEFAULT 0")
    }
}
// plus data/database/schemas/de.mm20.launcher2.database.AppDatabase/36.json
```

A brand-new database starting at `version = 1` needs no migration, but its
later changes do.
