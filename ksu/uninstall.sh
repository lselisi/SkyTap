#!/system/bin/sh
STATEDIR=/data/adb/skytap
if [ -f "$STATEDIR/service.pid" ]; then
    kill "$(cat "$STATEDIR/service.pid" 2>/dev/null)" 2>/dev/null
fi
pkill -f 'skytapd' 2>/dev/null
rm -rf "$STATEDIR"
