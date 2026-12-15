#!/system/bin/sh
# Nitro Zone - core library

MODDIR=${NZ_MODDIR:-/data/adb/modules/nitrozone}
DATA=${NZ_DATA:-/data/adb/nitrozone}
RUN=$DATA/run
ORIG=$DATA/orig
CFG=$DATA/config
GAMES=$DATA/games.list
GC=$DATA/games
PLAY=$DATA/play
WL=$DATA/whitelist
APP=com.nitrozone.space
export PATH=$PATH:/data/adb/magisk:/data/adb/ksu/bin:/data/adb/ap/bin

mkdir -p "$RUN" "$ORIG" "$GC" "$PLAY"
[ -f "$CFG" ] || printf 'auto=1\nmode=extreme\ndnd=1\nclean_on_start=0\noverlay=1\n' > "$CFG"
[ -f "$GAMES" ] || cp "$MODDIR/games.default" "$GAMES" 2>/dev/null
touch "$WL" "$GAMES"

# ---------- config ----------
cfg_get() { grep "^$1=" "$CFG" 2>/dev/null | tail -n1 | cut -d= -f2-; }
cfg_set() {
  grep -v "^$1=" "$CFG" > "$CFG.t" 2>/dev/null
  echo "$1=$2" >> "$CFG.t"
  mv "$CFG.t" "$CFG"
}

# per-game config: gget PKG KEY DEFAULT / gset PKG KEY VALUE
gget() {
  v=$(grep "^$2=" "$GC/$1.conf" 2>/dev/null | tail -n1 | cut -d= -f2-)
  if [ -n "$v" ]; then echo "$v"; else echo "$3"; fi
}
gset() {
  f=$GC/$1.conf
  touch "$f"
  grep -v "^$2=" "$f" > "$f.t" 2>/dev/null
  echo "$2=$3" >> "$f.t"
  mv "$f.t" "$f"
}
gcfg_print() {
  dm=$(cfg_get mode); case $dm in powersave|balance|extreme|performance|adaptive) ;; *) dm=extreme;; esac
  printf 'mode=%s\ndnd=%s\nscale=%s\nfps=%s\ngov=%s\nangle=%s\nclean=%s\n' \
    "$(gget "$1" mode "$dm")" "$(gget "$1" dnd "$(cfg_get dnd)")" "$(gget "$1" scale 100)" \
    "$(gget "$1" fps 0)" "$(gget "$1" gov "")" "$(gget "$1" angle 0)" "$(gget "$1" clean "$(cfg_get clean_on_start)")"
}

# ---------- safe sysfs write (remembers original value, locks file, tracks wanted value) ----------
w() {
  [ -e "$1" ] || return 1
  k=$(echo "$1" | tr '/' '_')
  if [ ! -f "$ORIG/$k" ]; then
    o=$(cat "$1" 2>/dev/null) || return 1
    printf '%s' "$o" > "$ORIG/$k"
    echo "$1" > "$ORIG/$k.path"
    stat -c %a "$1" > "$ORIG/$k.mode" 2>/dev/null
  fi
  chmod 644 "$1" 2>/dev/null
  e=$( { echo "$2" > "$1"; } 2>&1 )
  [ -n "$e" ] && echo "$1 <- $2 : $e" >> "$RUN/werr"
  chmod 444 "$1" 2>/dev/null
  mkdir -p "$RUN/want"
  printf '%s\n%s\n' "$1" "$2" > "$RUN/want/$k"
}

