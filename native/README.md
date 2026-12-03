# Android native build

Build the pinned MNGA commit with Rust 1.92, Android NDK 27.2.12479018, and protoc 29.3. Install the Rust Android target with `rustup target add --toolchain 1.92 aarch64-linux-android`. Set `ANDROID_SDK_ROOT` or `ANDROID_NDK_HOME` if your SDK is not in the default macOS location. Set `MNGA_SOURCE` if the sibling `MNGA` checkout is elsewhere. Set `PROTOC` to the absolute path of protoc 29.3 if it is not on PATH. The script verifies tool versions and the checkout commit, archives clean tracked sources, applies the checked-in patches, and builds with the checked-in lockfile; it does not modify the checkout. Cargo needs network access the first time to download locked crates.

```sh
PROTOC=/absolute/path/to/protoc ./native/build-android.sh /absolute/path/to/generated
```

Use `generated/java` as a Java source root with protobuf-javalite 4.29.3, and `generated/jniLibs` as the JNI libraries source root. The sole ABI is arm64-v8a, minimum Android API 26. `.build` beneath the output is a disposable incremental Cargo cache. The library is an optimized, stripped release build linked for 16 KB page alignment. APK packaging must also align uncompressed native libraries to 16 KB.

The patches retain the tested Android rustls setup and cache backend, disable the third-party detail proxy, reject non-official request origins and redirects, and keep request details and credentials out of JNI and HTTP request logs. JNI entry points use the `com.bugenzhao.mnga.LogicKt` class and the callback method `run(byte[], String)`. Native session state and the on-disk cache are process-global: the app must serialize account changes with in-flight work and clear cached account data when switching accounts or logging out.

`TopicDetailsRequest.preview_only` (field 9) suppresses viewing-history and topic-detail-cache writes for preview fetches. It defaults to false for ordinary requests. Other upstream caches, such as extracted users, are still updated.
