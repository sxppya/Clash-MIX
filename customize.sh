SKIPUNZIP=1

# sxppya eBPF installer
# 原则: 更新永不覆盖用户已填好的配置; 新模板单独放一份供对照合并。

sdcard_work="/sdcard/Android/sxppya"
legacy_work="/sdcard/Android/Clash"
sdcard_parent="/sdcard/Android"
config_name="config.yaml"
template_name="config.yaml.新模板"

fail() {
  ui_print "🟥$1"
  abort "$1" 2>/dev/null
  exit 1
}

# ---------- 解压与完整性检查 ----------
[ -n "$ZIPFILE" ] && [ -f "$ZIPFILE" ] || fail "安装包不存在"
[ -n "$MODPATH" ] || fail "MODPATH 为空"

unzip -o "$ZIPFILE" -x 'META-INF/*' -d "$MODPATH" >&2 || fail "解压失败"

[ -f "$MODPATH/Proxy/sxppya.core" ] || fail "模块包缺少 Proxy/sxppya.core"
[ -f "$MODPATH/files/$config_name" ] || fail "模块包缺少 files/$config_name"
[ -f "$MODPATH/module.prop" ] || fail "模块包缺少 module.prop"

# ---------- 旧路径迁移: Android/Clash -> Android/sxppya ----------
if [ -d "$legacy_work" ]; then
  if [ ! -e "$sdcard_work" ]; then
    mv "$legacy_work" "$sdcard_work" 2>/dev/null && ui_print "🟩已迁移旧目录 Android/Clash -> Android/sxppya"
  else
    [ -s "$sdcard_work/$config_name" ] || cp -af "$legacy_work/$config_name" "$sdcard_work/$config_name" 2>/dev/null
    cp -af "$legacy_work/内核日志.txt" "$sdcard_work/" 2>/dev/null
    cp -af "$legacy_work/旧内核日志备份.txt" "$sdcard_work/" 2>/dev/null
    rm -rf "$legacy_work"
    ui_print "🟩已合并并移除旧目录 Android/Clash"
  fi
fi
# 旧配置文件名迁移: Clash配置.yaml -> config.yaml
if [ -f "$sdcard_work/Clash配置.yaml" ] && [ ! -f "$sdcard_work/$config_name" ]; then
  mv "$sdcard_work/Clash配置.yaml" "$sdcard_work/$config_name"
  ui_print "🟩已迁移配置文件 Clash配置.yaml -> config.yaml"
fi
rm -f "$sdcard_work/Clash配置.yaml.新模板"
for old_backup in "$sdcard_parent"/Clash卸载备份-*; do
  [ -d "$old_backup" ] || continue
  mv "$old_backup" "$sdcard_parent/sxppya卸载备份-${old_backup##*Clash卸载备份-}" 2>/dev/null
done

# ---------- 判断安装模式 ----------
backup_dir="$(ls -dt "$sdcard_parent"/sxppya卸载备份-* 2>/dev/null | head -n 1)"

if [ -s "$sdcard_work/$config_name" ]; then
  install_mode="update"
  old_config="$sdcard_work/$config_name"
elif [ -n "$backup_dir" ] && [ -s "$backup_dir/Clash配置.yaml" ] && [ ! -s "$backup_dir/$config_name" ]; then
  mv "$backup_dir/Clash配置.yaml" "$backup_dir/$config_name"
  install_mode="restore"
  old_config="$backup_dir/$config_name"
elif [ -n "$backup_dir" ] && [ -s "$backup_dir/$config_name" ]; then
  install_mode="restore"
  old_config="$backup_dir/$config_name"
else
  install_mode="fresh"
  old_config=""
fi

# ---------- 准备 sdcard 目录(保留日志,不整目录删除) ----------
mkdir -p "$sdcard_work" || fail "无法创建 $sdcard_work"