restore_all() {
  rm -rf "$RUN/want"
  ppm_unlock
  for pass in 1 2; do
    for pf in "$ORIG"/*.path; do
      [ -f "$pf" ] || continue
      f=$(cat "$pf")
      o=${pf%.path}
      chmod 644 "$f" 2>/dev/null
      cat "$o" > "$f" 2>/dev/null
      if [ "$pass" = 2 ]; then
        md=$(cat "$o.mode" 2>/dev/null)
        [ -n "$md" ] && chmod "$md" "$f" 2>/dev/null
      fi
    done
  done
  rm -f "$ORIG"/* 2>/dev/null
  ppm_unlock
  cpu_refresh
  if [ -f "$RUN/mtk_gpu" ]; then
    echo 0 > /proc/gpufreq/gpufreq_opp_freq 2>/dev/null
    rm -f "$RUN/mtk_gpu"
  fi
  thermal_on
}

# re-apply wanted values if something (perf HAL, thermal, vendor daemon) overwrote them
enforce() {
  [ -f "$RUN/mode" ] || return
  for wf in "$RUN/want"/*; do
    [ -f "$wf" ] || continue
    { read -r ef; read -r ev; } < "$wf"
    ec=$(cat "$ef" 2>/dev/null)
    if [ "$ec" != "$ev" ]; then
      chmod 644 "$ef" 2>/dev/null
      echo "$ev" > "$ef" 2>/dev/null
      chmod 444 "$ef" 2>/dev/null
    fi
  done
}

# ---------- helpers ----------
maxof() { m=0; for x in "$@"; do case $x in ''|*[!0-9]*) continue;; esac; [ "$x" -gt "$m" ] && m=$x; done; echo $m; }
snap() {
  t=$1; shift; best=""
  for f in "$@"; do
    case $f in ''|*[!0-9]*) continue;; esac
    if [ "$f" -ge "$t" ]; then
      if [ -z "$best" ] || [ "$f" -lt "$best" ]; then best=$f; fi
    fi
  done
  if [ -n "$best" ]; then echo "$best"; else maxof "$@"; fi
}
snapdown() {
  t=$1; shift; best=0
  for f in "$@"; do
    case $f in ''|*[!0-9]*) continue;; esac
    if [ "$f" -le "$t" ] && [ "$f" -gt "$best" ]; then best=$f; fi
  done
  if [ "$best" -gt 0 ]; then echo "$best"; else echo "$t"; fi
}
tomhz() {
  case $1 in ''|*[!0-9]*) echo 0; return;; esac
  if [ "$1" -gt 10000000 ]; then echo $(($1/1000000))
  elif [ "$1" -gt 10000 ]; then echo $(($1/1000))
  else echo "$1"; fi
}

# ---------- CPU ----------
cpu_apply() {
  for p in /sys/devices/system/cpu/cpufreq/policy*; do
    [ -d "$p" ] || continue
    mx=$(cat "$p/cpuinfo_max_freq" 2>/dev/null) || continue
    fl=$(cat "$p/scaling_available_frequencies" 2>/dev/null)
    case $1 in
      extreme)
        w "$p/scaling_governor" performance
        w "$p/scaling_max_freq" "$mx"
        w "$p/scaling_min_freq" "$mx" ;;
      powersave)
        w "$p/scaling_max_freq" "$(snapdown $((mx*65/100)) $fl)" ;;
      *)
        mn=$(snap $((mx*6/10)) $fl)
        [ -n "$mn" ] || mn=$mx
        w "$p/scaling_max_freq" "$mx"
        w "$p/scaling_min_freq" "$mn" ;;
    esac
  done
}

# re-write current min/max so cpufreq drops any stale clamp (PPM etc.)
cpu_refresh() {
  for p in /sys/devices/system/cpu/cpufreq/policy*; do
    [ -d "$p" ] || continue
    mx=$(cat "$p/scaling_max_freq" 2>/dev/null); mn=$(cat "$p/scaling_min_freq" 2>/dev/null)
    [ -n "$mx" ] && echo "$mx" > "$p/scaling_max_freq" 2>/dev/null
    [ -n "$mn" ] && echo "$mn" > "$p/scaling_min_freq" 2>/dev/null
  done
}
gov_apply() {
  for p in /sys/devices/system/cpu/cpufreq/policy*; do
    [ -d "$p" ] || continue
    case " $(cat "$p/scaling_available_governors" 2>/dev/null) " in
      *" $1 "*) w "$p/scaling_governor" "$1" ;;
    esac
  done
}

ppm_lock() {
  d=/proc/ppm/policy
  [ -w "$d/userlimit_min_cpu_freq" ] || return
  i=0
  for p in /sys/devices/system/cpu/cpufreq/policy*; do
    mx=$(cat "$p/cpuinfo_max_freq" 2>/dev/null)
    echo "$i $mx" > "$d/userlimit_max_cpu_freq" 2>/dev/null
    echo "$i $mx" > "$d/userlimit_min_cpu_freq" 2>/dev/null
    i=$((i+1))
  done
  touch "$RUN/ppm.on"
}
ppm_unlock() {
  d=/proc/ppm/policy
  [ -w "$d/userlimit_min_cpu_freq" ] || return
  n=$(ls -d /sys/devices/system/cpu/cpufreq/policy* 2>/dev/null | wc -l); i=0
  while [ "$i" -lt "$n" ]; do
    echo "$i -1" > "$d/userlimit_min_cpu_freq" 2>/dev/null
    echo "$i -1" > "$d/userlimit_max_cpu_freq" 2>/dev/null
    i=$((i+1))
  done
  rm -f "$RUN/ppm.on"
}
cpu_extra() {
  for c in /sys/devices/system/cpu/cpu[0-9]*; do
    [ -e "$c/core_ctl/enable" ] && w "$c/core_ctl/enable" 0
    [ -e "$c/online" ] && w "$c/online" 1
  done
  mp=/sys/module/msm_performance/parameters
  if [ -e "$mp/cpu_min_freq" ]; then
    ms=""
    for p in /sys/devices/system/cpu/cpufreq/policy*; do
      mx=$(cat "$p/cpuinfo_max_freq" 2>/dev/null)
      for c in $(cat "$p/related_cpus" 2>/dev/null); do ms="$ms $c:$mx"; done
    done
    w "$mp/cpu_max_freq" "${ms# }"
    w "$mp/cpu_min_freq" "${ms# }"
  fi
  ppm_lock
}

# ---------- GPU ----------
gpu_apply() {
  m=$1
  K=/sys/class/kgsl/kgsl-3d0
  if [ -d "$K" ]; then
    fl=$(cat "$K/gpu_available_frequencies" 2>/dev/null)
    mx=$(maxof $fl)
    [ "$mx" -gt 0 ] || mx=$(cat "$K/max_gpuclk" 2>/dev/null)
    case $m in
      powersave) w "$K/devfreq/max_freq" "$(snapdown $((mx*65/100)) $fl)" ;;
      extreme)
        w "$K/devfreq/max_freq" "$mx"
        w "$K/devfreq/min_freq" "$mx"
        w "$K/devfreq/governor" performance
        w "$K/max_pwrlevel" 0
        w "$K/min_pwrlevel" 0
        w "$K/force_clk_on" 1
        w "$K/force_bus_on" 1
        w "$K/force_rail_on" 1
        w "$K/idle_timer" 10000 ;;
      *)
        w "$K/devfreq/max_freq" "$mx"
        w "$K/devfreq/min_freq" "$(snap $((mx*6/10)) $fl)" ;;
    esac
  fi
  for d in /sys/class/devfreq/*; do
    [ -d "$d" ] || continue
    n=$(basename "$d")
    case "$n" in *gpu*|*mali*|*g3d*|*kgsl*|*pvr*|*bifrost*|*midgard*) ;; *) continue;; esac
    fl=$(cat "$d/available_frequencies" 2>/dev/null)
    mx=$(maxof $fl)
    [ "$mx" -gt 0 ] || continue
    case $m in
      powersave) w "$d/max_freq" "$(snapdown $((mx*65/100)) $fl)" ;;
      extreme) w "$d/max_freq" "$mx"; w "$d/min_freq" "$mx"; w "$d/governor" performance ;;
      *) w "$d/max_freq" "$mx"; w "$d/min_freq" "$(snap $((mx*6/10)) $fl)" ;;
    esac
  done
  if [ "$m" = extreme ]; then
    w /sys/class/misc/mali0/device/power_policy always_on
    if [ -r /proc/gpufreq/gpufreq_opp_dump ] && [ -w /proc/gpufreq/gpufreq_opp_freq ]; then
      f=$(sed -n 's/.*freq *= *\([0-9][0-9]*\).*/\1/p' /proc/gpufreq/gpufreq_opp_dump | head -n1)
      if [ -n "$f" ]; then echo "$f" > /proc/gpufreq/gpufreq_opp_freq 2>/dev/null && touch "$RUN/mtk_gpu"; fi
    fi
  fi
}

