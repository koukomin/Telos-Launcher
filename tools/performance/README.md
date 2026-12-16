<!-- coderabbit-ai-generated:v1 -->

# Performance tools

`collect_drawer_sample.py` captures Android graphics frame statistics and process memory around a timed, user-driven drawer scroll. Select an exact ADB device serial, an installed Telos package and a new output directory. Run once before and once after a change on the same device with comparable settings. The tool resets the selected package’s graphics counters and does not install or launch an app. See the launcher performance guide for the command.