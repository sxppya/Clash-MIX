until [ "$(getprop sys.boot_completed)" = "1" ]; do
    sleep 2
done

until [ -d "/sdcard/Android" ]; do
    sleep 2
done
sleep 10
script_path=/data/adb/modules/sxppya/Scripts

$script_path/sxppya.service start
nohup inotifyd "$script_path/sxppya.inotify" "/data/adb/modules/sxppya" >/dev/null 2>&1 &