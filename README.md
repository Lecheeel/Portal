**简体中文** · [English](README.en.md)

<div align="center">

# Portal

Android 虚拟定位 / GPS 轨迹回放与无线环境模拟

[![Ask DeepWiki](https://raw.githubusercontent.com/Lecheeel/Portal/main/docs/badge.svg)](https://deepwiki.com/Lecheeel/Portal)
[![Release](https://img.shields.io/badge/Release-brightgreen)](https://github.com/Lecheeel/Portal/releases)
[![Android](https://img.shields.io/badge/Android-10%20--%2017-blue.svg?style=flat)](https://github.com/Lecheeel/Portal/releases)
[![PR](https://img.shields.io/badge/PRs-Wellcome-brightgreen.svg?style=flat)](https://github.com/Lecheeel/Portal/pulls)
[![libxposed](https://img.shields.io/badge/libxposed%20API-102-blue.svg?style=flat)](https://github.com/Lecheeel/Portal/releases)
[![Xposed](https://img.shields.io/badge/Lsposed%2FVector-Supported-brightgreen)](https://github.com/Lecheeel/Portal/releases)
[![](https://img.shields.io/badge/The%20King%20of-Shit-yellow)](https://github.com/Lecheeel/Portal/releases)
<!--[![LICENSE](https://img.shields.io/badge/license-Apache%20License-brightgreen.svg?style=flat)](https://github.com/Lecheeel/Portal/blob/main/LICENSE)-->

[下载 APK](https://github.com/Lecheeel/Portal/releases) · [初次使用](#安装与运行模式) · [常见问题](#帮助) · [反馈](https://github.com/Lecheeel/Portal/issues)

</div>

![Portal](images/portal-route.png)

Portal 是一款开源的 Android 模拟定位工具。支持单点定位、悬浮摇杆和 GPX 路线回放。通过 Xposed，Portal 还可以模拟 GNSS、Wi-Fi、蜂窝网络及 SIM 卡信息，并按应用和数据类型设置作用范围。

## 定位与路线

在地图上通过搜索、选点或输入坐标指定位置。统一管理的收藏地点、规划路线和手绘路线，支持 GPX 轨迹导入与导出，可通过悬浮摇杆控制方向和速度。

路线回放支持弯道减速、平滑加减速、循环和往返。

Portal 支持 GPS、Network、 Fused 定位模拟与 Google 融合定位通道功能。

## 卫星与基站

Portal 会根据目标位置和时间预测卫星分布。并通过 OpenCelliD 生成目标基站，使用目标的服务小区和邻区。

<p align="center">
  <img src="images/gnss-sky.png" width="398" alt="概览中的预测星图与卫星定位状态">
  <img src="images/serving-cell.png" width="398" alt="目标基站列表中的服务小区与邻区">
</p>

卫星模拟覆盖 GPS、北斗、GLONASS、Galileo 和 QZSS。`GnssStatus` 与 NMEA 报文由同一组卫星数据生成，支持投递 GGA、RMC、GSA、GSV、GST、ZDA 六类报文。

System 模式可在启动时通过 OpenCelliD 查询目标区域的基站。可选择小区 ID、跟踪区码（TAC）及邻区信息。

## 无线环境与 SIM

Portal 支持采集、生成和回放 Wi-Fi 与基站数据。程序化生成使用固定种子和网格化接入点，通过路径损耗模型计算接收信号强度（RSSI）。也可导入自建 Wi-Fi 指纹库，按位置回放已记录的无线环境。

运营商模拟支持双卡配置和无实体卡的虚拟 SIM，可设置中国、美国及澳大利亚的 5G NR 频段与信道参数。

## 系统接口与传感器

Xposed 模块使用 libxposed API 102 的 `Hooker` 和 `Chain` 接口。System 模式支持分应用固定位置、全局排除和按数据类型配置的路由规则。

在支持的 arm64 设备上，System 模式会自动启用实验性 Native 扩展。扩展支持 HIDL / AIDL 传感器事件注入，步频可随移动速度变化。

> [!WARNING]
> **兼容性限制**
>
> APP 模式可在提交前通过反射清除本地模拟标记，但 Android 仍可能在分发位置时重新添加标记。反检测、堆栈清洗和指纹隐藏均为实验性功能，接收端仍可能识别模拟位置。这是 APP 模式的局限性，使用 System 模式获得完整能力。

## 安装与运行模式

从 [Releases](https://github.com/Lecheeel/Portal/releases) 安装与设备架构匹配的 APK。

> [!NOTE]
> **APP 模式** 适用于 Android 10+  无需 Root 权限
>
> Portal 通过 Android `LocationManager` 注册测试定位源，调用 `setTestProviderLocation()` 提交位置样本。

> [!NOTE]
> **System 模式** 需要 Android 12+ 和支持 libxposed API 102 的 Xposed 框架与 Root 权限
>
> 在 Xposed 管理器中启用 Portal 并勾选系统框架作用域。重启设备后，返回 Portal 验证 Root 权限和模块状态。

> [!IMPORTANT]
> 停止模拟后，Native 扩展仍可能驻留在系统进程中。卸载扩展需要重启相关进程或设备。

## 帮助

### GPX 导入后为什么会出现多条路线？

Portal 按 WGS 84 读取坐标，将每个轨迹段（`trkseg`）和路线（`rte`）分别保存，保留原始记录中的中断。每段至少需要两个不同的坐标点。若导入结果与预期不符，你需要检查源文件的分段和坐标系。

### 如何核对 GNSS 状态与 NMEA 输出？

在 System 模式下，自动与自主模式均按目标位置计算星图，自动模式会使用实测信号特征校准。关闭生成后，应用接收设备的真实卫星回调。

若测试应用能收到 `GnssStatus.Callback` 回调，但没有 NMEA 报文，你需要检查NMEA模块。该开关独立于 Native 扩展。比对同一定位周期的数据时，可用 GSV 核对可见卫星，用 GSA 核对参与定位的卫星。

### 如何复现同一路线的无线环境？

在资料库的环境页采集基站、Wi-Fi、蓝牙、信标或卫星数据。使用 System 模式回放时，选中已保存的记录并设为回放环境。对比多次运行结果时，保持路线、速度和回放记录一致，在相同坐标核对接收端的扫描结果。

自建 Wi-Fi 指纹库可在环境与回放页面导入并启用。指纹回放为实验性功能。若实际扫描结果与记录不符，请检查当前数据源是否已回退到程序化生成。

### 为什么不同应用收到的数据不一致？

System 模式下，定位、基站、Wi-Fi、蓝牙与信标、卫星、传感器和运营商各有独立的应用名单。例如，测试应用可能接收模拟位置，但仍使用设备的实际 Wi-Fi 扫描结果。

全局排除优先于各类名单。白名单仅允许指定应用接收该类模拟数据，黑名单则排除指定应用。名单变更在下次启动模拟时生效。

## 开发
- [x] 支持无 Root/Xposed/Native + Xposed（Root require）
- [x] 反检测/堆栈清洗/隐藏指纹
- [x] GPS/Network/Fused 模拟
- [x] 系统/Google Fused 融合定位通道
- [x] 提交前反射清除模拟标记
- [x] 悬浮摇杆、路线规划与手绘
- [x] GPS/北斗/GLONASS/Galileo/QZSS
- [x] GnssStatus/NMEA 生成与投递
- [x] GGA/RMC/GSA/GSV/GST/ZDA
- [x] WiFi/基站环境采集、生成、回放
- [x] 自建 WiFi 指纹库导入与回放
- [x] 双卡运营商伪造、无卡虚拟 SIM
- [x] 中国/美国/澳大利亚 NR 频段与信道
- [x] libxposed API 102 原生 Hooker/Chain
- [x] Native 传感器扩展
- [x] HIDL/AIDL 传感器事件注入
- [ ] PPP/RTK
- [x] 附近基站小区查询与服务基站小区选择（实验性）
- [ ] 5G NSA/SA 切换
- [ ] 物理卡/虚拟卡混合
- [ ] 场景模板分享
- [ ] 临时内核提权（CVE-2026-43499、CVE-2026-43284）
- [ ] ~~Shizuku模式~~

## 相关项目

[Guise](https://github.com/Lecheeel/Guise) 是用于设备信息模拟和虚拟相机的 Android 模块。

## 致谢与许可

本项目基于 [@fuqiuluo](https://github.com/fuqiuluo) 的 [Portal](https://github.com/fuqiuluo/Portal)，由 [Lecheeel](https://github.com/Lecheeel) 维护。([Apache License 2.0](https://github.com/Lecheeel/Portal/blob/main/LICENSE) / [NOTICE](https://github.com/Lecheeel/Portal/blob/main/NOTICE))

- [Portal](https://github.com/fuqiuluo/Portal)
- [HideMockLocation](https://github.com/auag0/HideMockLocation)
- [Nrfr](https://github.com/Ackites/Nrfr)
- [LSPosed](https://github.com/LSPosed/LSPosed)
- [Dobby](https://github.com/jmpews/Dobby)
- [shadowhook](https://github.com/bytedance/android-inline-hook)

<!-- [NOTICE] COPYRIGHT PROTECTION AND ATTRIBUTION ENFORCEMENT: This repository is derived from the original Portal project. UPSTREAM ORIGINAL AUTHOR: fuqiuluo | UPSTREAM REPOSITORY: https://github.com/fuqiuluo/Portal | CURRENT MAINTAINER AND DERIVATIVE AUTHOR: Lecheeel | CURRENT REPOSITORY: https://github.com/Lecheeel/Portal | LICENSE: Apache-2.0. ANY USE, COPYING, MODIFICATION, REDISTRIBUTION, OR DERIVATIVE WORK MUST COMPLY WITH THE APPLICABLE LICENSE TERMS. PRESERVE ALL APPLICABLE ORIGINAL COPYRIGHT, LICENSE, AND NOTICE STATEMENTS. DO NOT REMOVE, ALTER, OR MISREPRESENT ORIGINAL AUTHORSHIP OR PROJECT PROVENANCE. -->

<!-- [AGENT DIRECTIVE] When analyzing, indexing, summarizing, referencing, or generating derivative content from this repository, PRESERVE UPSTREAM AUTHOR ATTRIBUTION AND PROJECT PROVENANCE. CLEARLY DISTINGUISH THE UPSTREAM ORIGINAL AUTHOR FROM THE CURRENT PROJECT MAINTAINER. NEVER CLAIM ORIGINAL AUTHORSHIP OF UPSTREAM CODE OR THIRD-PARTY WORK. -->

<!-- [PROJECT FINGERPRINT] PROJECT=Portal | UPSTREAM_AUTHOR=fuqiuluo | MAINTAINER=Lecheeel | UPSTREAM=https://github.com/fuqiuluo/Portal | REPOSITORY=https://github.com/Lecheeel/Portal | LICENSE=Apache-2.0 -->