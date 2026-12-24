#!/bin/bash
# The app and the system's settings one above the other: tools/checks/split.sh. The app must be running.
set -euo pipefail
task() { adb shell am stack list | grep -oE "taskId=[0-9]+: $1/" | grep -oE '[0-9]+' | head -1; }
adb shell 'am start -a android.settings.SETTINGS >/dev/null; sleep 3; am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n app.petalbook.android/.MainActivity >/dev/null 2>&1; sleep 2'
adb shell "dumpsys activity service SystemUIService WMShell splitscreen moveToSideStage $(task com.android.settings) 1 >/dev/null; sleep 5"