# modes: powersave | balance | extreme | performance (legacy)
apply_mode() {
  requested=$1
  case $requested in powersave|balance|extreme|performance|adaptive) ;; *) return 1;; esac
  effective=$requested
  if [ "$requested" = adaptive ]; then
    ct=$(cpu_temp); gt=$(gpu_temp); hottest=$(maxof "$ct" "$gt")
    if [ "$hottest" -le 0 ]; then effective=balance
    elif [ "$hottest" -ge 75 ]; then effective=powersave
    elif [ "$hottest" -ge 60 ]; then effective=balance
    else effective=performance
    fi
  fi
  restore_all
  : > "$RUN/werr"
  case $effective in
    balance) ;;
    *) cpu_apply "$effective"; gpu_apply "$effective" ;;
  esac
  [ "$effective" = extreme ] && cpu_extra
  echo "$requested" > "$RUN/mode"
  echo "$effective" > "$RUN/effective_mode"
}

# Restore any thermal state left by a previous module version. New sessions
# never disable thermal services, thermal zones, or power/thermal policies.
ppm_pol_on() {
  [ -f "$RUN/ppm.pol" ] || return
  while read -r i; do [ -n "$i" ] && echo "$i 1" > /proc/ppm/policy_status 2>/dev/null; done < "$RUN/ppm.pol"
  rm -f "$RUN/ppm.pol"
}
thermal_on() {
  ppm_pol_on
  if [ -f "$RUN/thermal.svc" ]; then
    while read -r s; do [ -n "$s" ] && start "$s" 2>/dev/null; done < "$RUN/thermal.svc"
    rm -f "$RUN/thermal.svc"
  fi
}

# ---------- resolution / refresh rate / ANGLE (applied at game launch only) ----------
res_apply() {
  s=$1
  case $s in ''|*[!0-9]*) return;; esac
  [ "$s" -lt 100 ] || return
  sz=$(wm size 2>/dev/null | sed -n 's/Physical size: //p' | head -n1)
  d=$(wm density 2>/dev/null | sed -n 's/Physical density: //p' | head -n1)
  W=${sz%x*}; H=${sz#*x}
  case $W$H$d in *[!0-9]*|'') return;; esac
  nw=$((W*s/100/2*2)); nh=$((H*s/100/2*2)); nd=$((d*s/100))
  wm size "${nw}x${nh}" 2>/dev/null
  wm density "$nd" 2>/dev/null
  touch "$RUN/res.on"
}
res_reset() {
  [ -f "$RUN/res.on" ] || return
  wm size reset 2>/dev/null
  wm density reset 2>/dev/null
  rm -f "$RUN/res.on"
}

_sget() { v=$(settings get "$1" "$2" 2>/dev/null); case $v in ''|null) echo null;; *) echo "$v";; esac; }
_srestore() { if [ "$3" = null ]; then settings delete "$1" "$2" >/dev/null 2>&1; else settings put "$1" "$2" "$3" >/dev/null 2>&1; fi; }

