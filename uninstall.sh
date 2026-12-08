(
  until [ "$(getprop sys.boot_completed)" = "1" ]; do
      sleep 2
  done

  until [ -d "/sdcard/Android" ]; do
      sleep 2
  done

  work_dir="/sdcard/Android/sxppya"
  legacy_dir="/sdcard/Android/Clash"

  # 旧路径残留一并清理(配置优先从新路径备份)
  if [ -d "$work_dir" ] || [ -d "$legacy_dir" ]; then
    backup_dir="/sdcard/Android/sxppya卸载备份-[$(date +%Y.%m.%d-%H.%M)]"
    mkdir -p "$backup_dir"

    if [ -f "$work_dir/config.yaml" ]; then
      cp "$work_dir/config.yaml" "$backup_dir/config.yaml" 2>/dev/null
    elif [ -f "$work_dir/Clash配置.yaml" ]; then
      cp "$work_dir/Clash配置.yaml" "$backup_dir/config.yaml" 2>/dev/null
    elif [ -f "$legacy_dir/Clash配置.yaml" ]; then
      cp "$legacy_dir/Clash配置.yaml" "$backup_dir/config.yaml" 2>/dev/null
    fi

    echo "此目录为卸载后配置备份，欢迎下次使用" > "$backup_dir/说明.txt"

    rm -rf "$work_dir" "$legacy_dir"
  fi
) &
