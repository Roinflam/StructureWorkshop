<p align="center"><img src="https://cdn.modrinth.com/data/cached_images/ea7f2bbed7ebb15b31b1681c6af539bd73fa62d6.jpg" alt="Structure Workshop" width="900"></p>

# Structure Workshop (结构工坊)

Structure Workshop lets you select a build with the selection wand, save it as a structure, and set its chance, biomes, height and other conditions so that it generates naturally in new chunks. The structure library offers a simple mode, an advanced mode and a 3D preview. Vanilla and modded structures can also be edited, structure spacing can be scaled, and the terrain around structures can be blended.

- Mod ID: `structworkshop`
- Author: Roinflam
- Contributor: xiao700
- License: CC BY-NC-SA 4.0

## Download

Releases for every supported version are published on:

- Modrinth: https://modrinth.com/mod/structureworkshop
- CurseForge: https://www.curseforge.com/minecraft/mc-mods/structure-workshop

| Minecraft | Loader | Requires |
| --- | --- | --- |
| 1.20.1 | Forge 47+ | — |
| 1.20.1 | Fabric Loader 0.15.0+ | Fabric API 0.83.0+; Mod Menu (optional, for the config screen) |
| 1.21.1 | NeoForge 21.1.1+ | — |
| 1.21.1 | Fabric Loader 0.16.1+ | Fabric API 0.107.0+; Mod Menu (optional, for the config screen) |

## Branches

| Branch | Contents |
| --- | --- |
| `1.20.1` | Builds the Forge and Fabric jars for Minecraft 1.20.1. |
| `1.21.1` | This branch. Builds the NeoForge and Fabric jars for Minecraft 1.21.1. |

## Modules

| Module | Contents |
| --- | --- |
| `common` | All loader-independent code and resources: gameplay, screens, networking, storage, preview, and the platform interfaces in the `platform` package. |
| `neoforge` | NeoForge entry point, platform implementations, biome modifier and `neoforge.mods.toml`. Bundles Cloth Config for the config screen. |
| `fabric` | Fabric entry point, platform implementations and `fabric.mod.json`. Bundles Forge Config API Port to read the config files and Cloth Config for the config screen, which opens through Mod Menu (optional). |

Code in `common` must not reference loader classes; `:common:checkLoaderImports` checks this.

## Building

- Gradle 8.12.1 (wrapper included), running on JDK 21.
- The Java 21 compile toolchain is located through Gradle's toolchain detection. If Gradle cannot find it, add `org.gradle.java.installations.paths=<path to JDK 21>` to `gradle.properties` or `~/.gradle/gradle.properties`.
- Versions: Minecraft 1.21.1, NeoForge 21.1.265, Fabric Loader 0.16.14, Fabric API 0.116.18+1.21.1, Forge Config API Port 21.1.6, official Mojang mappings.

```
./gradlew :neoforge:build
./gradlew :fabric:build
```

Use `--no-build-cache` when building release jars.

| Task | Output |
| --- | --- |
| `:neoforge:build` | `neoforge/build/libs/StructureWorkshop-neoforge-1.21.1-1.0.6.jar` |
| `:fabric:build` | `fabric/build/libs/StructureWorkshop-fabric-1.21.1-1.0.6.jar` |

## Tests

Tests live in the `gametest` source set. They run only in the development environment and are not included in the released jars.

| Task | Contents |
| --- | --- |
| `:neoforge:runGameTestServer` | Runs all GameTests on a NeoForge dedicated server. |
| `:fabric:runGametest` | Runs all GameTests on a Fabric dedicated server. |
| `:common:checkLoaderImports` | Checks that `common` does not reference loader classes. |

## 简介

结构工坊：用选区杖框选建筑并保存为结构，设定出现概率、群系、高度等条件后，结构会在新生成的区块中自然出现。结构库界面提供简易模式、专业模式和 3D 预览，也可以编辑原版和其他模组的结构、统一调整结构间距，并让结构周围的地形自然衔接。各版本请到 Modrinth 或 CurseForge 下载。

## License / 许可证

Licensed under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) (Creative Commons Attribution-NonCommercial-ShareAlike 4.0 International). Full text: [LICENSE](LICENSE). Free to use, modify and include in modpacks. No commercial use. Redistributed or modified versions must credit the original author (Roinflam), state what was changed, and use the same license. The Fabric jar bundles [Forge Config API Port](https://github.com/Fuzss/forgeconfigapiport) unmodified through Jar-in-Jar. It stays under its own license: MPL-2.0, with its classes taken from Forge under LGPL-2.1 and its bundled Night Config library under LGPL-3.0. Every jar also bundles [Cloth Config API](https://github.com/shedaniel/cloth-config) by shedaniel (GNU LGPLv3), unmodified, as a separate jar-in-jar file, only for the config screen. It keeps its own license and can be replaced with any other compatible build; the LGPLv3 and GPLv3 texts are in [`licenses/`](licenses) and in the jar under `META-INF/licenses/`.

本项目采用 [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/deed.zh-hans)（知识共享 署名-非商业性使用-相同方式共享 4.0 国际）协议，全文见 [LICENSE](LICENSE)。可以免费使用、修改、加入整合包；不得用于商业用途；转载或发布修改版必须署原作者（Roinflam）、注明改动，并沿用同一协议。Fabric 版的 jar 通过 Jar-in-Jar 内置了 [Forge Config API Port](https://github.com/Fuzss/forgeconfigapiport)，未做任何修改，仍按其自身协议授权：MPL-2.0，其中取自 Forge 的类为 LGPL-2.1，附带的 Night Config 库为 LGPL-3.0。各版本的 jar 还内嵌了 shedaniel 的 [Cloth Config API](https://github.com/shedaniel/cloth-config)（GNU LGPLv3），未作修改，以独立 jar-in-jar 文件的形式提供，只用于配置界面；它沿用自己的许可证，可自行替换为其它兼容版本；LGPLv3 和 GPLv3 全文见 [`licenses/`](licenses)，jar 里在 `META-INF/licenses/`。

Developer / 开发者：Roinflam; Contributor / 贡献者：xiao700
