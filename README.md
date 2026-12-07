# ONGA

ONGA 是一个面向 NGA 社区的 Android 原生第三方客户端。界面基于 [Oolong](https://github.com/HuanCheng65/Oolong) 设计系统与液态玻璃材质，支持 Android 8.0（API 26）及以上。

前往 [Releases](https://github.com/timelic/ONGA/releases/latest) 下载最新版 APK。

## 界面预览

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/01_home.png" alt="版面浏览" width="220" /><br /><sub>版面浏览</sub></td>
    <td align="center"><img src="docs/screenshots/02_hot.png" alt="热帖推荐" width="220" /><br /><sub>热帖推荐</sub></td>
    <td align="center"><img src="docs/screenshots/03_thread.png" alt="帖子阅读" width="220" /><br /><sub>帖子阅读</sub></td>
    <td align="center"><img src="docs/screenshots/04_appearance.png" alt="外观与主题" width="220" /><br /><sub>外观与主题</sub></td>
  </tr>
</table>

## 主要功能

- **版面与热帖**：支持版面分类浏览、收藏版面、最近访问、热帖推荐，以及全站与版面内搜索。
- **阅读与回复**：楼层连续加载，支持只看楼主、倒序浏览、投票卡片、图片查看器、收藏与分享；正文兼容 NGA 表情、图片及常见 HTML / BBCode 排版，引用默认折叠。
- **消息与个人主页**：支持互动通知、系统通知、私信、个人主页与我的回复查看。
- **离线缓存与登录安全**：通过应用内 NGA 官方登录页完成认证，会话经 Android Keystore 加密存储于本机；浏览历史与已读楼层按账号本地缓存，离线亦可查看。
- **外观定制**：支持浅色 / 深色 / 跟随系统、多种主题色与深色背景、液态玻璃材质与通透度调节、减弱动态效果及正文字号设置。

## 从源码构建

需要 JDK 17+ 与 Android SDK：

```bash
# 调试包
./gradlew :app:assembleDebug

# 发布包（启用 R8 混淆与资源缩减）
./gradlew :app:assembleRelease
```

如需使用自有签名证书，可通过 `-PreleaseKeystore=/path/to/keystore.jks` 及环境变量 `ONGA_KEYSTORE_PASSWORD`、`ONGA_KEY_ALIAS`、`ONGA_KEY_PASSWORD` 指定。

## 项目结构

- `app/src/main/java/com/bugenzhao/mnga/`：NGA 接口封装、数据模型、本地缓存、页面与业务状态。
- `app/src/main/java/oolong/`：移植的 Oolong 设计系统基础组件与主题规范。
- `app/src/main/assets/`：离线 NGA 表情包与 DiceBear Rings 默认头像资源。
- `tools/generate-rings.mjs`：DiceBear Rings 离线默认头像生成脚本。

## 开源致谢与许可

本项目遵循 [GNU General Public License v3.0](LICENSE) 开源。

- [Oolong](https://github.com/HuanCheng65/Oolong) (`caaa39ef`, GPL-3.0)：界面设计系统与组件参考。
- [MNGA](https://github.com/BugenZhao/MNGA) (`f65afa9`)：经作者授权参考接口实现，并包含其整理的 NGA 表情与默认版面图标。
- [DiceBear Rings](https://www.dicebear.com/styles/rings/) (`11.2.0`)：离线默认头像图案，许可声明见 `app/src/main/assets/dicebear/NOTICE`。
- [Bebas](https://github.com/dharmatype/Bebas#license)（Ryoichi Tsunekawa）：楼层与统计数字字体。

NGA 社区内容版权归 NGA 及原作者所有。
