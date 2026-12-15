#!/system/bin/sh
MODDIR=${0%/*}
APP=com.nitrozone.space
until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 5; done
sleep 10

# reset anything left over from before reboot (wm size override survives reboot!)
sh "$MODDIR/bin/nz" off >/dev/null 2>&1

# install / update bundled APK
if [ -f "$MODDIR/apk/NitroZone.apk" ]; then
  sum=$(md5sum "$MODDIR/apk/NitroZone.apk" | cut -d' ' -f1)
  old=$(cat /data/adb/nitrozone/apk.md5 2>/dev/null)
  if [ "$sum" != "$old" ] || ! pm list packages | grep -q "package:$APP\$"; then
    cp "$MODDIR/apk/NitroZone.apk" /data/local/tmp/nz.apk
    chmod 644 /data/local/tmp/nz.apk
    if pm install -r /data/local/tmp/nz.apk >/dev/null 2>&1; then
      echo "$sum" > /data/adb/nitrozone/apk.md5
      rm -f /data/adb/nitrozone/apk.install.err
    else
      echo "APK update failed; existing app kept" > /data/adb/nitrozone/apk.install.err
    fi
    rm -f /data/local/tmp/nz.apk
  fi
fi
if pm list packages | grep -q "package:$APP\$"; then
  appops set "$APP" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1
  pm grant "$APP" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
  cmd deviceidle whitelist +"$APP" >/dev/null 2>&1
fi

pid=$(cat /data/adb/nitrozone/run/nzd.pid 2>/dev/null)
if [ -z "$pid" ] || [ ! -d "/proc/$pid" ]; then
  nohup sh "$MODDIR/bin/nzd" >/dev/null 2>&1 &
fi

# start overlay service
ov=$(grep '^overlay=' /data/adb/nitrozone/config 2>/dev/null | cut -d= -f2)
if [ "$ov" != 0 ] && pm list packages | grep -q "package:$APP\$"; then
  am start-foreground-service -n "$APP/.OverlayService" >/dev/null 2>&1
fi
