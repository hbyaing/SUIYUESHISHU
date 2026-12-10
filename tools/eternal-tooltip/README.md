# 永劫回归 · 物品提示底图

参考图的双道古金边、角部几何刻纹、上下菱星和低对比星尘均为独立底图。底色是从上方靛蓝、紫罗兰到下方酒红与暖琥珀的整面渐变。原生标题「永劫回归·三千万转」按实际字体测宽，在整张卡片水平居中，下设金点细分隔。纹理不含文字、样例数值、火种数量或预设共鸣状态。九宫格切片保持四角尺寸；中部跟随实际提示框。修改美术资源时可运行 `python tools/eternal-tooltip/make-atlas.py`（需要 Pillow）；游戏运行时不依赖 Python。

**客户端配置：** `config/starcrowndoll-client.toml` 的 `eternalReturnTooltipSkin`。
- `AUTO`（默认）：只装饰此物品；若 Forge Color 已有其他监听器设色，或安装了 Legendary Tooltips，则让出背景和标题排版。没有改动字体、物品附加行、JEI 比较行或定位器。
- `HOST`：彻底由原版或其他 tooltip 模组决定背景。Modpack 自带比较、固定、滚动或主题不希望叠加时优先使用。
- `FRAME`：在仍使用 Forge 原生渲染流程时强制本物品使用古金纹理。不会抢占已经取消 Pre 的界面。

Modern UI Forge 1.20.1 的平滑提示框在 Forge Pre 接管并取消原生渲染；这种情况下自然显示其自有面板和本物品的文字，不强制覆盖。仅使用字体引擎时，会保留原字体并继续显示此背景。其他完全自行绘制、或未传入物品栈的界面也保留宿主外观。不修改全局背景，不占用 Shift/滚轮。任何没有转用自定义背景的 GUI 仍使用相同的玩法文本；不会因此固定一组示例数值。

手动验收：使用 QA mod，不需要存档。在 `../work/seven-client` 中创建空文件 `enable-eternal-tooltip-qa`，以 `gradle -Pqa -PsevenVisual runClient` 启动（只启用本验收标志）。`screenshots/eternal-auto.png` 是普通物品栈经实际 Forge tooltip 入口的截图，`eternal-host-color.png` 模拟宿主先设青色背景，`eternal-control.png` 为原版时钟。默认 AUTO 下后两张应没有古金外框。


### 火种星环与佩戴星徽

HUD 从原有三角网格、法线和 4096×2048 贴图以 1152 px 超采样重新投影，长尖朝下；384、192、128、64 px 四档均直接从该母版滤出，按当前 GUI 的实际物理尺寸选用。GUI 中 0–12 帧仍从七点钟方向顺时针点亮；关闭/卸下饰品时保持原有隐藏规则。复现资源：运行 `make-coreflame-atlas.py`（NumPy、Pillow）。

佩戴用 `make-halo-markers.py` 从原始 3D 模型提取完整中央四芒星/下尖和外围十一颗星，去掉外围星之间的连弧，保留原始坐标、贴图 UV、厚度及法线；不从 HUD 贴图逆建。角色头部渲染时常驻，翅膀沿用躯干变换。运行 `check-coreflame-art.py` 可校验四个清晰度档的朝向、13 帧透度、点亮顺序和佩戴网格。

与永爱之书共鸣时，`make-halo-pearl.py` 从原始贴图裁取星标唯一使用的区域并重映为中性珍珠灰，保留原纹理细节。渲染器只为原星标切换材质并同步呼吸变色，不叠画几何体或改变黄金荆棘外环。普通状态继续原贴图。
