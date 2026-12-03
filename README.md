# 栖帖 · NGA

栖帖是一个安卓 NGA 客户端。界面以 Oolong 为起点，沿用四栏浮动导航、版面首页、主题卡片、阅读页和外观设置。Android 代码直连 NGA，支持官方 App 接口和 NGA 网页接口。

- 版面页采用两列布局和可横滑的分类区，支持最近访问、收藏版面和搜索。版面主题列表接近底部时自动加载下一页，右上角可以搜索当前版面。列表配图取自列表响应，滑动或停留期间没有首帖补图请求。热帖和版面列表缺少头像时，单独查询可见作者的头像。
- 消息页显示互动通知、已识别的系统通知和私信。未识别类型保留在「其他」，通知的已读状态按账号保存。
- 阅读页连续追加楼层，支持只看楼主、倒序、收藏、分享和常见富文本样式。引用与回复卡片默认折叠。在「阅读与数据」可以调整详情来源和清理缓存。
- 我的页面包含账号资料、默认收藏夹、浏览历史及设置。

## NGA 接口

| 功能 | 接口或数据来源 |
| --- | --- |
| 登录 | `bbs.nga.cn` 官方网页，会话用 Android 密钥库加密保存，兼容旧版登录态 |
| 热帖 | `nuke.php` 的 `load_topic/load_topic_reply_ladder2`，失败后可从多个版面读列表并按回复数排序 |
| 版面分类 | `app_api.php` 的 `home/category` |
| 版面帖子列表与主题搜索 | 优先 App 的 `subject/list` 和 `subject/search`，可回退至 `thread.php` |
| 版面搜索 | 优先 App 的 `forum/search`，可回退至 `forum.php` |
| 版面收藏 | `nuke.php` 的 `forum_favor2` |
| 收藏帖与默认收藏夹 | `thread.php` 读取收藏帖，`nuke.php` 的 `topic_favor_v2` 读取默认收藏夹及增删收藏 |
| 帖子详情、只看楼主 | 默认 `app_api.php` 的 `post/list`，包括匿名楼主筛选。网页模式和兼容回退使用 `read.php` |
| 回帖 | `post.php`，先取编辑上下文再提交 |
| 用户资料和头像 | `nuke.php` 的 `ucp/get` 和 `ucp/get_avatar` |
| 通知 | `nuke.php` 的 `noti/get_all`，已读状态保存在本机 |
| 私信列表与详情 | `nuke.php` 的 `message/message`，分别使用 `act=list` 和 `act=read` |
| 浏览历史、离线阅读 | 栖帖本机保存，按账号隔离。升级保留栖帖已经保存的历史与楼层缓存，旧 MNGA 缓存随升级清理 |

## 构建环境

使用 JDK 17 和 Android SDK 37.1 运行 `./gradlew :app:assembleDebug`。应用支持 Android 8.0 及以上。

内测签名由环境变量 `NGA_PILOT_SIGNING_PASSWORD` 和 Gradle 参数 `-PpilotKeystore=/path/to/key.p12` 提供，签名别名为 `eval`。用同一包名和签名覆盖安装，可以沿用原安装的加密会话。

## 源码来源

- 默认头像使用 DiceBear Rings 11.2.0 的离线图案，按账号稳定选取。https://www.dicebear.com/styles/rings/
- Oolong `caaa39ef`，GPL-3.0。设计组件及相关版权声明见 `app/src/main/java/oolong/` 和 `LICENSE`。https://github.com/HuanCheng65/Oolong
- MNGA `f65afa9` 的接口实现经作者授权参考。客户端随包携带曾由 MNGA 整理的 NGA 表情和默认版面图标。https://github.com/BugenZhao/MNGA

NGA 社区内容由 NGA 提供。登录使用 `bbs.nga.cn` 的官方网页，会话保存在当前安装的应用私有目录。

楼层数字使用 Oolong 随附的 Bebas 字体，作者 Ryoichi Tsunekawa。https://github.com/dharmatype/Bebas#license
