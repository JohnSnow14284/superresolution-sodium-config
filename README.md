# Super Resolution Sodium Config

在 Minecraft 1.21.1 NeoForge 的 Sodium 视频设置里直接编辑 Super Resolution 配置。进入「选项 → 视频设置 → Super Resolution」，或者在 NeoForge 的模组列表中打开 Super Resolution 的「配置」。两个入口都进入 Sodium 的同一套设置界面。

## 安装

使用 Java 21 和 NeoForge 21.1.219 或更新的 21.1.x（若使用 Sodium `0.8.14-beta.3+mc1.21.1`，需 NeoForge `21.1.262` 或更新版本，如 `21.1.268`）。把本模组 JAR 与下列两个前置的 **NeoForge** JAR 放到同一客户端实例的 `mods` 目录。

- Super Resolution `0.9.2-alpha.2+opengl`。[发行文件](https://modrinth.com/mod/superresolution/version/5duqM9dF) · [GitHub 源码](https://github.com/IReallyWantToSleep/superresolution/tree/7f1e3ad996c33cdb308de7d1a285bd64decd726c)
- Sodium `0.8.14-beta.3+mc1.21.1`（兼容 `0.8.13` ~ `0.8.x`，即 `[0.8.13,0.9)`）。[发行文件](https://modrinth.com/mod/sodium/version/sDssEy9Z) · [GitHub 源码](https://github.com/CaffeineMC/sodium)

本版本锁定 Super Resolution `0.9.2-alpha.2+opengl`，并支持 Sodium `[0.8.13,0.9)`。移除本模组 JAR 即可恢复上游设置入口。此前保存的 Super Resolution 首选项继续保存在 `config/super_resolution/config.toml`。

## 设置与验证

Sodium 原生页面提供常规、算法、高级、实验性和调试设置。支持超分辨率开关、算法筛选、比例、固定画质预设、锐度、帧生成、低延迟及算法专用参数，具体选项取决于硬件和上游组件。Windows 的 OptiScaler DLL 通过系统文件选择器指定。原 Super Resolution 专用界面的主题、性能图表和关于页属于该界面的展示内容。Sodium 使用自身的外观和布局。

在 NeoForge 21.1.219 独立测试客户端验证两个入口、Sodium 选项页以及「应用」写入配置。测试中切换超分辨率开关后，配置文件在点击「应用」前保持原值，应用后保存新值。依赖特定硬件的算法和帧生成未逐项实测。

## 构建

在 JDK 21 下执行 `gradlew.bat build`。Gradle 通过 Modrinth Maven 获取前置的编译依赖。构建产物位于 `build/libs`。要启动开发客户端，先把两个前置的发行 JAR 放入 `run/mods`，再运行 `gradlew.bat runClient`。若要测试打包后的 JAR，把它一并放入 `run/mods`，并运行 `gradlew.bat -PsmokeJar runClient`。
