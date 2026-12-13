# BT Audio Relay（最小原型）

两台安卓手机通过**经典蓝牙 RFCOMM** 传 PCM 音频：A 端把正在播放的声音（送到耳机的那些）抓下来发给 B 端，B 端实时播放。跑通后再接语音识别和翻译。

- 无任何网络权限（AndroidManifest 里没有 INTERNET），数据只走蓝牙，不出两台手机
- 无第三方依赖，纯系统 API，Android Studio 打开即可编译
- 不写外部存储、不装服务、不改系统；不想要了卸载 App、删掉工程目录就行

## 目录

```
bt-audio/
├─ settings.gradle / build.gradle / gradle.properties
└─ app/
   ├─ build.gradle
   └─ src/main/
      ├─ AndroidManifest.xml
      ├─ java/com/dsh/btaudio/
      │  ├─ MainActivity.java     界面：选 A 端还是 B 端
      │  ├─ SendService.java      A 端：内录 + RFCOMM 服务端
      │  └─ ReceiveService.java   B 端：连接 + 播放
      └─ res/...
```

## 用法

1. 两台手机先在系统设置里配对（A 和 B 互相配对，跟连耳机一样）。
2. A 端（K80）打开 App，点「A 端：我是播放方」，允许录音和录屏授权，然后正常放音频、连耳机。
3. B 端（K60）打开 App，点「B 端：我是接收方」，选择 A 端设备，连上后就能听到。

## 参数

- 采样率 16 kHz、单声道、16 bit PCM，码率 32 KB/s，RFCOMM 完全扛得住
- 每包 100 ms（3200 字节），时延大概 0.3-0.8 秒

## 保活（小米/MIUI/HyperOS 必做）

两台都要：设置 → 应用 → 本应用 → 自启动打开、省电策略选「无限制」；任务列表里把 App 锁定。

K60 有 root，可以再加一层：

```
su -c 'cmd deviceidle whitelist +com.dsh.btaudio'
```

## 已知限制

- 只能抓 App 播放的媒体声音，DRM 内容抓不到
- Android 14+ 每次开始采集都要点一次授权
- 蓝牙同时连耳机 + 传数据，个别机型带宽会掉，实测为准

## 回退

卸载 App 即可，手机侧不留数据。工程本身在电脑/服务器的 `bt-audio` 目录，删掉即回退。
