#!/system/bin/sh
SKIPUNZIP=0
ui_print "- Nitro Zone: game performance"
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm_recursive "$MODPATH/bin" 0 0 0755 0755
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
[ -d "$MODPATH/apk" ] && set_perm_recursive "$MODPATH/apk" 0 0 0755 0644
mkdir -p /data/adb/nitrozone
ui_print "- Selesai. Reboot, lalu buka app Nitro Zone."
ui_print "- App Nitro Zone akan terpasang otomatis setelah reboot."
