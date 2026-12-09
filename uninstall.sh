(
  until [ "$(getprop sys.boot_completed)" = "1" ]; do
      sleep 2
  done

  until [ -d "/sdcard/Android" ]; do
      sleep 2
  done

  work_dir="/sdcard/Android/Clash"
  legacy_dir="/sdcard/Android/sxppya"

  # 旧路径残留一并清理(配置优先从新路径备份)
  if [ -d "$work_dir" ] || [ -d "$legacy_dir" ]; then
    backup_dir="/sdcard/Android/Clash卸载备份-[$(date +%Y.%m.%d-%H.%M)]"
    mkdir -p "$backup_dir"

    if [ -f "$work_dir/Clash配置.yaml" ]; then
      cp "$work_dir/Clash配置.yaml" "$backup_dir/Clash配置.yaml" 2>/dev/null
    elif [ -f "$legacy_dir/config.yaml" ]; then
      cp "$legacy_dir/config.yaml" "$backup_dir/Clash配置.yaml" 2>/dev/null
    fi

    # 网络匹配规则与配置同属用户数据, 一并备份(重装时 customize 恢复)
    if [ -f "$work_dir/network-match.rules" ]; then
      cp "$work_dir/network-match.rules" "$backup_dir/network-match.rules" 2>/dev/null
    elif [ -f "$legacy_dir/network-match.rules" ]; then
      cp "$legacy_dir/network-match.rules" "$backup_dir/network-match.rules" 2>/dev/null
    fi

    echo "此目录为卸载后配置备份，欢迎下次使用" > "$backup_dir/说明.txt"

    rm -rf "$work_dir" "$legacy_dir"
  fi
) &
