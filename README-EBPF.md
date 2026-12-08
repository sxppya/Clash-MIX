# Clash MIX eBPF 版（sxppya fork）

基于 AXEVO/Clash-MIX V4.0，改成 eBPF 透明代理模式。

## 改动

- **内核**：换成 liuran001/mihomo 的 `alpha-smart-574c6db-ebpf` Android arm64 版
  （smart 组 + LightGBM + eBPF 入站），由 GitHub Actions 构建时下载并校验
  SHA256 后替换 `Proxy/Clash.Core`，仓库里不存二进制。
- **捕获方式**：TUN 默认关闭，改用 `listeners: ebpf-in`：
  - `local`（cgroup 数据面）捕获本机流量，`bypass-rule-set: [cnip]` 国内 IP 直连不进核心；
  - `shared` 捕获热点流量，接口 `wlan2`（小米热点接口名，其他机型按实际改）；
  - 酷安 `com.coolapk.market` 在 `exclude-package` 放行，`dns-mode: respect_policy`
    让它的 DNS 一起放行，保留酷安广告。
- **规则**：秋风广告规则换成 sxppya 自己的 fork（`rule/ads.mrs`，domain 格式，
  已去掉 QQ 音乐、穿山甲 SDK、抖音/字节系列）；新增 `cnip` provider 供 eBPF bypass 用。
- **脚本**：`Clash.Service` 不再等 TUN 设备 `Meta` 出现，启动成功以核心进程存活为准；
  热点 FORWARD 规则只在切回 TUN 时添加。`customize.sh` 权限从 777 改为 755。
- **更新**：`updateJson` 指向本 fork，Actions 自动打包发布到 `ebpf` release。

## 使用

1. 从 Releases 下载 `Clash-MIX-ebpf.zip`，在 KernelSU/Magisk 里刷入。
2. 编辑 `/sdcard/Android/sxppya/Clash配置.yaml` 填订阅链接，重启手机。
3. 面板：http://127.0.0.1:9090/ui

## 注意

- eBPF 需要内核支持 cgroup v2、`CONFIG_BPF`、`CONFIG_BPF_SYSCALL`、
  `CONFIG_CGROUP_BPF`（shared 热点还需要 `CONFIG_NET_CLS_BPF` 等）。
- eBPF 与 TUN 不能同时捕获同一流量；要切回 TUN：把配置里 `tun.enable` 改
  `true`，并注释掉 `listeners` 整段。
- 不要和 BoxProxy 的 eBPF 同时开，会互相抢流量；装这个模块前先停掉 BoxProxy。
- 默认配置 `external-controller: 0.0.0.0:9090` 且无 secret，局域网可访问面板，
  在意的话改成 `127.0.0.1:9090` 或设置 secret。
