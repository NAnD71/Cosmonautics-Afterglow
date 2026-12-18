# 兼容与实测范围 · 余晖星海 0.1.1

## 0.1.1 近轨渲染

核心模组的默认路径与光影补丁共用同一套星球样式。地表点在星球坐标系内采样多尺度地貌，按屏幕像素覆盖范围逐级减掉细节。视线和日照分别采样云层，近处产生云影和视差。远处逐渐切回星图。铜锈庭、朱砂在星球维度中从 Y 1,400 开始过渡，Y 5,200 以上完整显示。主世界沿用原来的过渡高度。

### 0.2.13 暮林星的云层遮挡

暮色森林保留自己的天空，但 Cosmonautics 仍会在高空绘制地表和云层。旧补丁漏掉了这类维度，导致白色云块盖住甲板、铜柱和伪装方块。现在相机高度加上维度偏移超过 1,000，且原模组允许显示下方行星时，客户端会在天空绘制后补绘附近的 Sable 船体。舷窗外仍能看到云。此改动不切换暮色森林的 Iris 管线。

| 旧遮挡逻辑 | 0.2.13 |
| --- | --- |
| ![船外，白云盖住立柱](preview/low-cloud-ship-before.jpg) | ![船外，立柱挡住云层](preview/low-cloud-ship-after.jpg) |
| ![驾驶席，云覆盖金色伪装方块](preview/low-cloud-seat-before.jpg) | ![驾驶席，透过玻璃能看到远处的云](preview/low-cloud-seat-after.jpg) |

使用独立实例、Bliss 2.1.2 和暮色森林 4.7.3196，从深空受控插入轨道并自动再入。对照组使用测试构建，关闭所有实验开关以复现旧逻辑。修复组使用分发的 0.2.13 JAR，在 Y 约 2,200 检查两种视角，继续下降到 Y 444。座椅、乘员、Copycats+ 伪装材质、箱子和 Sable NBT 均通过检查。进入暮色森林时仍记录到约 3.8 秒的帧间隔。补绘范围沿用相机附近最多 21 × 15 × 21 个方块，未验证大型船体的远端。

### 在深空保留 Bliss

1. 将主模组替换为 0.1.1。更新光影补丁时先移除旧版，只保留一个 `afterglow-bliss-experiment` JAR。
2. 客户端安装 Iris `1.8.14-beta.1+mc1.21.1`、Sodium `0.8.13`、Copycats+ `3.0.9` 和 `optional/client/afterglow-bliss-experiment-0.2.13.jar`。船内灯光使用同目录的 `sable-ship-lights-1.21.1-1.0.2.jar`，已安装相同版本时只保留一份。两款补丁均只装客户端。
3. 启用原版压缩包 `Bliss_v2.1.2_(Chocapic13_Shaders_edit).zip`，在启动器的 JVM 参数加 `-Dafterglow.shaders=reuse`，重启游戏。请勿解压或改名。光影包和第三方模组需自行准备。
4. 兼容补丁校验包名及 SHA-256，匹配名单见 [BlissBridge.java](tools/live/bliss/BlissBridge.java)。未匹配时不会强制接管 Iris，建议移除该参数和兼容补丁，恢复默认分离模式。原版天空或不使用光影时无需安装补丁。

### 0.1.1 首次发布时的检查

- 使用 JDK 21 和本地 NeoForge 21.1.268 类路径编译主模组及两个客户端补丁。Minecraft ShaderInstance 链接通过，所有 14 个 uniform 均可用。Iris 工厂选择、飞行预报、船体数据映射和观星台结构检查通过。
- RTX 4070 离屏对比两套着色器的九组视角，覆盖三颗星球、极点、经线接缝、方形星球、夜面、自定义原图和远景。安装 ModernGL、numpy 和 Pillow 后执行 `python tools/preview_orbit.py` 可重新生成近轨预览。
- Bliss 实机对照使用球形星球和独立新世界。测试程序从主世界 Y 19,800 载人起飞，进入深空，再将轨道插入铜锈庭半径的 1.035 倍处，设置返航轨道后由原模组完成跨维。到达约 Y 18,998，减速到 Y 18,733 取景。原座椅与乘员、伪装方块、箱子和 Sable NBT 复核通过。该测试没有从地面全程手动飞行。朱砂和暮林星在首次发布时只检验了离屏画面。
- 两版日志均有 Sable 对 `copycat_catwalk` 物理条目和跨维旧子区移除包的报错。本次普通伪装方块与乘员检查通过，仍可能出现短暂停顿。

