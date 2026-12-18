# 余晖星海 · Cosmonautics: Afterglow 0.1.0

驾驶机械动力航空学的飞船，从主世界升空，探访铜锈庭和它的卫星朱砂。在铜锈庭的山脊上寻找金环形的子午观星台，挑战司辰者，开启奖励箱。行星、地形、遗迹、Boss 和掉落都可通过数据包调整。

**飞行方式**　Cosmonautics 在地表维度和深空之间转移已装配的 Sable 船体与乘员。Afterglow 提前加载预计落点附近的区块，并补充船体数据迁移。跨维时仍可能短暂停顿，首次试飞请用新存档。

## 安装与首次起飞

1. 使用 **Minecraft Java 1.21.1、Java 21、NeoForge 21.1.268**。分别安装 [Create 6.0.10](https://modrinth.com/mod/create)、[Create Aeronautics 1.3.2 bundled](https://modrinth.com/mod/create-aeronautics)、[Sable 2.0.6](https://modrinth.com/mod/sable/version/2.0.6%2Bmc1.21.1) 和 [Create Cosmonautics 26.12.310](https://github.com/ProgradeTeam/Create-Cosmonautics/releases/tag/26.12.310)。发行包不含这些前置。Cosmonautics 已带 Dimensional Sable，请勿重复安装。
2. 将发行包中的 `mods/afterglow-1.21.1-0.1.0.jar` 放入游戏实例的 `mods/`。联机时服务端和所有客户端都安装同一套模组。
3. 新建普通世界，开启结构生成。在「数据包」页打开文件夹，放入 `datapacks/Afterglow-Planets.zip`，返回并启用「余晖星海 · 铜锈庭与朱砂」。**仅在已安装 [暮色森林 4.7.3196](https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest) 时**，可一起启用 `optional/Afterglow-Twilight.zip`，将原暮色森林维度接为暮林星。两个 ZIP 均保持压缩。专用服务器请在首次生成世界前放入 `<世界目录>/datapacks/`。
4. 建议用种子 `656`，备好供氧、燃料与返航补给。先装配船体、收拢活动机械，再从主世界起飞。只想先看地图，可用 [行星指南](PLANETS.md) 中的创造模式命令。轨道预览命令只移动玩家，请先离开驾驶席。

[行星、地形与飞船 NBT](PLANETS.md) · [观星台、Boss 与奖励箱](STRUCTURE.md) · [模组兼容与光影](COMPAT.md)

## 常用调整

退出世界或关闭服务器后，在 `config/rocketnautics-server.toml` 的 `[Space]` 下将 `planetShape` 设为 `"SPHERE"` 可使用球形星球，默认值为 `"CUBE"`。这项设置也影响再入判定。

下表路径相对于示例包的 `data/afterglow/`。编辑副本后重新打包，确保 ZIP 根目录直接包含 `pack.mcmeta` 和 `data/`。同一世界只启用一份该数据包。

| 目标 | 修改位置 | 示例 |
| --- | --- | --- |
| 调整升空高度 | `universe_planets/verdigris.json` | `dimension_data.dimension_transfer_height` 默认 20000，再入目标低 1000 格 |
| 降低铜锈庭的山脊 | `worldgen/density_function/verdigris_height.json` | 将山脊系数 `1.28` 调到 `0.90` |
| 增加观星台密度 | `worldgen/structure_set/meridian_observatory.json` | `placement.spacing` 从 21 降到 16，保持大于 `separation` |
| 调低首领难度 | `afterglow/bosses/zenith_warden.json` | `health` 从 180 降到 120，或把 `pulse.interval` 从 160 提高到 200 刻 |
| 自定义奖励 | `loot_table/chests/meridian_cache.json` | 编辑奖池 `pools`，或在 Boss 文件中改用另一个 `reward.loot_table` |

修改 Boss 和战利品表后可用 `/reload` 重载，在未触发的遗迹验证。新增维度或改动轨道、地形和结构时请新建测试世界。已有区块会保留原地形。

## 选型与源码

本扩展选用 [Cosmonautics 26.12.310 源码](https://github.com/ProgradeTeam/Create-Cosmonautics/tree/26.12.310) 中的轨道、维度绑定和 Sable 船体迁移接口，可以直接接入已有模组维度。下表的 GitHub Star 为 2026-12-17 查阅时的页面快照。

| 项目 | Star | 许可证 | 与本项目的关系 |
| --- | ---: | --- | --- |
| [Create Cosmonautics](https://github.com/ProgradeTeam/Create-Cosmonautics) | 125 | GPL v3 | 提供轨道计算、跨维飞行和数据包天体定义 |
| [Starfold](https://github.com/saya-ashen/starfold) | 6 | MIT | 同一维度内的六面星球，适合连续飞行和步行跨越星球边缘 |
| [Astronautics](https://github.com/encdata/Astronautics) | 6 | PolyForm Shield 1.0.0 | [基于 Sable 和 Veil 的航空学附属](https://modrinth.com/mod/astronautics)，提供天体导航 |
| [Create Astronomics](https://www.curseforge.com/minecraft/mc-mods/astronomics) | — | All Rights Reserved | 提供 Sable 飞行与自定义星球，本项目未采用其代码 |
| [Ad Astra](https://github.com/terrarium-earth/Ad-Astra) | 227 | [Terrarium License v1](https://github.com/terrarium-earth/Ad-Astra/blob/1.20.1/LICENSE) | 独立的太空探索体系，接入航空学船体需要额外适配 |

## 从源码构建

Afterglow 使用 [GPL-3.0-only](LICENSE)。安装 JDK 21，设置 `JAVA_HOME`，将上述两个官方 JAR 按以下名称放到项目根目录的 `deps/`，保留原文件内容。

- `deps/sable-neoforge-1.21.1-2.0.6.jar`
- `deps/cosmonautics-26.12.310.jar`

在项目根目录运行以下命令。首次构建需要联网获取 Gradle 和 NeoForge 依赖。

```powershell
.\gradlew.bat build
```

输出为 `build/libs/afterglow-1.21.1-0.1.0.jar`。两份数据包独立于 JAR，分别将 `example/` 和 `compat/twilightforest/` 内的 `pack.mcmeta` 与 `data/` 打包即可。