fps_apply() {
  v=$1
  case $v in ''|*[!0-9]*) return;; esac
  [ "$v" -gt 0 ] || return
  [ -f "$RUN/rr.prev" ] || echo "$(_sget system peak_refresh_rate)|$(_sget system min_refresh_rate)" > "$RUN/rr.prev"
  settings put system peak_refresh_rate "$v" >/dev/null 2>&1
  settings put system min_refresh_rate "$v" >/dev/null 2>&1
}
fps_reset() {
  [ -f "$RUN/rr.prev" ] || return
  p=$(cat "$RUN/rr.prev")
  _srestore system peak_refresh_rate "${p%%|*}"
  _srestore system min_refresh_rate "${p#*|}"
  rm -f "$RUN/rr.prev"
}

angle_pkg() { pm list packages 2>/dev/null | grep -i angle | head -n1 | cut -d: -f2; }
angle_check() {
  lib=no
  for f in /system/lib64/libGLESv2_angle.so /vendor/lib64/egl/libGLESv2_angle.so /system/lib64/egl/libGLESv2_angle.so /system/lib/libGLESv2_angle.so; do
    [ -e "$f" ] && lib=yes
  done
  ap=$(angle_pkg)
  echo "pkg=${ap:-none} prop=$(getprop ro.gfx.angle.supported) lib=$lib"
}
angle_apply() {
  ap=$(angle_pkg)
  [ -f "$RUN/angle.prev" ] || echo "$(_sget global angle_gl_driver_selection_pkgs)|$(_sget global angle_gl_driver_selection_values)|$(_sget global angle_debug_package)" > "$RUN/angle.prev"
  settings put global angle_gl_driver_selection_pkgs "$1" >/dev/null 2>&1
  settings put global angle_gl_driver_selection_values angle >/dev/null 2>&1
  [ -n "$ap" ] && settings put global angle_debug_package "$ap" >/dev/null 2>&1
}
angle_reset() {
  [ -f "$RUN/angle.prev" ] || return
  p=$(cat "$RUN/angle.prev")
  a1=${p%%|*}; r=${p#*|}; a2=${r%%|*}
  case $r in *"|"*) a3=${r#*|};; *) a3=null;; esac
  _srestore global angle_gl_driver_selection_pkgs "$a1"
  _srestore global angle_gl_driver_selection_values "$a2"
  _srestore global angle_debug_package "$a3"
  rm -f "$RUN/angle.prev"
}
angle_debug() {
  echo "check: $(angle_check)"
  echo "selection_pkgs=$(settings get global angle_gl_driver_selection_pkgs) values=$(settings get global angle_gl_driver_selection_values) debug_pkg=$(settings get global angle_debug_package) all_angle=$(settings get global angle_gl_driver_all_angle)"
  echo "angle packages: $(pm list packages 2>/dev/null | grep -i angle | tr '\n' ' ')"
  echo "gles props: $(getprop ro.hardware.egl) | vulkan=$(getprop ro.hardware.vulkan)"
  echo "--- dumpsys gpu (head)"
  dumpsys gpu 2>&1 | head -12
  echo "--- logcat angle"
  logcat -d 2>/dev/null | grep -i -E 'angle|GraphicsEnvironment' | tail -8
}

device_info() {
  policies=$(ls -d /sys/devices/system/cpu/cpufreq/policy* 2>/dev/null | wc -l | tr -d ' ')
  gov=$(cat /sys/devices/system/cpu/cpufreq/policy0/scaling_available_governors 2>/dev/null)
  [ -n "$gov" ] || gov=$(cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors 2>/dev/null)
  kgsl=no; [ -d /sys/class/kgsl/kgsl-3d0 ] && kgsl=yes
  devfreq=$(ls /sys/class/devfreq 2>/dev/null | grep -i -E 'gpu|mali|g3d|kgsl|pvr|bifrost|midgard' | tr '\n' ' ')
  zones=$(ls -d /sys/class/thermal/thermal_zone* 2>/dev/null | wc -l | tr -d ' ')
  echo "soc=$(getprop ro.soc.model)"
  echo "board=$(getprop ro.board.platform)"
  echo "hardware=$(getprop ro.hardware)"
  echo "android_sdk=$(getprop ro.build.version.sdk)"
  echo "cpu_policy_count=${policies:-0}"
  echo "cpu_governors=${gov:-unavailable}"
  echo "kgsl_gpu=${kgsl}"
  echo "gpu_devfreq=${devfreq:-unavailable}"
  echo "thermal_sensor_count=${zones:-0}"
  echo "angle=$(angle_check)"
  echo "active_mode=$(cat "$RUN/mode" 2>/dev/null || echo off)"
  echo "effective_mode=$(cat "$RUN/effective_mode" 2>/dev/null || echo off)"
}

# ---------- DND ----------
dnd_on() {
  [ -f "$RUN/zen.prev" ] || settings get global zen_mode > "$RUN/zen.prev"
  [ -f "$RUN/heads.prev" ] || settings get global heads_up_notifications_enabled > "$RUN/heads.prev"
  cmd notification set_dnd on >/dev/null 2>&1 || settings put global zen_mode 1
  settings put global heads_up_notifications_enabled 0
}
dnd_off() {
  [ -f "$RUN/zen.prev" ] || { cmd notification set_dnd off >/dev/null 2>&1; return; }
  z=$(cat "$RUN/zen.prev")
  case $z in 1|2|3) settings put global zen_mode "$z";;
    *) cmd notification set_dnd off >/dev/null 2>&1 || settings put global zen_mode 0;; esac
  h=$(cat "$RUN/heads.prev" 2>/dev/null)
  case $h in 0|1) settings put global heads_up_notifications_enabled "$h";; *) settings put global heads_up_notifications_enabled 1;; esac
  rm -f "$RUN/zen.prev" "$RUN/heads.prev"
}
dnd_state() { z=$(settings get global zen_mode 2>/dev/null); case $z in 1|2|3) echo 1;; *) echo 0;; esac; }

