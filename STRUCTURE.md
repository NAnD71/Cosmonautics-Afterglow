# 子午观星台

![观星台 NBT 的程序化材质预览，背景为示意图](preview/observatory.png)

在铜锈庭的山脊上找一枚立起的金环。沿四面的白色石英阶梯走上圆台，中央橙色铜雕就是祭坛。四座塔的内侧各有一条梯子，从树梢或飞艇登上斜环的玩家也可以沿梯返回地面。中央上空留给飞行器和观星视线。

## 玩法

1. 在非和平难度，用有建造权限的玩家主手右键中央的涂蜡雕纹铜块。建议空手使用。祭坛转为哭泣的黑曜石，司辰者 · 铎星在其上方现身。
2. 留意地面金色刻度和脉冲粒子。脉冲以祭坛为中心，半径 8 格。听到预警音，沿任一条白色指针向外冲，站到距中心约 10 格处。四座塔之间的外圈留有连续的回避空间。
3. 司辰者血量降至 45% 时进入狂暴阶段，预警加快。击败后回到祭坛领取奖励。每座观星台的该场遭遇全服共享，胜利记录保存在存档中，重放铜块无法重置。
4. 奖励箱必出一支「归航镜 · 子午线」。这是附带星辉和专属铭文的望远镜，放在副手时增加 5 格安全坠落距离、0.5 格跨步高度。另有一件随机稀有物与 3 至 5 轮补给。

示例 Boss 用原版尸壳 AI，体型为 1.6 倍、生命值 180。攻击 3、护甲 1 是**装备前的基础值**，三叉戟和金质、下界合金护甲会另外提供属性。脉冲基础伤害为 5，常规间隔 160 游戏刻，狂暴后缩短到 106 刻。调整 `pulse.radius` 时请同步调整生成器中地面金圈的内外半径。

## 在新测试世界验证

启用示例数据包、打开结构生成后新建测试世界。以下命令需要管理员权限。模板会覆盖方块并清除部分空气区域，请选用无人使用的空地。

**快速预览**。先切到创造模式并飞行。移动到目标区块后等待地形载入，再依次执行其余命令。

```mcfunction
/gamemode creative
/execute in afterglow:verdigris run tp @s 18.5 294 48.5 facing 18.5 264 18.5
/place template afterglow:meridian_observatory 0 250 0
/execute if block 18 254 18 minecraft:waxed_chiseled_copper run say Altar OK
/tp @s 18.5 254 29.5 facing 18.5 254.5 18.5
/loot give @s loot afterglow:chests/meridian_cache
```

`/place template` 只铺设模板方块。手放的观星台缺少世界生成时登记的结构记录，因此不能用它检验 Boss 触发。最后一条命令单独验证奖励表，无需打败 Boss。

**完整测试**。启用结构生成，在铜锈庭用下列命令查找一座自然生成的观星台。

```mcfunction
/execute in afterglow:verdigris run locate structure afterglow:meridian_observatory
```

传送到返回的 X、Z 附近，找到中央铜雕，确认祭坛上方没有障碍。切换到装备齐全的生存玩家，右键两次，检查只生成一名首领。击败后检查箱子和副手属性，再次进入世界验证胜利记录。游戏内地形和朝向随种子变化。模板原点并不等于定位命令返回的坐标。

## 复制为自己的遗迹

所有路径以 `example/data/afterglow/` 为起点。可换成自有命名空间，并同步调整引用。

| 文件 | 用途 |
| --- | --- |
| `structure/meridian_observatory.nbt` | 37 × 36 × 37，局部坐标按 X、Y、Z 排列。以无旋转无镜像放置时，祭坛偏移为 (18, 4, 18)，主地板高度为 3。 |
| `worldgen/template_pool/meridian_observatory.json` | 单一刚性模板，保留模板中用于清场的空气。 |
| `worldgen/structure/meridian_observatory.json` | 在 `afterglow:verdigris_ridges` 表面按高度图放置，启用地形适配。 |
| `worldgen/structure_set/meridian_observatory.json` | 以 21 区块为间距、10 区块为最小分离参数进行随机散布。独立遗迹建议换用不同的 salt。 |
| `afterglow/bosses/zenith_warden.json` | 维度、结构、触发方块、实体、装备、脉冲和奖励箱。相同维度与结构内的各遭遇需使用不同触发方块。 |
| `loot_table/chests/meridian_cache.json` | 原版战利品表，修改 `reward.loot_table` 就可以为其他遗迹换用不同奖池。 |

在项目根目录运行以下命令。生成器只依赖 Python 标准库，`--check` 会核对模板与生成代码的一致性、唯一祭坛、净空、阶梯和塔梯。更新结构和世界生成后请用新世界或未生成的区块测试。

```powershell
python tools/build_observatory.py
python tools/build_observatory.py --check
```

可选的 `python tools/preview_observatory.py` 读取已生成的 NBT，输出 `preview/observatory.png`。渲染需要 Python 3.10+、nbtlib、NumPy、SciPy 和 Pillow。图中程序化材质、背景群山、近岸地表和光照用于展示，实际地图由世界种子、地形配方和客户端资源包决定。
