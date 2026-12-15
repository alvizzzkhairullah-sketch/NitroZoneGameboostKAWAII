#!/system/bin/sh
sh /data/adb/modules/nitrozone/bin/nz off >/dev/null 2>&1
pid=$(cat /data/adb/nitrozone/run/nzd.pid 2>/dev/null)
[ -n "$pid" ] && kill "$pid" 2>/dev/null
rm -rf /data/adb/nitrozone
