<!-- coderabbit-ai-generated:v1 -->

# Performance tools

`collect_drawer_sample.py` captures Android graphics frame statistics and process memory around a timed, user-driven drawer scroll. Select an exact ADB device serial, an installed Telos package and a new output directory. Run once before and once after a change on the same device with comparable settings. The tool resets the selected package’s graphics counters and does not install or launch an app. See the launcher performance guide for the command.
## Baseline profile (device)

`baseline-profile.sh` generates the baseline profile on a connected physical
device with one command, and optionally runs the startup benchmark:

```sh
tools/performance/baseline-profile.sh --benchmark
```

It checks that exactly one authorized device is connected (or uses
`ANDROID_SERIAL`), prints model/API level, runs
`:app:app:generateBaselineProfile`, and shows the resulting diff for review
before commit. Use a physical device with Telos as the default home app, not
an emulator. No profile is generated without a device.
