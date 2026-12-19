# 余晖星海 · 铜锈庭与朱砂

## 深空信标与地表细节 · 客户端补丁 0.2.16

深空导航使用原模组同步的轨道与自转。星球半径、进入时刻、速度、来向和世界边界共同决定再入点。同一地表坐标在不同方向可以有多个对应点。信标从六个投影面中选择朝向飞船的有效解，在星球上标出对应位置。背面或超出屏幕时显示方向提示。

| 命令 | 作用 |
| --- | --- |
| `/agmark here` | 在地面标记当前位置。在深空标记导航当前显示的坐标。 |
| `/agmark minecraft:overworld -36000 120000` | 在主世界标记 X −36000、Z 120000。可替换成 `afterglow:verdigris`、`afterglow:cinnabar` 或已允许再入的其他维度 ID。 |
| `/agmark survey 18000` | 以当前位置或轨道投影为中心，在约 4500 到 18000 格范围内选一个新目标。半径可选 32 到 2000000。 |
| `/agmark clear` | 清除当前信标。 |
| `/agmark hud` | 隐藏或显示导航。 |

未接近边界时显示**径向投影**，表示从此处径直指向星心，在再入高度所对应的 X、Z。正常速度下前瞻最多 60 个游戏刻，若轨道预计穿过边界则改为**预计再入**。采用原模组越界前一刻的轨道状态。加速、转向或变轨后估计会更新。信标只保留到当前会话结束。默认仅作导航，主动开启辅助后才会请求轨道修正。探索指令只选坐标，不预生成地形，也不检查地面安全。

估算的是轨道实例原点，乘员相对位置、网络延迟和后续滑翔都会改变最终落点。计算使用客户端同步的世界边界，使用独立维度边界的服务器可能有偏差。球形模式下部分接近世界边角的坐标没有对应解，命令会提示超界。

### 近星与信标辅助

仅深空且靠近可再入星球时弹出 NAV。进入阈值为半径的 10%，限制在 4000 至 96000 之间，从再入边界起算，退出阈值放宽到 1.3 倍。星际飞行只显示视野内的星名。用 `/agmark names` 切换星名。

深空入座后用 `/agmark assist` 开关辅助，默认关闭。1 倍速下降时，投影或预计再入点距同星球信标不超过 2048 格才会微调轨道。移动键接管，切换目标或离座也会解除。每两刻最多一次修正，速度增量上限 0.8，不消耗引擎燃料，不传送或自动降落。多人或多子船体需管理员向领航员授予 afterglow_pilot 标签。此权限跨航次有效，使用后应撤销。两端都需要新版核心，客户端还需配套补丁。

### 导航界面

