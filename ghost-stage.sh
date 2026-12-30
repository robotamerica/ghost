#!/bin/zsh
mode=${1:-start}
command -v adb >/dev/null || brew install android-platform-tools
adb -d get-state >/dev/null 2>&1 || { print "Plug the Pixel into the Mac with USB debugging on."; exit 1; }
if [[ $mode == log ]]; then
  adb -d shell cat /data/local/tmp/ghost-stage.log | tee ${0:A:h}/ghost-stage.log
  exit
fi
adb -d shell 'pkill -x ghost-stage' 2>/dev/null
[[ $mode == stop ]] && { print "Stopped."; exit; }
apk=$(adb -d shell pm path ca.robotameri.ghost | head -1 | tr -d '\r' | sed 's/^package://')
[[ -n $apk ]] || { print "ghost is not installed on the phone."; exit 1; }
adb -d shell "CLASSPATH=$apk setsid nohup app_process /system/bin --nice-name=ghost-stage ca.robotameri.ghost.Stage >/data/local/tmp/ghost-stage.log 2>&1 </dev/null &"
sleep 3
if adb -d shell 'pidof ghost-stage' >/dev/null; then
  print "ghost stage is running. Unplug and connect the monitor."
else
  print "It did not stay running:"
  adb -d shell cat /data/local/tmp/ghost-stage.log
fi
