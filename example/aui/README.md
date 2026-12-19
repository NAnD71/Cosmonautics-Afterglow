# 深空导航界面示例

本示例是 Minecraft 1.21.1 客户端资源包。它只覆盖导航界面的 HTML 和 CSS。需要 Afterglow 0.1.2、客户端补丁 0.2.16、ApricityUI 1.3.2 和项目所列的游戏依赖。无需 JavaScript、KubeJS 或额外服务端插件。

## 快速验证

1. 解压发行包内的 `Afterglow-AUI-Example.zip` 到客户端 `resourcepacks/Afterglow-AUI-Example/`，使 `pack.mcmeta` 位于解压目录根部。在游戏资源包菜单启用它并置于上方。
2. 编辑 `assets/apricityui/apricity/afterglow/flight.html`。文件末尾的 `<style>` 可以直接改字体、颜色、间距和位置。源代码仓库中的原件位于 `tools/live/bliss/assets/apricityui/apricity/afterglow/flight.html`，打包脚本自动同步。
3. 在主世界执行 `/agmark minecraft:overworld -140000 300000`。在地表仅确认标记。进入深空后，接近星球检查面板和方向提示，使用 `/agmark survey 18000` 换一个目标。
4. 修改后在「控制」设置中给“晴雪UI · 重载”绑定按键，在游戏内按下即可重新读取页面，面板随后自动恢复，无需退出世界。重新打包或更换资源包后先按 F3+T。`/agmark clear` 清除目标，`/agmark hud` 开关面板。F1 隐藏游戏界面。

## 与 Java 的约定

| ID | 内容或用途 |
| --- | --- |
| `flight` | 外层容器。Java 写入 `flight open`（入场动画）、`flight`（关闭界面后 3 秒内恢复，不重播入场）、`flight leaving`（300 毫秒离场动画）和 `flight off` |
| `mode` | 径向投影或预计再入。class 为 `normal` 或 `approach`，与显示语言无关 |
| `world` | 当前星球名称 |
| `x`、`z` | 两个独立的整数文本节点，预留负号和八位数字 |
| `lock` | 目标区域，Java 在 `lock` 和 `lock off` 间切换 |
| `bearing` | 信标的相对方向，例如右方、可见或地平线下 |
| `target` | 目标 X、Z 文本 |
| `delta` | 目标减当前位置的有符号偏差，跨目标星球时显示名称 |

保留这些 ID、`.off { display:none; }` 和 `pointer-events:none`。Java 使用 `setTextContent` 写入字段，图标、底纹和装饰请放在文本节点外。每个 ID 只出现一次。不要在根容器上另加需要常驻的类，显示状态改变时会替换 class。需要额外样式可再套一层容器。

`flight.html` 使用 `mode=gui`，1 个 CSS 像素等于 1 个 GUI 像素，面板随游戏的界面尺寸缩放。界面尺寸 6 及以上时按 5 排版后放大。默认尺寸在 1080p、界面尺寸 3 下与旧版 1920 宽布局一致。标签字号不宜小于 6px，正文不小于 8px，坐标为 11px，边框保持 1 到 2px。天体标签按面板的实际区域避让，移动或放大面板无需改代码。

面板数据由 `EntryBeacon.java` 和 `NavigationPanel.java` 提供。偏差按世界坐标轴计算。星球上的菱形准星由游戏相机逐帧投影，与 HTML 面板分开绘制。探索只产生导航目标，不传送飞船。

## NAV 01

新版补丁仅在深空可见的同星球标记旁显示水平偏差（格）。它是 ΔX 与 ΔZ 的欧氏距离取整，不含高度。预计再入使用信号黄，地表、远离星球或待同步时隐藏面板。打开聊天栏时面板和标签保持显示，其他界面会隐藏它们。除 flight 和 lock 外，mode 的 class 也会在 normal、approach 之间切换，请将固定装饰放在父容器。单独在旧版补丁上启用资源包只改变外观。

## 星图、资料页与舷窗信息

按 N 打开星图，方向键或滚轮切换天体，点击选中，空格切换天体方位与展开示意，回车查看资料。列表放不下时右侧显示滚动条。资料页的“设置信标”会在聊天栏预填当前位置或预计再入点的 X、Z（与所选星球同维度时）。深空准星指向天体约 260 毫秒后显示信息，出现提示时按 N 会选中该天体。目标与相机之间的实心船壳会遮挡卡片，透明舷窗允许观察。移动船体的玻璃判断只对导航射线生效。

 `atlas.html` 负责星图、资料页、准星提示、天体标签和信标的文字。与 `flight.html` 一起修改 body 的 font-family 可以统一字体。保留 line0 到 line63 的 ID、初始隐藏状态和 pointer-events 设置。AtlasType 按视口比例定位文字：字号和行高写在 body 上，每行只写位置、颜色和宽度，变化时才更新；放不下的文字以省略号结尾，超过 64 行时其余行改用原版字体。HUD 文字画在动作栏、标题和聊天栏之下。行星、轨道、矩阵转场和遮挡检测由游戏端绘制和计算。
