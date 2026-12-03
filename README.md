# 栖帖 · NGA

栖帖是一个安卓 NGA 客户端。0.3.0 以 Oolong 的界面源码为起点，沿用四栏浮动导航、版面首页、主题卡片、阅读页和外观设置。界面数据由 NGA 提供，登录、协议与正文解析接入经授权的 MNGA Rust 核心。

- 版面页固定两列，支持横滑分类、收藏版面、最近访问和搜索。版面与热帖卡片共用主题标签、作者资料和按需首楼图片预览。热帖从最多六个版面取近七天主题，按回复数排序。
- 消息页读取 NGA 的互动通知和私信，并保留系统和未分类消息分区。MNGA 当前接口尚未映射确切的系统通知类型。我的页面包含真实账号资料、默认收藏夹、浏览历史及设置。
- 阅读页支持分页、页码跳转、展开引用和折叠内容、图片缩放、收藏和内联纯文本回复。分享位于回复栏右侧的「更多」。列表图片预览、发帖前确认、帖子详情来源与缓存可以在「阅读与数据」调整。
- Oolong 移植源码的具体来源见 `ui/chrome/`、`ui/discover/`、`ui/reader/` 与 `ui/settings/` 中的文件注释。

## 构建环境

- JDK 17，Android SDK 37.1，Android NDK 27.2.12479018。
- Rust 1.92，安装 `aarch64-linux-android` 构建目标。
- `protoc` 29.3。若它不在 PATH 中，用 `PROTOC` 指定绝对路径。
- 同级 `MNGA` 仓库提供固定提交 `f65afa9`。可以用 `MNGA_SOURCE` 指定另一个包含该提交的克隆。

运行 `./gradlew :app:assembleDebug`。构建从固定 MNGA 提交生成 Android Rust 库和 Protobuf Java Lite 类。生成文件放在 `native-generated/`。构建默认打包 arm64-v8a，支持 Android 8.0 及以上。

内测签名由环境变量 `NGA_PILOT_SIGNING_PASSWORD` 和 Gradle 参数 `-PpilotKeystore=/path/to/key.p12` 提供，签名别名为 `eval`。用同一包名和签名覆盖安装，可以沿用原验证 APK 的本机加密会话。开发者也可以用 `-PusePreparedNative=true -PnativeOutputPath=/path/to/generated` 使用已经构建的 JNI 和 Protobuf 产物。

## 源码来源

- Oolong `caaa39ef`，GPL-3.0。设计组件及相关版权声明见 `app/src/main/java/oolong/` 和 `LICENSE`。https://github.com/HuanCheng65/Oolong
- MNGA `f65afa9` 经作者授权复用。适配补丁和构建脚本见 `native/`。https://github.com/BugenZhao/MNGA

NGA 社区内容由 NGA 提供。登录使用 `bbs.nga.cn` 的官方网页，会话保存在当前安装的应用私有目录。