# ---------- foreground app ----------
fg_pkg() {
  p=$(dumpsys window 2>/dev/null | grep mCurrentFocus | grep -v null | head -n1 | sed -n 's/.* \([A-Za-z][A-Za-z0-9_.]*\)\/[^ ]*.*/\1/p')
  if [ -z "$p" ]; then
    p=$(dumpsys activity activities 2>/dev/null | grep -m1 -E 'topResumedActivity|mResumedActivity' | sed -n 's/.* \([A-Za-z][A-Za-z0-9_.]*\)\/[^ ]*.*/\1/p')
  fi
  echo "$p"
}

# ---------- RAM ----------
mem_avail() { v=$(sed -n 's/^MemAvailable: *\([0-9]*\).*/\1/p' /proc/meminfo); echo $((${v:-0}/1024)); }
mem_total() { v=$(sed -n 's/^MemTotal: *\([0-9]*\).*/\1/p' /proc/meminfo); echo $((${v:-0}/1024)); }

clean() {
  b=$(mem_avail)
  fg=$(fg_pkg)
  ime=$(settings get secure default_input_method 2>/dev/null | cut -d/ -f1)
  home=$(cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN 2>/dev/null | tail -n1 | cut -d/ -f1)
  gm=$(cat "$RUN/game" 2>/dev/null)
  k=0
  for p in $(pm list packages -3 2>/dev/null | cut -d: -f2); do
    case " $fg $gm $ime $home $APP com.topjohnwu.magisk me.weishu.kernelsu me.bmax.apatch com.dergoogler.mmrl com.rifsxd.ksunext io.github.a13e300.ksuwebui " in
      *" $p "*) continue;;
    esac
    grep -qx "$p" "$WL" 2>/dev/null && continue
    am force-stop "$p" >/dev/null 2>&1
    k=$((k+1))
  done
  sync
  echo 3 > /proc/sys/vm/drop_caches 2>/dev/null
  sleep 1
  a=$(mem_avail)
  printf '{"killed":%d,"before":%d,"after":%d}\n' "$k" "$b" "$a"
}

# ---------- temps ----------
_t() { v=$1; case $v in ''|*[!0-9]*) echo 0; return;; esac; [ "$v" -gt 1000 ] && v=$((v/1000)); echo "$v"; }
cpu_temp() {
  for z in /sys/class/thermal/thermal_zone*; do
    t=$(cat "$z/type" 2>/dev/null)
    case $t in cpu*|cpuss*|soc_thermal|mtktscpu*|cpu-thermal*|tsens_tz_sensor1|BIG*|big*) _t "$(cat "$z/temp" 2>/dev/null)"; return;; esac
  done; echo 0
}
gpu_temp() {
  for z in /sys/class/thermal/thermal_zone*; do
    t=$(cat "$z/type" 2>/dev/null)
    case $t in gpu*|gpuss*|mtktsgpu*|mali*|GPU*) _t "$(cat "$z/temp" 2>/dev/null)"; return;; esac
  done; echo 0
}

# ---------- FPS ----------
# Method A: SurfaceFlinger --latency (frame timestamps).  Method B: --timestats totalFrames delta.
fps_lat() {
  dumpsys SurfaceFlinger --latency "$1" > "$RUN/lat" 2>/dev/null
  last=0
  { read -r _h
    while read -r a b c; do
      case $b in ''|*[!0-9]*) continue;; esac
      [ "$b" -gt 9000000000000000000 ] && continue
      [ "$b" -gt "$last" ] && last=$b
    done; } < "$RUN/lat"
  if [ "$last" -le 0 ]; then rm -f "$RUN/layer"; echo 0; return; fi
  prev=$(cat "$RUN/lastts" 2>/dev/null)
  echo "$last" > "$RUN/lastts"
  if [ "$last" = "$prev" ]; then echo 0; return; fi
  lim=$((last-1000000000)); n=0
  { read -r _h
    while read -r a b c; do
      case $b in ''|*[!0-9]*) continue;; esac
      [ "$b" -gt 9000000000000000000 ] && continue
      if [ "$b" -gt "$lim" ] && [ "$b" -le "$last" ]; then n=$((n+1)); fi
    done; } < "$RUN/lat"
  echo "$n"
}

