# Runtime optimization measurements

Measurements use OpenJDK with a 128 MiB Java heap, two warmup runs and the median of five measured runs. They measure synchronous helper execution and JVM thread-allocated bytes, not Android resident memory, startup time or device battery use. Filesystem and CPU conditions affect timing. The before/after transfer runs were executed sequentially.

| Fixture | Before time | After time | Before allocated bytes | After allocated bytes |
| --- | ---: | ---: | ---: | ---: |
| 1,200 identical 1 KiB files, duplicate analysis | 73.24 ms | 31.29 ms | 417,177,080 | 1,189,256 |
| 4,000 files in a depth-16 index | 30.06 ms | 20.40 ms | 19,786,272 | 4,514,368 |
| Move 400 mixed small files | 149.65 ms | 114.53 ms | 264,385,664 | 31,756,168 |
| Search 20,000 mixed Greek/Greeklish/phone/document texts | 142.98 ms | 100.31 ms | 362,592,904 | 252,518,432 |

The analyzer reuses hash/comparison scratch buffers and its digest within each scan. The index tracks hidden ancestry with a bounded depth stack. Transfers reuse scratch buffers and the SHA-256 instance within a sequential operation; publication reuses its ByteBuffer wrapper. Checksums, exclusive destination creation, resume verification and source-retention checks remain in place. No global content cache or buffer shared across concurrent transfers was added.

Standalone fixtures live in `tools/performance/jvm/`. Compile each fixture separately together with its helper source files using the Kotlin JVM compiler, then run its generated `*BenchmarkKt` main class with `-Xmx128m`. Compare the same fixture against the base-revision and candidate helper sources. `ThreadMXBean` allocation reporting is a JVM profiling facility; these fixtures are not Android application code.

Regression coverage includes mixed empty/short/multi-buffer files, pause/resume, changed sources, destination collisions, large duplicate groups, hidden-directory ancestry and cancellation.

Search compiles each query once and reuses its immutable matcher across items, without a global cache. An independent comparison of 800 individual scores across 20 queries and 40 field pairs produced identical results before and after; 45 search tests pass.

For search, compile `SearchBenchmark.kt` with `GreekText.kt` and `TelosSearch.kt`. The fixture compiles the query once per batch (the current matcher API) and asserts a stable score checksum.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6f2fec3f77f6ff7a3d6e3f6665f25701c4a9a7abc1058f47bab9d7d1fd1ee7d9 -->

## Virtual-app frame measurements

`tools/performance/virtual_app_frames.py` summarizes Android `gfxinfo framestats`
for the app process. On a connected Android device, open the app and run:

```sh
python3 tools/performance/virtual_app_frames.py --package com.dimitris.telos.debug --refresh-rate 60 --seconds 20
```

Use the installed package name and the refresh rate actually used by the device.
Add `--serial SERIAL` when more than one device is connected. The capture resets
that package's gfxinfo counters, then asks you to interact with the screen during
the measurement. For example, scroll the same virtual-app list before and after
switching static/live wallpaper and border animation settings. Keep device, build,
display settings, workload, thermal state and duration comparable; warm up first
and repeat each scenario. To analyze a saved dump, use `--input PATH` instead of
`--package`.

The report contains the number of unflagged frames, the frame budget, p50/p95/p99
frame durations and the number above that budget. It excludes flagged frames and
unavailable timestamps. A duration above the selected budget is a comparison
indicator, not proof of a dropped displayed frame. Results from an emulator are
not a substitute for a physical device or a battery measurement. Use Android
energy profiling on physical hardware for battery and thermal comparisons.
Do not commit raw dumps containing device or app data.

<!-- /coderabbit-ai-generated:v1 -->

## Network and playback recovery

TelosVpnService promotes itself immediately in onCreate before resolving controller state. START_STICKY, system VPN intents, package replacement and foreground entry restore persisted active intent; explicit Stop/revoke cancels it. Engine component teardown/startup is serialized; failures get three delayed retries, reset after a stable connection. Tor bootstrap is polled off the main thread and native startup errors are surfaced. Music/video services use network wake mode and WAKE_LOCK. Native torrent download flags must never be null: libtorrent4j ORs them into add_torrent_params unconditionally.