# 资料/工具等附带文件随包更新; 配置单独处理
for item in "$MODPATH/files"/*; do
  [ -e "$item" ] || continue
  case "$(basename "$item")" in
    "$config_name") continue ;;
  esac
  cp -af "$item" "$sdcard_work/" 2>/dev/null
done

case "$install_mode" in
  update|restore)
    # 先备份当前配置(带时间戳),再原样保留为生效配置
    stamp="$(date +%Y%m%d-%H%M%S 2>/dev/null)"
    [ -n "$stamp" ] && cp -af "$old_config" "$sdcard_work/配置备份-$stamp.yaml" 2>/dev/null

    if [ "$install_mode" = "restore" ]; then
      cp -af "$old_config" "$sdcard_work/$config_name" || fail "恢复卸载备份配置失败"
      ui_print "🟩已从卸载备份恢复配置: $(basename "$backup_dir")"
    else
      ui_print "🟩更新安装: 保留你现有的 config.yaml(订阅链接不动)"
    fi

    # 新包模板单独放一份,和现有配置不同才提示对照合并
    if cmp -s "$MODPATH/files/$config_name" "$sdcard_work/$config_name"; then
      rm -f "$sdcard_work/$template_name"
      ui_print "🟩新包配置模板与现有配置一致"
    else
      cp -af "$MODPATH/files/$config_name" "$sdcard_work/$template_name"
      ui_print "🟨新包配置模板已放到 [内部存储/Android/sxppya/$template_name]"
      ui_print "🟨需要新功能时对照合并,不要直接覆盖(会丢订阅链接)"
    fi
    ;;
  fresh)
    cp -af "$MODPATH/files/$config_name" "$sdcard_work/$config_name" || fail "写入默认配置失败"
    ui_print "🟨全新安装: 请填写订阅链接后重启"
    ui_print "🟨[内部存储/Android/sxppya/$config_name]"
    ;;
esac

rm -rf "$MODPATH/files"

# ---------- 订阅占位提醒 ----------
if grep -q "订阅链接" "$sdcard_work/$config_name" 2>/dev/null; then
  ui_print "🟨配置里还有未填写的订阅占位(订阅链接1/2),填好再重启"
fi

# ---------- 软链接与运行目录 ----------
mkdir -p "$MODPATH/Proxy/rules" "$MODPATH/Proxy/proxies" "$MODPATH/Proxy/dashboard"
ln -sf "$sdcard_work/$config_name" "$MODPATH/Proxy/config.yaml"

# KernelSU/APatch 模块 WebUI 入口(内置 WebUI; 9090/ui 用配置里下载的 dashboard)
if [ "$KSU" = true ] || [ "$KERNELPATCH" = true ]; then
  if [ -d "$MODPATH/Proxy/WebUI" ]; then
    ln -sf /data/adb/modules/sxppya/Proxy/WebUI "$MODPATH/webroot"
  fi
fi

# ---------- 权限 ----------
# 目录 755、普通文件 644、可执行文件 755; 不再无脑 777
find "$MODPATH" -type d -exec chmod 755 {} \; 2>/dev/null
find "$MODPATH" -type f -exec chmod 644 {} \; 2>/dev/null
chmod 755 "$MODPATH/Proxy/sxppya.core" \
          "$MODPATH/action.sh" \
          "$MODPATH/service.sh" \
          "$MODPATH/uninstall.sh" \
          "$MODPATH/Scripts/sxppya.service" \
          "$MODPATH/Scripts/sxppya.inotify" \
          "$MODPATH/Scripts/sxppya.mode" 2>/dev/null

if [ -d /data/adb/modules/Clash ]; then
  touch /data/adb/modules/Clash/disable 2>/dev/null
  ui_print "🟨检测到旧模块(id=Clash),已禁用;重启后请在模块管理器里卸载它"
fi
ui_print "🟩sxppya 安装完成,重启后生效"
ui_print "🟩面板: http://127.0.0.1:9090/ui"
ui_print "🟨注意: 不要与 BoxProxy 的 eBPF 同时开启"
