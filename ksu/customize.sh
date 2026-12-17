#!/system/bin/sh
SKIPUNZIP=0
ui_print "- SkyTap: installing daemon + embedded LSPosed module"
chmod 0755 "$MODPATH/bin/skytapd"
chmod 0755 "$MODPATH/service.sh"
chmod 0755 "$MODPATH/uninstall.sh"
chmod 0644 "$MODPATH/SkyTap.apk" 2>/dev/null
ui_print "- SkyTap: daemon and module APK installed"
ui_print "- 重启手机后，在 LSPosed 管理器中启用 SkyTap 并勾选「光·遇」作用域"