fps_ts() {
  pkg=$1
  dumpsys SurfaceFlinger --timestats -enable >/dev/null 2>&1
  dumpsys SurfaceFlinger --timestats -dump -maxlayers 100 > "$RUN/tsdump" 2>/dev/null
  sv=""; any=""; hit=0; kind=0
  while read -r l; do
    case $l in
      layerName*)
        hit=0
        case $l in
          *"$pkg"*)
            case $l in
              *Background*) ;;
              *SurfaceView*) hit=1; kind=1 ;;
              *) hit=1; kind=0 ;;
            esac ;;
        esac ;;
      totalFrames*)
        if [ "$hit" = 1 ]; then
          v=${l#*=}; v=$(echo "$v" | tr -dc '0-9')
          if [ -n "$v" ]; then
            [ -z "$any" ] && any=$v
            if [ "$kind" = 1 ] && [ -z "$sv" ]; then sv=$v; fi
          fi
          hit=0
        fi ;;
    esac
  done < "$RUN/tsdump"
  cur=${sv:-$any}
  [ -n "$cur" ] || { echo 0; return; }
  up=$(cut -d' ' -f1 /proc/uptime)
  cs=${up%.*}${up#*.}
  if [ -f "$RUN/ts.prev" ]; then
    read -r pf pc pk < "$RUN/ts.prev"
    echo "$cur $cs $pkg" > "$RUN/ts.prev"
    if [ "$pk" = "$pkg" ] && [ "$cur" -ge "$pf" ]; then
      dt=$((cs-pc))
      if [ "$dt" -gt 20 ]; then echo $(( (cur-pf)*100/dt )); return; fi
    fi
  else
    echo "$cur $cs $pkg" > "$RUN/ts.prev"
  fi
  echo 0
}

fps_layer() {
  lst=$(dumpsys SurfaceFlinger --list 2>/dev/null | grep -F "$1" | grep -v -i -E 'Background|Bounds|Task=')
  ly=$(echo "$lst" | grep 'SurfaceView' | grep BLAST | head -n1)
  [ -n "$ly" ] || ly=$(echo "$lst" | grep 'SurfaceView' | head -n1)
  [ -n "$ly" ] || ly=$(echo "$lst" | head -n1)
  echo "$ly"
}

fps_of() {
  pkg=$1
  [ -n "$pkg" ] || { echo 0; return; }
  lc=$RUN/layer
  ly=""
  if [ "$(cut -d'|' -f1 "$lc" 2>/dev/null)" = "$pkg" ]; then ly=$(cut -d'|' -f2- "$lc"); fi
  if [ -z "$ly" ]; then
    ly=$(fps_layer "$pkg")
    echo "$pkg|$ly" > "$lc"
  fi
  n=0
  if [ -n "$ly" ]; then n=$(fps_lat "$ly"); fi
  case $n in ''|*[!0-9]*) n=0;; esac
  if [ "$n" -le 0 ]; then
    n2=$(fps_ts "$pkg")
    case $n2 in ''|*[!0-9]*) n2=0;; esac
    [ "$n2" -gt 0 ] && n=$n2
  fi
  echo "$n"
}

fps_debug() {
  pkg=$1
  [ -n "$pkg" ] || pkg=$(cat "$RUN/game" 2>/dev/null)
  [ -n "$pkg" ] || pkg=$(fg_pkg)
  echo "pkg=$pkg  android=$(getprop ro.build.version.release) sdk=$(getprop ro.build.version.sdk)"
  echo "--- layers"
  dumpsys SurfaceFlinger --list 2>&1 | grep -F "$pkg" | head -8
  ly=$(fps_layer "$pkg")
  echo "--- chosen: $ly"
  echo "--- latency (head)"
  dumpsys SurfaceFlinger --latency "$ly" 2>&1 | head -5
  echo "--- timestats"
  dumpsys SurfaceFlinger --timestats -enable 2>&1 | head -2
  sleep 1
  dumpsys SurfaceFlinger --timestats -dump -maxlayers 100 2>&1 | grep -A4 -F "$pkg" | head -14
  echo "--- fps_of: $(fps_of "$pkg")"
}

