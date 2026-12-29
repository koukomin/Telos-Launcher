---
files:
  - "app/ui/**/*.kt"
  - "libs/appops-next/**/*.kt"
  - "ui-kmp/**/*.kt"
  - "!**/src/test/**"
  - "!**/src/androidTest/**"
  - "!**/src/commonTest/**"
---

# Lazy list keys must be unique for every possible list content

Every `key = { ... }` passed to `items`, `itemsIndexed` or `item` in a
`LazyColumn`, `LazyRow`, `LazyVerticalGrid` or other lazy layout must produce a
different value for every element that can appear in the same list at the same
time. Compose throws `IllegalArgumentException: Key ... was already used` when
two items share a key, and on the home screen that crashes the launcher.

This has crashed Telos several times: Recents keyed tasks by `packageName`
while one app had several tasks, Freeze Desk keyed rows by package while the
same package existed in the personal and a cloned/work profile, and the sidebar
and Store "Telos apps" grids received the same virtual app twice.

Flag a change when a key is built from a field that is not unique in the data
it lists, in particular:

- `packageName` / `pkg` alone for apps, tasks, notifications or freeze rows, when
  the same package can occur for several Android users/profiles, activities,
  tasks or shortcuts;
- a display `label`, title or URL alone when two entries can share it;
- a key for items merged from several sources (favorites + suggestions, several
  add-ons, catalogs or repositories) that does not include the source;
- a header or fixed `item(key = ...)` whose key can equal one of the data item
  keys in the same list;
- a list whose elements are now a different type or come from a new source,
  while the key lambda still assumes the old uniqueness.

A key is fine when it combines the fields that identify the element, such as
profile/user + package (+ activity or task id), or add-on base URL + type + id.
Removing duplicates with `distinctBy { it.key }` is fine only when entries with
the same key really are the same item; otherwise it hides real entries. Avoid
keys from the item position (`key = { idx, _ -> idx }` or `list.indexOf(it)`):
when items are inserted, removed or reordered the position now points at a
different element, so remembered state, scroll position and animations attach
to the wrong row. `list.indexOf(it)` is also a linear search per item (O(n²)
for the whole list) and returns the first match, so equal elements get the
same key.

Incorrect:

```kotlin
items(tasks, key = { it.packageName }) { task -> ... }
items(apps, key = { "${it.packageName}_${apps.indexOf(it)}" }) { app -> ... }
```

Correct:

```kotlin
items(tasks, key = { "${it.packageName}:${it.className}:${it.time}" }) { task -> ... }
items(apps, key = { it.rowKey }) { app -> ... } // rowKey = profile + package
private fun rowKey(a: Addon, c: AddonCatalog) = "${a.baseUrl}|${c.type}|${c.id}"
```
