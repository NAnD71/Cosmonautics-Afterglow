# 深空导航界面示例

本示例是 Minecraft 1.21.1 客户端资源包。它只覆盖导航界面的 HTML 和 CSS。需要 Afterglow 0.1.2、客户端补丁 0.2.16、ApricityUI 1.3.2 和项目所列的游戏依赖。无需 JavaScript、KubeJS 或额外服务端插件。

## 快速验证

1. 解压发行包内的 `Afterglow-AUI-Example.zip` 到客户端 `resourcepacks/Afterglow-AUI-Example/`，使 `pack.mcmeta` 位于解压目录根部。在游戏资源包菜单启用它并置于上方。
2. 编辑 `assets/apricityui/apricity/afterglow/flight.html`。文件末尾的 `<style>` 可以直接改字体、颜色、间距和位置。源代码仓库中的原件位于 `tools/live/bliss/assets/apricityui/apricity/afterglow/flight.html`，打包脚本自动同步。
3. 在主世界执行 `/agmark minecraft:overworld -140000 300000`。应显示当前位置、目标与偏差。以 `/agmark here` 检查零偏差。进入深空检查方向提示，使用 `/agmark survey 18000` 换一个目标。
4. 修改后按 F3+T 重载资源。若旧页面仍在，退出到标题再进入世界。`/agmark clear` 清除目标，`/agmark hud` 开关面板。F1 隐藏游戏界面。

## 与 Java 的约定

| ID | 内容或用途 |
| --- | --- |
| `flight` | 外层容器，Java 在 `flight` 和 `flight off` 间切换 |
| `mode` | 地表位置、径向投影、预计再入或等待同步 |
| `world` | 当前星球名称 |
| `x`、`z` | 两个独立的整数文本节点，预留负号和八位数字 |
| `lock` | 目标区域，Java 在 `lock` 和 `lock off` 间切换 |
| `bearing` | 信标的相对方向，例如右方、可见或地平线下 |
| `target` | 目标 X、Z 文本 |
| `delta` | 目标减当前位置的有符号偏差，跨目标星球时显示名称 |

保留这些 ID、`.off { display:none; }` 和 `pointer-events:none`。Java 使用 `setTextContent` 写入字段，图标、底纹和装饰请放在文本节点外。每个 ID 只出现一次。不要在根容器上另加需要常驻的类，显示状态改变时会替换 class。需要额外样式可再套一层容器。

面板数据由 `EntryBeacon.java` 和 `NavigationPanel.java` 提供。偏差按世界坐标轴计算。星球上的菱形准星由游戏相机逐帧投影，与 HTML 面板分开绘制。探索只产生导航目标，不传送飞船。
