# Bunga

Bunga 是一个 Android NGA 第三方客户端。界面基于 Oolong 的设计组件，论坛数据通过 NGA 的 App 和网页接口获取。当前项目版本为 0.9.3，支持 Android 8.0（API 26）及以上。

## 功能

- **版面和热帖**：浏览分类、收藏版面、查看最近访问。版面帖子列表向下滚动时自动加载，支持全站搜索和版面内搜索。
- **阅读和回复**：帖子楼层连续加载，支持只看楼主、倒序、收藏和分享。正文可显示 NGA 表情、图片及常见 HTML、BBCode 样式，引用默认折叠。回复发送前可选择确认。
- **消息和个人资料**：查看互动通知、已识别的系统通知、私信及用户资料。未识别的通知类型显示在「其他」。
- **历史和离线阅读**：浏览历史及已读取的普通楼层缓存在本机，按账号隔离。网络不可用时，可打开已缓存的内容。
- **外观**：支持浅色、深色、主题色、玻璃材质与通透度、减弱动态效果和正文字号设置。

帖子列表只展示列表接口返回的配图。列表缺少作者头像时，客户端查询可见作者的头像。用户没有头像或图片加载失败时，使用本机 DiceBear Rings 图案。

## 登录与数据

从应用内打开 NGA 官方登录页，登录成功后验证会话。会话通过 Android 密钥库加密，保存在应用私有目录。浏览历史、阅读缓存和通知的已读状态也保存在本机。

「阅读与数据」提供帖子图片、列表预览、发送前确认、详情接口优先级及缓存清理设置。清理缓存保留登录态，同时清除本机浏览历史和阅读缓存。

## NGA 接口

| 功能 | 数据来源 |
| --- | --- |
| 登录 | `bbs.nga.cn` 官方网页，通过版面收藏接口验证会话 |
| 热帖 | `nuke.php` 的 `load_topic/load_topic_reply_ladder2`，失败时读取多个版面列表并按回复数排序 |
| 版面分类 | `app_api.php` 的 `home/category` |
| 版面帖子与主题搜索 | 优先使用 App 的 `subject/list` 和 `subject/search`，可回退至 `thread.php` |
| 版面搜索 | 优先使用 App 的 `forum/search`，可回退至 `forum.php` |
| 版面收藏 | `nuke.php` 的 `forum_favor2` |
| 收藏帖与默认收藏夹 | `thread.php` 和 `nuke.php` 的 `topic_favor_v2` |
| 帖子详情及只看楼主 | 优先使用 App 的 `post/list`，网页模式和兼容回退使用 `read.php` |
| 回帖 | `post.php`，先获取编辑上下文，再提交回复 |
| 用户资料和头像 | `nuke.php` 的 `ucp/get` 和 `ucp/get_avatar` |
| 通知 | `nuke.php` 的 `noti/get_all` |
| 私信 | `nuke.php` 的 `message/message`，使用 `act=list` 和 `act=read` |

## 构建与安装

在项目根目录使用 Gradle Wrapper。需要 JDK 17 或以上及 Android SDK 37.1。

日常开发用 `./gradlew :app:assembleDebug`，默认包名是 `local.mnga.login`，使用本机调试密钥。APK 位于 `app/build/outputs/apk/debug/`。

### 更新手机上的 Bunga 预览包

手机上的预览包是 `local.bunga.preview`。继续使用同一份 Android 调试密钥（默认在 `~/.android/debug.keystore`）签名。覆盖安装时沿用包名和签名，才能保留登录态和本机数据。

```bash
./gradlew :app:assembleRelease -PapplicationIdOverride=local.bunga.preview -PsignPreviewRelease=true
adb install --no-streaming -r app/build/outputs/apk/release/app-release.apk
```

签名内测包使用 `./gradlew :app:assembleRelease -PpilotKeystore=/path/to/key.p12`。沿用内测密钥，别名为 `eval`，密码通过环境变量 `NGA_PILOT_SIGNING_PASSWORD` 提供。默认包名是 `local.mnga.login`，可用 `-PapplicationIdOverride` 指定原内测包的包名。

### 真机测性能

日常预览和性能测试都用 Release 包。Release 启用 R8 和资源缩减，并附带 [Baseline Profile](app/src/main/baseline-prof.txt)，供 Android 预编译启动、版面首滑及底栏首次切换涉及的代码。

测冷启动或首滑时，用下面的命令代替普通 APK 安装，将同一次构建的 `.dm` 与 APK 一起装入。示例适用于 Android 12（API 31）及以上，其他版本可查产物目录中的 `output-metadata.json`。在支持 `pm art dump` 的设备上，`status=speed-profile` 表示预编译已生效。

```bash
release_dir=app/build/outputs/apk/release
adb install-multiple -r --no-streaming "$release_dir/app-release.apk" "$release_dir/baselineProfiles/0/app-release.dm"
adb shell pm art dump local.bunga.preview
```

## 项目结构

- `app/src/main/java/com/bugenzhao/mnga/` 包含 NGA 接口、数据模型、本机缓存和应用状态。
- `app/src/main/java/com/bugenzhao/mnga/ui/` 包含版面、阅读、搜索、设置和头像组件。
- `app/src/main/java/oolong/` 包含移植的 Oolong 设计系统代码。
- `app/src/main/assets/` 包含离线表情和默认头像资源。
- `tools/generate-rings.mjs` 用于生成 DiceBear Rings 离线图案包，依赖及用法写在脚本开头。

## 来源与许可

- Oolong `caaa39ef`，GPL-3.0。相关版权声明见设计组件源码和项目 `LICENSE`。https://github.com/HuanCheng65/Oolong
- MNGA `f65afa9` 的接口实现经作者授权参考，应用包含其整理的 NGA 表情和默认版面图标。https://github.com/BugenZhao/MNGA
- 默认头像使用 DiceBear Rings 11.2.0 的离线图案，资源声明见 `app/src/main/assets/dicebear/NOTICE`。https://www.dicebear.com/styles/rings/
- 楼层数字使用 Oolong 随附的 Bebas 字体，作者为 Ryoichi Tsunekawa。https://github.com/dharmatype/Bebas#license

NGA 社区内容由 NGA 提供。
