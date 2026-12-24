set -x
mkdir -p /tmp/out
sudo chmod 666 /dev/kvm
S=$ANDROID_HOME; export PATH=$S/cmdline-tools/latest/bin:$S/platform-tools:$S/emulator:$PATH
IMG="system-images;android-34;default;x86_64"
yes | sdkmanager "$IMG" emulator platform-tools >/dev/null
echo no | avdmanager create avd -n t -k "$IMG" --force
emulator -avd t -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -memory 3072 -no-snapshot -skin 480x800 >/tmp/out/emu.log 2>&1 &
timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
sleep 30
P=com.hmj.twotone
adb shell wm density 240; adb shell settings put system screen_off_timeout 1800000; adb shell svc power stayon true
adb shell input keyevent 82
perms() { for x in READ_CALENDAR READ_CONTACTS CALL_PHONE READ_CALL_LOG READ_MEDIA_AUDIO POST_NOTIFICATIONS; do adb shell pm grant $P android.permission.$x; done
  adb shell cmd notification allow_listener $P/$P.notify.NotificationReader; }
tap() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull -q /sdcard/u.xml /tmp/u.xml
  c=$(python3 - "$1" <<'PY'
import re,sys
s=open('/tmp/u.xml').read()
for m in re.finditer(r'text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s):
    if m[1].strip().lower()==sys.argv[1]:
        print((int(m[2])+int(m[4]))//2,(int(m[3])+int(m[5]))//2); break
PY
); echo "TAP $1 -> $c"; [ -n "$c" ] && adb shell input tap $c; sleep 3; }
measure() {
  sleep 5
  for i in $(seq 12); do adb shell am force-stop $P; sleep 2; adb shell am start -W -n $P/.MainActivity | grep TotalTime | sed "s/^/$1 cold /"; sleep 2; done
  adb shell cmd package compile -m speed-profile -f $P
  sleep 20
  adb shell dumpsys gfxinfo $P reset >/dev/null
  t0=$(adb shell cat /proc/\$\(pidof $P\)/stat | awk '{print $14+$15}')
  sleep 300
  adb shell dumpsys gfxinfo $P | grep "Total frames" | sed "s/^/$1 idle300s /"
  t1=$(adb shell cat /proc/\$\(pidof $P\)/stat | awk '{print $14+$15}')
  echo "$1 idle300s cpu_ticks $((t1-t0))"
  adb shell dumpsys meminfo $P | grep -E "TOTAL PSS|TOTAL  " | head -1 | sed "s/^/$1 mem /"
  # coming home from another app, ten times
  t0=$(adb shell cat /proc/\$\(pidof $P\)/stat | awk '{print $14+$15}')
  for i in $(seq 10); do adb shell am start -a android.settings.SETTINGS >/dev/null; sleep 3; adb shell am start -n $P/.MainActivity >/dev/null; sleep 3; done
  t1=$(adb shell cat /proc/\$\(pidof $P\)/stat | awk '{print $14+$15}')
  echo "$1 return10x cpu_ticks $((t1-t0))"
  adb exec-out screencap -p >/tmp/out/$1-home.png
}
{
adb install /tmp/old.apk; perms; measure old
adb logcat -c
adb install -r /tmp/new.apk; perms; measure new
for s in music notes calendar weather coffee clock books news trains settings apps; do
  adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 2
  tap "$s"; adb exec-out screencap -p >/tmp/out/page-$s.png
done
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT https://en.m.wikipedia.org/wiki/E_Ink -n $P/.MainActivity; sleep 4
adb exec-out screencap -p >/tmp/out/share.png; tap "read it in news"; sleep 10; adb exec-out screencap -p >/tmp/out/article.png
# an app that is installed while home is open shows up
adb shell am force-stop $P
adb shell monkey -p $P -s 7 --throttle 150 --pct-syskeys 0 --ignore-security-exceptions 4000 | tail -5
sleep 3; adb logcat -d >/tmp/out/logcat.txt
grep -cE "FATAL EXCEPTION" /tmp/out/logcat.txt
grep -A25 "FATAL EXCEPTION" /tmp/out/logcat.txt | head -80
} 2>&1 | tee /tmp/out/log.txt