- 默认分离模式也使用独立实例实测，进入深空和铜锈庭时 Iris 报告原生管线，[再入舷窗截图](preview/low-split.jpg)可和上面的光影模式对照。

## Iris 和光影

默认可保持主世界光影开启。进入深空、铜锈庭、朱砂时，扩展请求 Iris 为对应维度单独创建原版渲染管线，由余晖绘制星空和星环。回到主世界时由 Iris 加载所选光影。在暮色森林也沿用 Iris 自己的选择。此方案不会写入光影 ZIP、修改 Iris 设置或替换原模组 JAR。

检查过的 Bliss 2.1.2、Complementary Reimagined / Unbound r5.9.3、BSL 10.1.3 + Clrwl 1.0.5 均把通配维度指向主世界光影。太空沿用这类设置可能出现地表云层、天空或雾。映射规则见 [Iris 的 dimension.properties 文档](https://shaders.properties/current/reference/miscellaneous/dimension_properties/)。

在启动器的 **JVM 参数** 中任选一项，完全退出后再启动。未配置时使用第一项。

| 参数 | 作用 |
| --- | --- |
| `-Dafterglow.shaders=split` | 默认。保留地表世界的现有光影，深空和两颗示例星球使用余晖。 |
| `-Dafterglow.shaders=reuse` | 需另装兼容补丁，保留匹配的光影包并在其渲染后绘制星空与行星。 |
| `-Dafterglow.shaders=pack` | 把维度选择全部留给 Iris。有光影管线时停用余晖的天空、星环和画面淡化。适合已经给太空编写专用程序的光影包。 |
| `-Dafterglow.shaders=off` | 关闭余晖的渲染增强，保留飞行修复、数据包、遭遇战和上游渲染。用于排查。 |

新增星球需要隔离光影时，用以下参数指定完整名单。这里的 ID 指目标维度，须手动保留原有项目。

```text
-Dafterglow.spaceDimensions=rocketnautics:deep_space,afterglow:verdigris,afterglow:cinnabar,example:ember
```

未装 Iris 或处于无光影状态时，余晖可以自行渲染。光影实际生效或正在绘制阴影时，余晖不向对应画面插入自定义着色器，也不复制主画面做过渡。切换到不同渲染管线可能发生短暂停顿或光影重编译。没有光影时，跨维过渡复用上一帧画面，等待目标天空和玩家区块后淡出约 320 毫秒，最长等待约一秒再开始淡出。低帧率、网络较慢、切换到没有余晖天空的维度均可能看见停顿。

- **黑屏或重影**　先在 Iris 内暂时关闭光影复测。如果只在分离模式复现，改用 `pack`。若飞船本身材质异常，可用 `off` 区分渲染层与物理模组问题。Sable 在启动时也会提示自身与 Flywheel 的光照及着色器覆盖风险。
- **球形构图**　在 `config/rocketnautics-server.toml` 的 `[Space]` 中设 `planetShape = "SPHERE"`。若存档有自己的覆盖配置，以存档为准。客户端 `config/rocketnautics-client.toml` 的 `[Visuals]` 可保持 `enableCustomSky = true`。示例预览采用球形设置，默认立方体也有独立求交路径。

## 暮林星和其他维度

![暮林星的程序化轨道预览](preview/gloam.png)

可选包 `Afterglow-Twilight.zip` 需要 Twilight Forest，验证版本为 1.21.1-4.7.3196。它仅注册一颗名叫 `gloam` 的天体，指向原维度 `twilightforest:twilight_forest`。原地形、结构、生物群系、天空效果、日时和重力配置仍由原模组管理。没有安装暮色森林就不要启用此包。

- 从暮色飞到 Y 大于 3200，或从深空进入暮林星的转移层。再入高度约 Y=2200。需要自己操作下落，不会自动选择安全空地。轨道取景可用 `/rn orbit gloam 3050000`，该命令仅移动玩家。
- 暮色地形范围为 Y=-32 至 255。飞行物体可在建造上限上方活动。Sable 船体的内部存储高度另算。深空有 24 个区块节，暮色有 18 个，迁移时将中间节对齐，重建变化的高度图。深空第 3 至 20 节能映射到暮色第 0 至 17 节。
- 自动再入前检查目标维度、较矮维度能否容下已加载的船体与连接组。超限或有待加载船体时跳过本次降落，保留深空实例并提示乘员。轨道仍在运动，请及时调整航向。直接调用底层迁移函数不会经过再入检查。
- 进度检查沿用暮色的传送门前置进度，创造与旁观乘员豁免。原有群系惩罚、区域保护继续由暮色模组执行。轨道入口不经过暮色传送门寻找安全出生点的流程，可能进入尚未解锁的群系。未实测自定义进度锁、多人组队及原传送门全流程。
- 用 [暮色适配示例](compat/twilightforest/data/afterglow/universe_planets/gloam.json) 接入其他维度时，复制到自己包中的 `data/<命名空间>/universe_planets/`，改唯一的 `name`、轨道、半径和 `linked_dimension`。已有模组维度无需再提供 `dimension` 或 `dimension_type`。保留原生天空可设 `render_universe_in_dimension` 为 `false`，不填日时控制器。双向通行用 `all`，单向可用 `to_space` 或 `to_dimension`。按目标维度另查禁飞、传送限制、世界边界和进度条件。未对其他模组作通用兼容承诺。

## 0.1.0 历史验证

| 验证 | 结果与边界 |
| --- | --- |
| NeoForge 21.1.268 数据加载 | 基础星系加两颗新星体共 8 颗。暮色包启用后 9 颗。两组维度、重力、地形、结构生成和双向链接通过。 |
| 船体与物品 | NeoForge GameTest 让同一艘 Sable 船按主世界 → 深空 → 铜锈庭 → 深空 → 暮色森林 → 深空 → 主世界完成 6 次底层迁移。每段间隔 4 刻并保持相关区块加载。每段都核对 Copycats+ 3.0.9 的普通伪装方块、金块材质、消耗物、关闭的连接纹理、17 颗自定义名称钻石、箱子自定义数据和船体 `user_data`。每段清除原船，目标只有一艘同名船。 |
| 自动转场 | 同一测试另将无人船置于主世界 Y=20040，物理监听器自动将其转到深空。把轨道设置在暮林星再入边界内，轨道更新自动完成再入，验证 Y=2200 附近与上述 NBT。没有模拟全程推进或真人驾驶。 |
| Boss 与奖励 | 在服务端用模拟玩家验证观星台交互、祭坛定位、单实例、狂暴与脉冲、击杀、奖励箱、归航镜属性和防重复领取。 |
| 渲染 | RTX 4070 上由 Minecraft ShaderInstance 加载发行 JAR，编译、链接并核对 13 个 uniform、采样器及顶点输入。实际 Iris 1.8.14-beta.1 和 Sodium 0.8.13 类完成三种模式各 7 次管线选择测试，另核对 Iris 注入位置。未进入完整光影客户端验证最终合成和帧率。 |
| 预热与坐标 | 8 次球形或立方体、不同倍率的再入预测命中轨道重放结果。另测计划刻、辅助光源、附件的位移与逆变换。 |

**边界与已知问题**　同一游戏刻内立即反复调用底层迁移函数时，早期测试曾读到默认伪装材质。请避免用脚本在同刻连续传送同一艘船。Sable 在这组模组中报告未识别的 `copycats:copycat_catwalk` 物理条目，测试使用的普通 `copycats:copycat_block` 通过，未覆盖全部变体。测试服务器离线运行，日志有无法请求会话公钥的记录。

座椅尚未到达时，扩展会对原 UUID 最多等待 20 刻，在乘员仍在附近且未按潜行时尝试复乘。换 UUID、座椅消失、多人同时操作、活动机械、复杂连接和速度连续性仍需按船型验证。上游会拆解运动中的 Create 机械，详见 [船体限制](PLANETS.md)。建议在新建存档中先试飞。

## 重现检查

源码构建完成后，在拥有对应 Gradle 缓存的 Windows 开发环境下运行以下命令。替换所有尖括号路径。GameTest 只在工程的临时世界运行。图形检查还需本地 Minecraft 的 LWJGL 3.3.3 Windows 原生库。

```powershell
pwsh -File tools/offline.ps1 check -FlightMods "<模组所在的 mods 目录>"
python tools/build_observatory.py --check
python example/tests/verify_flight.py --sable deps/sable-neoforge-1.21.1-2.0.6.jar
python tools/plot-tests/verify_plot.py
python tools/combat/run.py --flight-mods "<上述 probe 输出的 mods 目录>" --copycats "<Copycats+ JAR>" --twilight "<暮色森林 JAR>"
python tools/gl/check.py "<JDK 21 目录>" "<Minecraft libraries 目录>"
python tools/gl/iris.py "<JDK 21 目录>" "<含 Iris 和 Sodium 的 mods 目录>"
```

预览从同一 GLSL 和程序化纹理离屏绘制。安装 Python 的 moderngl、Pillow、numpy、imageio-ffmpeg 后运行 `python tools/preview.py --video` 可重绘 16 秒视频。游戏内天体方位、光照和着陆方向由实时轨道决定。
