#!/system/bin/sh
MODDIR=${0%/*}
STATEDIR=/data/adb/skytap
LOG=$STATEDIR/daemon.log
INSTALL_LOG=$STATEDIR/install.log
mkdir -p "$STATEDIR"
chmod 0700 "$STATEDIR"
echo $$ > "$STATEDIR/service.pid"

rotate_log() {
    f=$1
    [ -f "$f" ] || return 0
    size=$(wc -c < "$f" 2>/dev/null)
    if [ "${size:-0}" -gt 262144 ]; then
        mv -f "$f" "$f.old"
    fi
}

ensure_apk() {
    APK="$MODDIR/SkyTap.apk"
    [ -f "$APK" ] || return 0
    WANT=$(tr -d ' \r\n' < "$MODDIR/apk.versionCode" 2>/dev/null)
    [ -n "$WANT" ] || WANT=0
    TMP=/data/local/tmp/skytap-install.apk
    attempt=0
    while true; do
        CUR=$(dumpsys package io.github.lselisi.skytap 2>/dev/null | sed -n 's/.*versionCode=\([0-9][0-9]*\).*/\1/p' | head -n 1)
        if [ -n "$CUR" ] && [ "$CUR" -ge "$WANT" ] 2>/dev/null; then
            rm -f "$TMP"
            return 0
        fi
        boot=$(getprop sys.boot_completed 2>/dev/null | tr -d ' \r\n')
        unlocked=$(getprop sys.user.0.ce_available 2>/dev/null | tr -d ' \r\n')
        if [ "$boot" = "1" ] && [ "$unlocked" = "true" ] && pm path android >/dev/null 2>&1; then
            rotate_log "$INSTALL_LOG"
            attempt=$((attempt + 1))
            echo "[service] $(date) installing embedded APK versionCode=$WANT (installed=${CUR:-none}, attempt=$attempt)" >> "$INSTALL_LOG"
            cp -f "$APK" "$TMP"
            chmod 0644 "$TMP"
            OUT=$(pm install -r -d "$TMP" 2>&1)
            RC=$?
            printf '%s\n' "$OUT" >> "$INSTALL_LOG"
            if [ "$RC" -eq 0 ]; then
                echo "[service] $(date) APK installed versionCode=$WANT" >> "$INSTALL_LOG"
                rm -f "$TMP"
                return 0
            fi
            echo "[service] $(date) APK install failed (attempt=$attempt), retrying in 5s" >> "$INSTALL_LOG"
            rm -f "$TMP"
        fi
        sleep 5
    done
}

( ensure_apk ) &

while true; do
    rotate_log "$LOG"
    if [ -x "$MODDIR/bin/skytapd" ]; then
        "$MODDIR/bin/skytapd" >> "$LOG" 2>&1
        echo "[service] $(date) daemon exited with $?, restarting in 2s" >> "$LOG"
    else
        echo "[service] $(date) daemon binary missing" >> "$LOG"
    fi
    sleep 2
done