# ---------- stats (one JSON line) ----------
stats() {
  id=${1:-def}
  wf=$2
  read -r _ u n s i io irq sirq st _ < /proc/stat
  tot=$((u+n+s+i+io+irq+sirq+st)); idle=$((i+io))
  cu=0
  if [ -f "$RUN/cpu.$id" ]; then
    read -r pt pi < "$RUN/cpu.$id"
    dt=$((tot-pt)); di=$((idle-pi))
    [ "$dt" -gt 0 ] && cu=$(( (dt-di)*100/dt ))
  fi
  echo "$tot $idle" > "$RUN/cpu.$id"

  cores=""; cmax=0
  for p in /sys/devices/system/cpu/cpufreq/policy*; do
    c=$(cat "$p/scaling_cur_freq" 2>/dev/null); [ -n "$c" ] || continue
    cores="$cores${cores:+,}$((c/1000))"
    [ "$c" -gt "$cmax" ] && cmax=$c
  done

  gu=-1; gf=0
  K=/sys/class/kgsl/kgsl-3d0
  if [ -d "$K" ]; then
    gu=$(cat "$K/gpu_busy_percentage" 2>/dev/null | tr -dc '0-9')
    if [ -z "$gu" ]; then
      read -r b t < "$K/gpubusy" 2>/dev/null
      if [ "${t:-0}" -gt 0 ] 2>/dev/null; then gu=$((b*100/t)); else gu=0; fi
    fi
    gf=$(tomhz "$(cat "$K/gpuclk" 2>/dev/null)")
  else
    for f in /sys/kernel/ged/hal/gpu_utilization /sys/kernel/gpu/gpu_busy /sys/class/misc/mali0/device/utilisation /sys/devices/platform/*mali*/utilization; do
      [ -r "$f" ] || continue
      gtmp=$(cat "$f" 2>/dev/null)
      v=$(echo "${gtmp%% *}" | tr -dc '0-9')
      [ -n "$v" ] && { gu=$v; break; }
    done
    for d in /sys/class/devfreq/*; do
      case "$(basename "$d")" in *gpu*|*mali*|*g3d*|*pvr*|*bifrost*|*midgard*) gf=$(tomhz "$(cat "$d/cur_freq" 2>/dev/null)"); break;; esac
    done
  fi

  B=/sys/class/power_supply/battery
  cap=$(cat $B/capacity 2>/dev/null); bt=$(cat $B/temp 2>/dev/null); bs=$(cat $B/status 2>/dev/null)
  ma=$(cat $B/current_now 2>/dev/null); mv=$(cat $B/voltage_now 2>/dev/null)
  case $bt in ''|*[!0-9-]*) bt=0;; esac; bt=$((bt/10))
  case $ma in ''|*[!0-9-]*) ma=0;; esac; ma=${ma#-}; [ "$ma" -gt 20000 ] && ma=$((ma/1000))
  case $mv in ''|*[!0-9]*) mv=0;; esac; [ "$mv" -gt 100000 ] && mv=$((mv/1000))

  gov=$(cat /sys/devices/system/cpu/cpufreq/policy0/scaling_governor 2>/dev/null)
  lock=off
  md=$(cat "$RUN/mode" 2>/dev/null)
  if [ "$md" = extreme ]; then
    lt=0; lo=0
    for p in /sys/devices/system/cpu/cpufreq/policy*; do
      lx=$(cat "$p/cpuinfo_max_freq" 2>/dev/null); ln=$(cat "$p/scaling_min_freq" 2>/dev/null)
      lt=$((lt+1)); [ "$lx" = "$ln" ] && lo=$((lo+1))
    done
    if [ "$lt" -gt 0 ] && [ "$lo" = "$lt" ]; then lock=OK; elif [ "$lo" = 0 ]; then lock=FAIL; else lock=PARTIAL; fi
  elif [ -n "$md" ]; then lock=$md
  fi
  pkg=$(fg_pkg)
  fps=0
  if [ "$wf" = fps ] || [ -f "$RUN/mode" ] || grep -qx "$pkg" "$GAMES" 2>/dev/null; then fps=$(fps_of "$pkg"); fi

  printf '{"time":"%s","fps":%s,"pkg":"%s","cpu":%s,"cpu_mhz":%s,"cpu_cores":[%s],"cpu_t":%s,"gpu":%s,"gpu_mhz":%s,"gpu_t":%s,"bat":%s,"bat_t":%s,"bat_ma":%s,"bat_mv":%s,"bat_st":"%s","mem_total":%s,"mem_avail":%s,"mode":"%s","by":"%s","dnd":%s,"auto":%s,"gov":"%s","lock":"%s"}\n' \
    "$(date +%H:%M:%S)" "$fps" "$pkg" "$cu" "$((cmax/1000))" "$cores" "$(cpu_temp)" "$gu" "$gf" "$(gpu_temp)" \
    "${cap:-0}" "$bt" "$ma" "$mv" "${bs:-Unknown}" "$(mem_total)" "$(mem_avail)" \
    "$(cat "$RUN/mode" 2>/dev/null || echo off)" "$(cat "$RUN/by" 2>/dev/null)" "$(dnd_state)" "$(cfg_get auto)" "$gov" "$lock"
}

# ---------- session control ----------
# nz_game_on PKG BY LAUNCH   (BY: auto|launch|manual; LAUNCH=1 also applies resolution/fps/ANGLE)
nz_game_on() {
  pkg=$1; by=${2:-manual}; lnc=${3:-0}
  dm=$(cfg_get mode); case $dm in powersave|balance|extreme|performance|adaptive) ;; *) dm=extreme;; esac
  m=$(gget "$pkg" mode "$dm")
  apply_mode "$m" || return 1
  gv=$(gget "$pkg" gov "")
  [ -n "$gv" ] && gov_apply "$gv"
  echo "$by" > "$RUN/by"; echo "$pkg" > "$RUN/game"; rm -f "$RUN/suppress"
  if [ "$(gget "$pkg" dnd "$(cfg_get dnd)")" = 1 ]; then dnd_on; touch "$RUN/dnd.auto"; fi
  if [ "$(gget "$pkg" clean "$(cfg_get clean_on_start)")" = 1 ]; then clean >/dev/null; fi
  if [ "$lnc" = 1 ]; then
    res_apply "$(gget "$pkg" scale 100)"
    fps_apply "$(gget "$pkg" fps 0)"
    if [ "$(gget "$pkg" angle 0)" = 1 ]; then angle_apply "$pkg"; fi
  fi
}
nz_launch() {
  pkg=$1
  nz_game_on "$pkg" launch 1
  echo $(( $(date +%s) + 25 )) > "$RUN/grace"
  monkey -p "$pkg" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  echo '{"ok":1}'
}
nz_on() {
  m=$1; by=${2:-manual}
  apply_mode "$m" || { echo '{"ok":0}'; return 1; }
  echo "$by" > "$RUN/by"; rm -f "$RUN/suppress"
  if [ "$(cfg_get dnd)" = 1 ]; then dnd_on; touch "$RUN/dnd.auto"; fi
  echo '{"ok":1}'
}
nz_mode() {
  apply_mode "$1" || { echo '{"ok":0}'; return 1; }
  [ -f "$RUN/by" ] || echo manual > "$RUN/by"
  g=$(cat "$RUN/game" 2>/dev/null)
  if [ -n "$g" ]; then gv=$(gget "$g" gov ""); [ -n "$gv" ] && gov_apply "$gv"; fi
  echo '{"ok":1}'
}
nz_off() {
  restore_all
  res_reset; fps_reset; angle_reset
  rm -f "$RUN/mode" "$RUN/effective_mode" "$RUN/by" "$RUN/game"
  if [ -f "$RUN/dnd.auto" ]; then dnd_off; rm -f "$RUN/dnd.auto"; fi
  [ "$1" = manual ] && fg_pkg > "$RUN/suppress"
  echo '{"ok":1}'
}

cpu_debug() {
  echo "soc=$(getprop ro.soc.model) board=$(getprop ro.board.platform) hw=$(getprop ro.hardware) sdk=$(getprop ro.build.version.sdk)"
  echo "selinux=$(getenforce 2>&1) mode=$(cat "$RUN/mode" 2>/dev/null) by=$(cat "$RUN/by" 2>/dev/null)"
  for p in /sys/devices/system/cpu/cpufreq/policy*; do
    echo "== $p cpus=[$(cat "$p/related_cpus" 2>/dev/null)]"
    echo " gov=$(cat "$p/scaling_governor" 2>/dev/null) min=$(cat "$p/scaling_min_freq" 2>/dev/null) max=$(cat "$p/scaling_max_freq" 2>/dev/null) cur=$(cat "$p/scaling_cur_freq" 2>/dev/null) hwmax=$(cat "$p/cpuinfo_max_freq" 2>/dev/null)"
    echo " govs=$(cat "$p/scaling_available_governors" 2>/dev/null)"
    ls -lZ "$p/scaling_governor" 2>&1 | head -1
  done
  p=/sys/devices/system/cpu/cpufreq/policy0
  if [ -e "$p/scaling_governor" ]; then
    og=$(cat "$p/scaling_governor")
    chmod 644 "$p/scaling_governor" 2>/dev/null
    te=$( { echo performance > "$p/scaling_governor"; } 2>&1 )
    echo "write-test governor: err=[$te] now=$(cat "$p/scaling_governor")"
    echo "$og" > "$p/scaling_governor" 2>/dev/null
  fi
  for f in /proc/ppm/policy/userlimit_min_cpu_freq /proc/ppm/policy/userlimit_max_cpu_freq; do [ -r "$f" ] && { echo "--- $f"; cat "$f"; }; done
  [ -r /proc/ppm/policy_status ] && { echo "--- ppm policy_status"; cat /proc/ppm/policy_status; }
  [ -r /proc/cpufreq/cpufreq_oppidx ] && { echo "--- cpufreq_oppidx"; cat /proc/cpufreq/cpufreq_oppidx; }
  echo "ppm=$([ -d /proc/ppm ] && echo yes || echo no) msm_perf=$([ -e /sys/module/msm_performance/parameters/cpu_min_freq ] && echo yes || echo no) core_ctl=$([ -e /sys/devices/system/cpu/cpu0/core_ctl/enable ] && echo yes || echo no)"
  echo "--- write errors from last apply:"
  tail -n 15 "$RUN/werr" 2>/dev/null
  echo "--- running perf/thermal daemons:"
  ps -A 2>/dev/null | grep -i -E 'perf|thermal|joyose|powerhal|power\.hal|migt|oplus|oiface' | head -8
}

# ---------- process liveness (session ends when the game process is gone) ----------
proc_alive() {
  pidof "$1" >/dev/null 2>&1 && return 0
  ps -A 2>/dev/null | grep -q -w -F "$1" && return 0
  return 1
}
proc_tools_ok() {
  pidof system_server >/dev/null 2>&1 && return 0
  ps -A 2>/dev/null | grep -q system_server && return 0
  return 1
}
