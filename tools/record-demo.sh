#!/usr/bin/env bash
# Records the guided DemoTour on the running emulator and converts it to docs-friendly formats.
set -u
adb shell rm -f /sdcard/demo.mp4
adb shell screenrecord --bit-rate 6000000 --size 720x1600 --time-limit 175 /sdcard/demo.mp4 &
REC=$!
sleep 1
./gradlew connectedMockDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.workmate.app.DemoTour --stacktrace
STATUS=$?
sleep 2
adb shell pkill -INT screenrecord || true
wait $REC 2>/dev/null || true
sleep 3
mkdir -p results/demo
adb pull /sdcard/demo.mp4 results/demo/workmate-demo.mp4 || true
if [ -f results/demo/workmate-demo.mp4 ]; then
  ffmpeg -loglevel error -y -i results/demo/workmate-demo.mp4 -t 45 -vf "fps=10,scale=320:-1:flags=lanczos,split[a][b];[a]palettegen[p];[b][p]paletteuse" results/demo/workmate-demo.gif || true
  ls -la results/demo
fi
exit $STATUS