客户端选装 [ApricityUI 1.3.2，NeoForge 1.21.1](https://modrinth.com/mod/UfPdUeGy/version/zvKYAERu) 后，补丁使用 AUI 驾驶面板。第一行区分径向投影和预计再入。大号数字为当前 X、Z，下方列出信标目标和相对偏差。方向提示使用当前相机视角，偏差采用世界坐标轴，二者会随视角和轨道分别变化。没有安装 AUI 时仍可使用全部导航命令。

面板位于资源路径 `assets/apricityui/apricity/afterglow/flight.html`。可用资源包改颜色和排版，保留元素 ID。Java 端复用 AUI Document，约每 90 毫秒检查一次变化，仅更新发生变化的字段。标记准星在原生 HUD 中逐帧投影。无需 JavaScript 运行时。

界面文字随游戏语言显示简体中文或英文，资源位于 `assets/afterglow_bliss/lang/`。打开聊天栏时导航和星名保持显示，其他界面、F1 和 F3 会隐藏它们。`/agmark hud`、`/agmark names`、辅助开关和手动接管的提示显示在动作栏，其余结果仍发到聊天栏。星图快捷键改用翻译键 `key.afterglow_bliss.atlas`，旧版改过的按键需在「控制」中重新设置一次。

### 材质层级

主世界山脊、铜锈星浅滩、朱砂星裂谷、暮林星林冠各使用一张周期性地表材质，RGB 保存区域高程、细节与坡向。保留原行星外观图及云层，按视线与地表交点的距离、屏幕像素覆盖率混合细节。以行星半径 R 为单位，区域细节在 0.22R 至 0.035R 逐渐显现，精细纹理在 0.04R 至 0.005R 逐渐显现。斜看地平线时会提早减弱高频细节。星球本体仍使用解析球面或方形表面，不切换实体网格。

资源包可以覆盖 `assets/afterglow_bliss/textures/surface/` 下的 `terra.png`、`verdigris.png`、`cinnabar.png`、`gloam.png`，建议保留双线性过滤和重复采样。自定义星球按 `relief` 选择材质，`atlas` 保留自定义原图。Voxy 范围之外的过渡地表是视觉补全，不能用纹理辨认真实基地，定位请看信标。

## 示例星球

测试组合为 Minecraft Java 1.21.1、NeoForge 21.1.268、Create 6.0.10、Create Aeronautics 1.3.2、Cosmonautics 26.12.310 和 Sable 2.0.6。按项目安装说明备齐前置与 Afterglow，在新世界创建页启用示例数据包，保留普通世界类型和结构生成。出生点仍在主世界。建议测试种子 `656`。

| 天体 | 铜锈庭 · Verdigris | 朱砂 · Cinnabar |
| --- | --- | --- |
| 维度 | `afterglow:verdigris` | `afterglow:cinnabar` |
| 群系 | `afterglow:verdigris_ridges` | `afterglow:cinnabar_caldera` |
| 轨道参照系 | `verdigris` 绕 `sol` | `cinnabar` 绕 `verdigris` |
| 半径 | 840,000 米 | 180,000 米 |
| 地表重力 | 7.4 m/s² | 3.2 m/s² |
| Sable 基础气压 | 0.88 | 0.46 |
| 无窒息区 | Y ≤ 1,600 | Y ≤ 1,100，空气稀薄 |
| 主要地貌 | 白冠、铜绿山脊、发光晶簇与铜脉 | 赭红台地、环形陡壁、黑石与琥珀晶柱 |
| 地表目标 | [子午观星台与司辰者](STRUCTURE.md) | 低重力飞行、金脉和母星近景 |

两颗天体均可降落和返航，可用床。地表没有常规生物刷怪表，也没有稳定的木材、食物或推进剂来源。生存模式请带齐补给，保留返航燃料。在深空和高层大气保持供氧。朱砂适合先找一片平坦台地试降，铜锈庭适合沿山脊追踪发光晶簇和观星台。

## 行星云海

主模组 0.1.2 已为每个有地表维度的星球内置一份默认配置。使用 [Bliss 2.1.2 与补丁 0.2.16](COMPAT.md#在深空保留-bliss)，保持体积云开启。相机升至过渡区间时，Bliss 体积云逐渐淡出，带有本星球色调的云海逐渐显现。继续升高后，有近轨渲染的行星会过渡到轨道景观。下降时顺序相反。

| 行星与默认文件 | 云层参考 Y | 过渡区间 Y | 云量参数 | 风速参数 | 风格 |
| --- | ---: | ---: | ---: | ---: | --- |
| [主世界](src/main/resources/data/minecraft/afterglow/cloud_seas/overworld.json) | 430 | 1400–2600 | 0.62 | 3.4 | 冷白云顶、蓝灰阴影 |
| [铜锈庭](src/main/resources/data/afterglow/afterglow/cloud_seas/verdigris.json) | 350 | 940–1620 | 0.68 | 4.3 | 青绿、偏密 |
| [暮林星](src/main/resources/data/twilightforest/afterglow/cloud_seas/twilight_forest.json) | 265 | 910–1660 | 0.58 | 1.8 | 淡紫、缓慢飘移 |
| [朱砂](src/main/resources/data/afterglow/afterglow/cloud_seas/cinnabar.json) | — | — | 0 | — | 默认无云 |
| [月球](src/main/resources/data/rocketnautics/afterglow/cloud_seas/moon.json) | — | — | 0 | — | 默认无云 |

### 单独修改一颗星球

将表中对应文件从 `src/main/resources/` 下复制到高优先级数据包，保留以 `data/` 开头的目录结构。服务器加载世界时读取并同步给玩家。改完后重启服务器或重新进入单机存档。配置按**实际维度 ID** 查找，例如暮林星使用 `twilightforest:twilight_forest`，对应 `data/twilightforest/afterglow/cloud_seas/twilight_forest.json`。同一维度只采用优先级最高的整份 JSON，省略字段使用通用值。

给新维度 `example:azure` 添加云海时，创建 `data/example/afterglow/cloud_seas/azure.json`，内容示例如下。

```json
{
  "enabled": true,
  "height": 300,
  "fade_start": 900,
  "fade_end": 1600,
  "coverage": 0.60,
  "scale": 1400,
  "wind": 2.5,
  "lit": "#D9FAFF",
  "shade": "#546795"
}
```

- 高度以维度内相机的 Y 为准，满足 `height < fade_start < fade_end`，各项范围为 −1024 到 1000000。
- `coverage` 取 0 到 1，控制云团疏密。它与画面中云的实际占比没有固定比例。云团尺度 `scale` 取 200 到 20000，风速 `wind` 取 −100 到 100。向阳色和阴影色用 `#RRGGBB`。
- `enabled: false` 在该维度关闭 Bliss 云和高空云层。深空中看到的行星图、天气逻辑和地形保持原样。
- 已接入 Cosmonautics 的新维度若没有配置，沿用该星球是否有云的设定。有云时默认从 Y 1000 到 1750 过渡。未接入的维度保留自身天空。

## 快速看景

以下命令由有权限的玩家在测试存档中逐条执行。先进入创造模式，开启飞行。从地表上空预览时可以直接切换两颗天体。最后一条命令在铜锈庭搜索自然生成的观星台。

```mcfunction
/gamemode creative
/execute in afterglow:cinnabar run tp @s 0 208 0 45 28
/execute in afterglow:verdigris run tp @s 0 290 0 -26 35
/execute in afterglow:verdigris run locate structure afterglow:meridian_observatory
```

深空取景可以分别测试下列命令。Cosmonautics 的 `/rn orbit` 创建临时深空实例和玻璃平台，只移动玩家。请先离开驾驶席。参数按星心距离计算，单位为米。第一条使用 2.8 倍铜锈庭半径，位于星环外沿和朱砂引力区之间。第二条位于朱砂引力区内。

```mcfunction
/rn orbit verdigris 2352000
/rn orbit cinnabar 450000
```

正常航行由 Cosmonautics 处理船体和乘员跨维度转场。两颗天体均使用 20,000 的转移高度。再入时上游锁定维度内的目标高度为 19,000，随后仍有很长的下降距离。继续控制飞船，在山脊之间预留制动空间。通过命令直达地表不会触发再入预热。

## 修改这套行星

示例以 [example/data/afterglow](example/data/afterglow) 为根。以下以新增一颗名叫 `ember` 的卫星为例。保留自有命名空间，打包时让 `pack.mcmeta` 与 `data/` 直接位于 ZIP 根目录。测试代码留在工程内。

1. 复制 [universe_planets/cinnabar.json](example/data/afterglow/universe_planets/cinnabar.json) 为 `universe_planets/ember.json`，将 `name` 设为全星系唯一的 `ember`，`parent` 仍可填 `verdigris`。上游通过 `UniverseLoader` 扫描全部命名空间的 `universe_planets`，按 `name` 合并，再沿依赖树构造轨道。单独修改文件名无法增加天体。无需替换 `sol` 或新建世界预设。
2. 设置独立轨道。沿用朱砂质量和轨道轴时，可将 `position.position.z` 改成 `-6000000`，避开朱砂的 3,150,000 米轨道。用圆轨道时确保轨道轴和初始位置正交。设 `dimension_data.linked_dimension` 为 `afterglow:ember`，保留 `allowed_transfer` 为 `all` 和光源 `sol`。
3. 复制 [dimension/cinnabar.json](example/data/afterglow/dimension/cinnabar.json)、[dimension_type/cinnabar.json](example/data/afterglow/dimension_type/cinnabar.json) 和 [dimension_physics/cinnabar.json](example/data/afterglow/dimension_physics/cinnabar.json)。文件名统一改成 `ember.json`。修改维度的 `type` 和物理文件的 `dimension` 为 `afterglow:ember`。Sable 的 `base_gravity` 取 `[0, -g, 0]`，让 `g` 与星球的 `acceleration_at_surface` 对齐。气压和实体阻力分别由 `pressure_function`、`entity_drag_multiplier` 控制。上游按当前高度向上查第一个大气分界点，表中键是该气层上界。调整气层时检查最高山顶、返航与再入高度的供氧。
4. 先沿用朱砂群系与地形也能单独着陆。制作独有地貌时，复制 `worldgen/biome`、`noise_settings` 和 `density_function` 中相应文件，依次改写维度中的 `generator.biome_source.biome`、`generator.settings`，再改写噪声路由中两个密度引用。检查群系与结构、放置特征的关联。沿用铜锈庭群系时，原有观星台也会参与生成。
5. 可以沿用示例提供的纹理。自定义外观时将 PNG 放进客户端资源包的 `assets/afterglow/textures/planet/ember.png`，同时修改天体的 `planet_texture.texture`。可按[铜锈庭的天空配置](src/main/resources/assets/afterglow/afterglow_sky/verdigris.json) 新建 `assets/afterglow/afterglow_sky/ember.json` 并填写同一路径。铜锈庭的星环为客户端绘制，倾角 26°，内外半径分别为星体半径的 1.38 和 2.32 倍，无实体碰撞。
6. 新增维度、改动世界生成后，创建新测试存档进行验证。单次 `/reload` 无法注册全部世界生成内容，已有区块也不会随参数变化重新生成。请避免在有船只或玩家驻留的存档中重命名、删除天体或移动轨道。

### 地形参数

- 铜锈庭的 [verdigris_height](example/data/afterglow/worldgen/density_function/verdigris_height.json) 以 Y=88 为基面，`basin` 决定起伏，`spine` 接近零的狭窄区域抬升形成白色脊线。将山脊系数 `1.28` 改为 `0.90`，峰值附加高度会从约 128 格变成 90 格。增大 `-3.3` 的绝对值会让山脊变窄。地表材质顺序见 [surface_rule](example/data/afterglow/worldgen/noise_settings/verdigris.json)。
- 朱砂的 [cinnabar_height](example/data/afterglow/worldgen/density_function/cinnabar_height.json) 将 `wells` 噪声映射成高台、陡壁和盆地。在 Y=78 的基面上，样条值每增加 0.1，目标高度增加约 10 格。区间 0.33 至 0.42 是高地边缘，0.51 至 0.57 向内快速下凹。
- 晶柱由 `configured_feature` 逐层构造，通过 `placed_feature` 控制出现频率。铜锈庭的 `tidelight` 在海晶石柱上安置海晶灯和紫水晶簇，朱砂的 `amber_lance` 用黑石、赭黄蛙明灯与橙色玻璃。改变地表材质时同步检查晶簇群的基底白名单。

### 轨道间距与再入预热

本包在原有六个天体上新增两颗。铜锈庭公转周期 648,000 秒，比主世界长 43,200 秒。二者按圆轨道计算的最小间距约 1.883 亿米，超过两个引力作用半径之和。朱砂的引力作用半径约 499,944 米，覆盖其转移壳层，并完整落在铜锈庭引力区内。改动重力、自转或半径后应重新校核。Cosmonautics 用含离心项的引力参数计算作用半径。立方体模式要计入最远顶点到星心的距离。

服务端的 [ApproachPreloader](src/main/java/dev/afterglow/flight/ApproachPreloader.java) 在上游应用本刻推力之后、推进轨道之前读取位置。每个有人实例每 4 刻检查一次，最多向前推算 60 个游戏刻或 240 个轨道刻。它按旋转后的球体或立方体计算高度，使用跨越边界前一刻的轨道位置，复用上游的世界边界投影与首名乘员的旋转偏移。

每个服务器每刻最多计算 3 次预测，90 刻内最多请求 4 个区域。每次只申请落点周围 3×3 区块的限时 FULL 票，原版会自行安排区块生成和回收。系统不等待区块生成完成。倍率超过 60、临时改变推力、极短擦边飞行或服务器负载过高时可能错过预热。跨维度切换、船体装卸和客户端接收区块依旧需要时间。

## 伪装方块飞船与跨维度 NBT

自动转场的对象是 **Sable 已装配并参与物理模拟的船体**。用结构文件或蓝图造船时，要先在世界里放置并装配。单独的 `.nbt` 文件、普通实体载具、未装配的建筑和纯渲染模型都不会自动成为可升空的船。

升空时，Cosmonautics 的 `SpaceTransitionHandler` 检查船体位置是否超过当前星球的转移高度，同时检查刚体是否有效、是否允许进入深空。返回时，它按轨道与目标天体的转移层相交来触发转场。两个方向都调用随 Cosmonautics 发行的 Dimensional Sable 1.0.5。

1. `SubLevelWarper` 从主船出发，沿 Sable 方块实体报告的连接关系搜集子船。贴在一起、彼此靠近的船体未必属于同一连接组。
2. `SubLevelTemplate.save` 按船体区块保存方块状态与方块实体的 NBT。伪装材质、消耗的物品、容器物品和自定义标签能否保留，取决于相应模组写入了哪些数据。Create 自带的伪装方块将材质和物品写入 `Material` 和 `Item`。
3. 目标维度为每个船体分配新的 UUID 和存储区域。上游用新旧船体映射修正已登记的连接和位置字段，重建方块实体、碰撞与质量，完成后移除原船。依赖原船 UUID 或其他维度绝对坐标的第三方脚本需要检查其连接是否仍有效。
4. Afterglow 的 [TemplateMixin](src/main/java/dev/afterglow/mixin/TemplateMixin.java) 额外复制每艘船的 `user_data`，把 NeoForge 区块附件、光照标记与辅助光源放回各自所属区块。[PlotTransfer](src/main/java/dev/afterglow/flight/PlotTransfer.java) 用新旧存储区域之间的三轴偏移，换算方块计划刻、流体计划刻和辅助光源的坐标。其他模组附件按原值保留，内部的自定义坐标或 UUID 需要对应模组另行适配。

### 飞行时的限制

下列行为来自 Cosmonautics 26.12.310 随附的转场实现。首次跨维前建议在存档副本里验证常用船型。

- **机械与多船连接**。上游会先拆解正在运动的 Create 动态结构。连接子船的朝向会随转场旋转，但其相对位置按平移计算。在大角度转场时，长杆、绳索、旋转轴承等跨船连接存在错位风险。建议先收拢机械，尤其是活塞和伸缩构件。
- **速度**。上升阶段的线速度参与初始轨道计算。原版转场没有为目标刚体完整恢复每艘子船的线速度与角速度，再入判定传出的速度向量为零。请准备好在切换后重新接管推力与姿态。
- **乘员**。上游按附近玩家的位置转移乘员，再用原座椅实体 UUID 尝试恢复乘坐。若目标座椅尚未创建、已消失或换了 UUID，立即恢复乘坐可能失败。建议飞行前开启供氧，转场后检查座位、乘员与操纵权限。

## 验证方法

在项目根目录运行 `python tools/offline.py check` 生成测试类路径后，可通过下列命令分别验证轨道和船体区块坐标换算。已设置 JDK 21 的 `JAVA_HOME` 时可以省略 `--jdk`。

```powershell
python example/tests/verify_flight.py --sable deps/sable-neoforge-1.21.1-2.0.6.jar --jdk "本机的 JDK 21 目录"
python tools/plot-tests/verify_plot.py --jdk "本机的 JDK 21 目录"
```

轨道测试直接读取 Cosmonautics 26.12.310 与 Sable 的正式版编解码器，构建八天体宇宙，校验引力区间距、气压、重力与双向维度链接。再用正式版 `DeepSpacePosition.propagate` 逐刻重放两颗天体各自的球体、立方体和 1、4 倍速轨道，共八次。测试只比较再入判定时刻，未测量联机帧时间和实际船体装卸。

区块测试用 Minecraft 的 `SavedTick.loadTickList` 和 NeoForge 的 `LevelChunkAuxiliaryLightManager` 读取调整后的 NBT，覆盖正负偏移、仅 Y 轴变化、零偏移、相邻无光区块、附件原样保留和往返还原。此项测试可独立运行，不会启动游戏或修改存档。

NeoForge 世界生成检查在种子 `656` 的 X、Z 各 −192 到 192、步长 48 格的网格内，每颗天体取 81 个实心地表样本。铜锈庭为 Y=71 至 221，朱砂为 Y=54 至 153。样本范围只代表这片区域。

## 给星球设置近轨地貌

在资源包 `assets/afterglow/afterglow_sky/<星体名称>.json` 中，可用 `relief` 指定近轨细节。文件名对应天体在 `universe_planets` 里的 `name`。客户端重载资源后生效。服务端的维度、地形和轨道仍由数据包控制。

```json
{
  "texture": "afterglow:textures/planet/verdigris.png",
  "atmosphere": "#69DBFF",
  "relief": "ocean"
}
```

| relief | 近距离呈现 |
| --- | --- |
| `ocean` | 铜锈色岩岸、浅海、深水反光与白云 |
| `volcanic` | 暗红色山脊与金橙色尘霾 |
| `forest` | 深绿植被与淡紫色云雾 |
| `atlas`、未填写或未知字符串 | 沿用星球贴图，不叠加程序化地貌 |

建议使用横纵比 2 比 1 的经纬贴图，在 PNG 的同名 `.png.mcmeta` 中使用 `{"texture":{"blur":true,"clamp":false}}`。地貌细节随星球自转并在远景淡出。远处使用原始贴图，近处计算地貌及云影。两者均不会更改游戏内的方块。
