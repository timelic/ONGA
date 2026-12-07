# 构建与部署指南

本文档面向开发者，说明 ONGA 的本地构建、签名配置、真机覆盖安装及性能测试流程。

## 环境要求

- JDK 17 或以上
- Android SDK（`compileSdk` 37.1，`targetSdk` 35，`minSdk` 26）
- Android 调试桥（`adb`，用于真机部署与性能验证）

## 日常构建

在项目根目录使用 Gradle Wrapper：

```bash
# 构建调试包（APK 位于 app/build/outputs/apk/debug/）
./gradlew :app:assembleDebug

# 构建发布包（启用 R8 混淆与资源缩减，APK 位于 app/build/outputs/apk/release/）
./gradlew :app:assembleRelease
```

默认包名为 `com.timelic.onga`，可通过 `-PapplicationIdOverride=<包名>` 覆盖。未指定发布签名证书时，`assembleRelease` 会自动回退使用本机调试密钥（`~/.android/debug.keystore`）签名，方便直接安装测试。

## 正式签名配置

如需使用自有发布证书签名，传入 `-PreleaseKeystore` 并通过环境变量提供密钥信息：

```bash
export ONGA_KEYSTORE_PASSWORD="your-keystore-password"
export ONGA_KEY_ALIAS="onga"                  # 可选，默认为 onga
export ONGA_KEY_PASSWORD="your-key-password"  # 可选，默认与 ONGA_KEYSTORE_PASSWORD 相同

./gradlew :app:assembleRelease -PreleaseKeystore=/path/to/release.jks
```

## 覆盖更新真机预览包

如果手机上已有历史预览包（例如沿用 `local.bunga.preview` 包名与本机调试密钥签名），覆盖安装时保持包名和签名一致即可保留登录态与本机缓存数据：

```bash
./gradlew :app:assembleRelease -PapplicationIdOverride=local.bunga.preview
adb install --no-streaming -r app/build/outputs/apk/release/app-release.apk
```

## 真机性能测试（Baseline Profile）

Release 包启用了 R8 与资源缩减，并附带 [Baseline Profile](../app/src/main/baseline-prof.txt)，用于引导 Android ART 预编译冷启动、版面首滑及底栏首次切换涉及的代码路径。

测试冷启动或首滑帧率时，可将同一次构建产出的 `.dm` 文件与 APK 一并安装（以下示例适用于 Android 12 / API 31 及以上，其他版本可参考产物目录中的 `output-metadata.json`）：

```bash
release_dir=app/build/outputs/apk/release
adb install-multiple -r --no-streaming \
  "$release_dir/app-release.apk" \
  "$release_dir/baselineProfiles/0/app-release.dm"

# 验证预编译状态（输出中包含 status=speed-profile 表示已生效）
adb shell pm art dump com.timelic.onga
```

如果安装的是自定义包名（如 `local.bunga.preview`），将最后一条命令中的包名替换为对应值即可。

## 离线默认头像资源生成

无头像用户默认使用本机 DiceBear Rings 图案。如需重新生成离线图案包，请参阅脚本开头的依赖与用法说明：

```bash
tools/generate-rings.mjs
```
