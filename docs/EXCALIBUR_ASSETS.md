# 誓约胜利之剑与阿瓦隆的特效、音效来源

风王结界、阿瓦隆与直接命中音效使用 Kenney Vleugels 的 CC0 1.0 素材。普通挥砍加入 artisticdude 和 qubodup 的 CC0 录音。风王结界与风王铁槌的流动纹理由本项目生成。真名解放沿用原始日语录音，另有一项程序合成的爆破声。

| 素材包 | 作者页面与下载档 | 下载 ZIP 的 SHA-256 |
|---|---|---|
| Particle Pack | [Kenney 发布页](https://kenney.nl/assets/particle-pack) · [作者上传的下载档](https://opengameart.org/sites/default/files/kenney_particlePack.zip) | 163b839ba7f62f8a420da93a62beaa80013588d5d6b1eb30841e1a553635ad70 |
| Sci-Fi Sounds | [Kenney 发布页](https://kenney.nl/assets/sci-fi-sounds) · [作者上传的下载档](https://opengameart.org/sites/default/files/sci-fi_sounds.zip) | 119340f351a5098ad814f78719438c0da355a9ce8a4c8a3af6a8d48aa3d49e04 |
| RPG Sounds | [作者发布页](https://opengameart.org/content/50-rpg-sound-effects) · [作者上传的下载档](https://opengameart.org/sites/default/files/RPGsounds_Kenney.zip) | 3ae398ad63e293f9c450bda22d5d81c3af69c74df66fc1400f33c012c0bbc231 |

Particle Pack 的滤镜模板另署名 Indigo Ray、Craig Nisbet、Zoltan Erdokovy、Heliagon、ThreeDee、Killst4r、Tim2501。三个下载档所附许可原文已收录在源码和 JAR 的目录 `META-INF/licenses/excalibur`。[CC0 1.0 法律文本](https://creativecommons.org/publicdomain/zero/1.0/legalcode)

## 贴图

《Fate/stay night [Unlimited Blade Works]》第 7 话官网的 Saber 近景里，紧握的手套前能看见夜景，手套下方只有几缕灰白空气。ufotable 的 Saber 番宣短片提供了挥动与交锋的节奏参考。Good Smile 的「約束された勝利の剣」与 Parfom Saber 商品图展示从侧面绕行剑轴的长卷边，以及风带之间的空隙。[动画第 7 话与剧照](https://www.fate-sn.com/ubw/story/08.html) · [ufotable 的 Saber 番宣](https://www.youtube.com/watch?v=jyH7wWmjcpQ) · [Good Smile 1/7 Saber](https://www.goodsmile.info/en/product/2780/) · [Parfom Saber](https://www.goodsmile.info/en/product/6183/)

### 1.20.85 的第一人称持剑

[调整前后](excalibur/view-1.20.85.jpg) · [拔剑、疾跑与挥砍实录](excalibur/hold-1.20.85.webp)

- 动作参考为 [TaCZ Annoying Villagers Weapons Pack v2.0](https://www.curseforge.com/minecraft/customization/tacz-annoyingvillagersweaponspack/files/6769881) 中的「传奇之刃」及[作者的更新演示](https://www.bilibili.com/video/BV14KuCz6Egc/)。实机观察了靠肩持剑、跑动时的重心变化和收势时剑面的转向。圣剑按现有模型与双手握点独立编写关键帧，保留两段交替普攻。参考包、其脚本及前置均未打入模组。
- [ExcaliburSwing](../src/main/java/dev/starcrown/ExcaliburSwing.java) 描述拔剑和两段普攻。回收时剑锋先进入画面，手腕再带宽面转回。反向挥砍的角度连续经过一整圈。
- [ExcaliburMotion](../src/main/java/dev/starcrown/ExcaliburMotion.java) 每个客户端游戏刻推进一次动作。[ExcaliburView](../src/main/java/dev/starcrown/ExcaliburView.java) 按当前画幅和步伐计算持姿，物品、手臂和剑身光效共享同一套位置。疾跑进入用 8 刻，停步回收用 10 刻。关闭原版视角摇晃时，手部不再做对应的脚步补偿。

### 1.20.84 的魔力充溢与黄金光波

[实机画面](excalibur/surge-1.20.84.jpg) · [无字冷却动图](excalibur/hud-1.20.84.webp)

圣剑沿用原来的 OBJ 和纹理。剑刃着色器按原 UV 区域保留刻纹和刃脊。光屑沿第一、第三人称的真实剑刃位置逸出。瞬移和横扫沿用现有音效。光波由贴地弧面、亮边、流丝和飞散光屑构成。客户端和服务端沿用同一扇形地面采样算法，按波前抵达时间显示和结算。

[剑刃材质](../src/main/resources/assets/starcrowndoll/shaders/core/excalibur_gold.fsh) · [光波渲染](../src/main/java/dev/starcrown/ExcaliburSunlight.java) · [地表与命中](../src/main/java/dev/starcrown/ExcaliburWave.java) · [战斗界面](../src/main/java/dev/starcrown/ExcaliburHud.java)

### 1.20.83 的手部动作

- [第一人称普攻](../src/main/java/dev/starcrown/ExcaliburSwing.java) 参考 TaCZ 近战附属包 Ancient Bladecraft Packet v1.0 中骑士剑的左右手层级、左键交替与过渡时间。两段动作均由本项目重写，采用非均匀三次 Hermite 插值。运行时无需 TaCZ、LR Tactical 或外部动作包。发布包中不含这些项目的脚本、模型、贴图或动画文件。
- [手臂绘制](../src/main/java/dev/starcrown/ExcaliburChantHands.java) 从显示模型取两个握点，分别旋转两条手臂和外层袖子。普通挥剑仍按动作进度播放声音，1.20.90 起移除普通斩击的离体弧光。强化斩的 Photon 序列帧、其他玩家的视觉时间与伤害判定保持原样。
- [第三人称握位](../src/main/java/dev/starcrown/ExcaliburGrip.java) 在原版手臂空间对齐蓝柄中点。手中网格与附着光效共用同一变换。八秒插地待机使用两条手臂的实际长度计算握点。
- [第一人称举剑](../src/main/java/dev/starcrown/ExcaliburView.java) 与第三人称共用吟唱时间轴。剑锋下落时按实际剑根与剑尖的位置采样，随手腕运动绘制白金拖尾。


### 1.20.90 的隐剑待机

[待机动作](../src/main/java/dev/starcrown/ExcaliburMotion.java) 只控制姿势。第一人称和第三人称都根据物品状态选择剑身模型。站立八秒后，双手跟随剑柄移到身前，隐剑时仅显示护手、剑柄和随动风丝。[实机慢放](excalibur/idle-1.20.90.gif)

[结界恢复](../src/main/java/dev/starcrown/ExcaliburUnseal.java) 只在收到对应持剑手的封剑事件后触发。前 22 刻内，裁切面从剑尖移到剑根。接近剑根时按模型局部坐标保留上翘的护手。最后 4 刻使用隐剑模型，接缝光逐渐消失。

普通挥剑继续使用原有的声音和命中时序。附着光、扇形拖尾和 Photon 月牙保留在魔力放出的强化斩中。

### 1.20.89 的附着光与四向月牙

[剑刃渲染](../src/main/java/dev/starcrown/ExcaliburWindBlade.java) 逐帧读取剑根和剑尖的位置。[拖尾](../src/main/java/dev/starcrown/ExcaliburSweep.java) 将相邻采样连成弧面，当前亮边贴住剑尖，旧采样随时间淡出。第一人称和第三人称分开保存轨迹，切换视角时不会把两条轨迹连起来。起手时尚未扫过的区域保持空白。

[动作编号](../src/main/java/dev/starcrown/ExcaliburEffects.java) 由服务端按玩家轮换。两次斜挑之间穿插横扫，第四次下劈。两种视角都在第 7 刻释放。[离体月牙](../src/main/java/dev/starcrown/ExcaliburMana.java) 沿用青白和金色的 Photon 序列帧，刃面角度跟随这次动作，落点由服务端给出。1.20.87 的近身扇面贴图仍保留在资源中，当前动作直接绘制剑刃扫过的弧面。

[实机慢放](excalibur/four-cuts-1.20.89.gif) · [分视角对照](excalibur/four-cuts-1.20.89.jpg)

### 1.20.87 的第三人称持剑与魔力放出

[双手动作](../src/main/java/dev/starcrown/ExcaliburGreatswordPose.java) 使用本项目编排的肩部转角、手臂伸展与剑身角度。[握位](../src/main/java/dev/starcrown/ExcaliburGrip.java) 根据当前皮肤的肩距、掌心位置和握柄间距计算两个可同时触及的握点。上半身动作分层参考了 Epic Fight 公开的 [ClientAnimator](https://github.com/Antikythera-Studios/epicfight/blob/33a4f9901cd299e5075fb5de37d6e7c0fc5a61d2/src/main/java/yesman/epicfight/api/client/animation/ClientAnimator.java) 设计。动画与运行时代码独立实现，运行时无需安装 Epic Fight。

| 层 | 单帧像素 | 图集列 × 行 | 播放方式 |
|---|---|---|---|
| 近身扇面 | 384 × 384 | 6 × 3 | 出手前开始展开，挑斩后消退 |
| 离体月牙 | 320 × 512 | 4 × 6 | 隐剑 7 刻，显形 9 刻，贴图竖轴保持世界向上 |

两层分别有青白和金色版本。四张原创 RGBA 图集已经在模组资源中。需要从原始图集重新打包时，安装 Pillow 后在项目根目录执行 `python tools/fate/excalibur_mana.py Crescent-134-Textures.zip`。源码增量包内的 `Art/Crescent-134-Atlases.zip` 含相同的四张原始图集，也可作为脚本输入。

[Photon 发射器](../src/main/java/dev/starcrown/ExcaliburMana.java) 在释放时确定两张贴图的方向，离体后不会随镜头翻滚。客户端用同一时钟控制转肩、剑尖聚光、破风声、扇面和月牙。落点和射线路径由服务端给出。近地时只对画面中的下尖做有限抬升，脚下反光读取已经加载的地形。

### 1.20.82 的魔力放出、风丝和界面

- 当时的序列帧生成脚本生成 `excalibur_mana_air.png` 与 `excalibur_mana_gold.png`。每张图集为 2048 × 1536，按 4 列、6 行排列 24 帧。单帧为 512 × 256，透明边缘用于隔离相邻帧。两套弧光、余流和飞散碎光都由脚本生成。
- [客户端发射器](../src/main/java/dev/starcrown/ExcaliburMana.java) 通过 [Photon Editor 1.1.17 Forge](https://modrinth.com/mod/photon-editor/version/a7chTVuf) 的粒子与 UV 动画接口播放主弧。强化斩沿服务器传来的路径运动，隐剑 7 刻、显形 9 刻。图集帧号与空间拖尾使用同一时钟。普通攻击不创建 Photon 发射器。
- [界面生成脚本](../tools/fate/excalibur_hud.py) 生成 `excalibur_hud.png`。技能纹章、金属边框、镶嵌底色和计时环为原创绘制。
- 主风场的片元着色器实时计算风丝亮度与边缘，曲带在三维空间收尖。结界回归时反向使用解封裁切面。双视角下劈的拖尾均由实际剑身采样生成。
- 音轨和落点时序沿用旧版。客户端收到出束事件后，在第 16 刻同时触发落点光和爆破声。

### 1.20.81 的解封动作与战斗衔接

解封使用手持圣剑的原始 OBJ。渲染时沿护手至剑尖移动截面，对跨过截面的四边形插值位置、UV 和法线。风丝、金色亮边与截面共享进度，主副手和光影下均跟随实际剑身。隐剑起手时先聚风，约在吟唱起点开始显形，约一秒后到达剑尖，余风随后消散。已经显形时跳过这段动作。

风压在服务端沿发送给观察者的起点、终点和飞行时间逐段结算。新增突进、斩击、完美格挡效果复用已有纹理和音频。真名解放沿用原声和单次落点爆破，回到隐剑时不额外播放封剑音效。联机时，两端使用相同版本的主模组。

### 1.20.80 的风王结界与风王铁槌

[风压遮罩生成脚本](../tools/fate/excalibur_wind.py) 使用 NumPy 与 Pillow 生成一张 1024×512 的八格图集。图集提供细线、分叉笔触、折面、薄纱、气团、拖尾、高光和碎片。风带的位置、弯曲、旋转和寿命由客户端计算。可在仓库根目录执行 `python tools/fate/excalibur_wind.py` 重建图集，再执行 `python tools/fate/validate_assets.py` 检查资源。

[手持风效](../src/main/java/dev/starcrown/ExcaliburWindBlade.java) 读取手持模型上的剑根和剑尖位置，按实际握持侧计算旋转。挥剑时按每刻四个采样点重建最近约 0.115 秒的剑刃轨迹，主副手、第一和第三人称分别保存历史。切换场景、瞬移或动作中断时停止连线。第一人称的局部折射会随透视和聚风强度变化。外部光影不读取光影包的场景纹理。

[风压推进与接触](../src/main/java/dev/starcrown/ExcaliburWindBlast.java) 使用服务端提供的起点、终点和命中面。风壁在最多 10 刻内到达终点，整段视觉效果最多持续 24 刻。撞墙沿切面展开，空放时尾流松散。每次释放最多检查 12 处地表，只在附近有支撑面或水面时生成扬尘或飞溅。释放时的伤害、击退、冷却和射程仍由原服务端逻辑决定。

### 圣剑和阿瓦隆共用图集

从 Particle Pack 的 PNG 原图提取亮度作为透明度，避免四周出现黑色方块。将选定图形缩放到 128×128，拼成 512×512 图集，运行时用顶点颜色着金、象牙白、薄荷白或灰白色。成品位于 `assets/starcrowndoll/textures/effect/excalibur.png`。

| 格号 | 原文件 | 游戏中的用途 |
|---|---|---|
| 0 | trace_07.png | 从中心裁切一条连续横截面，再旋转拉伸，用于圣剑光束、风轨和护界光环的软边 |
| 1 | trace_02.png | 旋转为横向 streak，作为光束落点的飞散光线 |
| 2 | slash_01.png | 旧版风压近战图块，保留槽位 |
| 3 | star_06.png | 剑锋闪光、光束落点 |
| 4 | circle_05.png | 聚光核心与落点外晕 |
| 5 | twirl_03.png | 旧版旋涡图块，保留槽位 |
| 6 | circle_02.png | 旧版显形图块，保留槽位 |
| 7 | fire_01.png | 光束前端的爆发纹理 |
| 8 | scratch_01.png | 显形圣剑近战命中 |
| 9 | magic_01.png | 阿瓦隆护界的金色纹章 |
| 10 | magic_05.png | 聚魔力的光点、飞散碎光与阿瓦隆治疗 |
| 11 | smoke_09.png | 保留的烟环图块 |
| 12–15 | 原创程序纹理 | 同一幅 128×128 的周期金丝纹横向重复四次，用于前进的金色剑束 |

## 真名解放的落点

这次预览的真名解放画面取自同一段 B 站模组演示中的两次施放，约在 1:03–1:17 和 7:23–7:36。第二次施放较容易看清地面的琥珀色环流、剑前的斜向闪芒，以及离开前景剑束后仍在远处旋转的金柱。风王结界另以 8:25–8:37 的片段为参照，隐形剑轴上可见断续的蓝白风丝，解封时先掠过浅青风片，再亮起金环。[第一次施放](https://www.bilibili.com/video/BV1J8xt62EjJ/?t=63) · [第二次施放](https://www.bilibili.com/video/BV1J8xt62EjJ/?t=443) · [风王结界演示](https://www.bilibili.com/video/BV1J8xt62EjJ/?t=505)

早期版本的演出参考了《崩坏：星穹铁道》官方 Saber 角色前瞻中的终结技动图。动图后段先出现十字闪芒与圆顶外缘，随后金色光带缠绕亮柱升起。[官方 Saber 角色前瞻](https://www.hoyolab.com/article/39875225) · [官方《走近星穹》Saber 演示](https://www.youtube.com/watch?v=yPxdsZ36LXc)

1.20.56 使用本机《崩坏：星穹铁道》4.7.0 的两份资料校准。游戏内联动指南 `StreamingAssets/Video/Windows/Guide/Activity_Fate_Guide_SaberShowVideo.usm` 的第 150–256 帧展示了剑面闪芒、上宽下尖的金色光焰、横向斩光和命中后的大金环。这段画面以 30 帧/秒播放。设计数据 `Persistent/DesignData/Windows/73b3d10f574211fe5df50448d5b2ecb7.bytes` 内的 `Skill03` 将武器、命中、预爆、主爆和环境亮光分别挂在不同节点。首个命中特效、预爆、主爆和最后的镜头闪光依次位于原动作的 62.85%、63.55%、67.99% 和 69.71%。

显形圣剑开始蓄力时，持剑者周围七格半径内最多浮起 48 枚金色与象牙白主星，使用剑身的同一格 `magic_05.png`。光点按圆盘面积均匀分布，从实际地面起飞。第一段吟唱响起后，36 枚主星从各自落脚点错落上升，少数越过头顶。另有 12 枚在约 0.9 秒内逐渐转向持剑者，沿短弧线收拢到头部附近，拖出细金尾迹。每枚主星上方还有一枚更小的副星，二者错开闪烁，整场最多绘制 96 枚星点。玩家移动时，后续光点在新位置周围生成。

原片 7:23–7:28 的地面仍能看清草色，宽阔的琥珀色流纹上只有局部波峰发亮。游戏按方块碰撞表面的高度绘制流纹，蓄力开始后的前 7 刻逐渐显出。烟金色的薄纹连续铺在波峰之间，边缘在地面上散开。波心留出 0.36 格，基础波速为每秒 2.5 格，相邻波峰间距约 2.35 格，最远延至 6.8 格。旋纹随吟唱向内收紧，和贴地向外流动的波纹交错。剑光冲天时，八瓣长短不一的金色溅光从持剑者脚下放射出去。地表流纹持续到释放或中断。[地表着色器](../src/main/resources/assets/starcrowndoll/shaders/core/excalibur_ground_ripples.fsh)

原片 1:08.8 左右，竖直的剑刃呈珍珠白色。到 1:09.25–1:09.6，斜向十字从护手附近突然撑开。1:10.4–1:12.2 可见根部很窄、向上张开的扇形光焰，中间流过白金色亮丝，两翼呈橙金色。随后光焰收回剑周，聚成一团紧贴剑身的金光。

第一、第三人称所见的白金剑刃都是原圣剑 OBJ 的 `part_1`。显形圣剑进入蓄力后，着色器按现有 UV 给刃面、剑尖和底盖加上自发光。原网格的法线参与亮度计算，转动时仍能分辨剑脊和两侧斜面，护手和剑柄沿用各自的材质。发光分 64 档，蓄力开始约 12 刻时亮度达到约 63%，吟唱第 103 刻约 83%，随后 45 刻升至满亮。[剑身材质](../src/main/resources/assets/starcrowndoll/shaders/core/excalibur_gold.fsh)

### 1.20.97 的真名解放

[程序纹理脚本](../tools/fate/excalibur_radiance.py) 生成 `excalibur_radiance.png`，有 16 条光效纹理。采样随施法时间滚动，光屑、剑刃流光、落点光幕和冲击波共用图集。第一人称取手中模型的护手与剑尖位置，第三人称取玩家实际挥剑时的剑身位置。光影环境下先记录屏幕中的剑轴，再在合成后绘制半透明光效。地表反光使用场景深度与碰撞面方向，不会改变世界时间。

| 吟唱开始后 | 动作与光效 |
|---|---|
| 0–103 刻 | 脚下出现随视角变化的水面反光。多组涟漪在覆盖地形的局部着色层内叠加，地面光点上浮。 |
| 103–159 刻 | 白金束芯随举剑上升，外层金色颗粒向四周散开。 |
| 153–232 刻 | 光柱保持展开，跟随剑身下劈。第一人称手臂伸直，两个视角的剑痕都随剑刃移动。第 232 刻按最终水平方向贴地发射。 |

| 发射后 | 动作与光效 |
|---|---|
| 0–16 刻 | 白金束芯贴地前进，向上和两侧展开。前端弧光、两侧金浪与绕束流光一起扩大，沿途逐段清除方块。 |
| 16–24 刻 | 终点的爆炸光和单次爆破声同步出现。底部冲击环展开，金色光柱升起。 |
| 24–84 刻 | 空中的光环随柱体升高而扩展，地面三重波纹依次扩散。光柱和余烬渐隐。释放演出共 4.2 秒。 |

默认沿用当前视角。启用 `excaliburReleaseCamera` 后，会在吟唱时切换到原版背视，84 刻释放尾相结束后恢复原视角。中途按 F5 可手动接管。

光束从起点水平贯穿坡地，向前约 9 格后完全展开。地形破坏范围约宽 15 格，中心最高 9 格，终点光柱从地面升起。服务端在发射时结算沿途伤害，每次最多显示八处命中闪光。关闭地形破坏后，光效与声音照常播放。

出束形态和节奏参考[《我用2亿Token做了个咖喱棒》](https://www.bilibili.com/video/BV1UNgL6nEx3/) 的夜间侧拍与白天背视镜头。几何、粒子和水面材质由本项目实现。水面只覆盖蓄力者附近有碰撞支撑的地面，使用程序化波面法线、视角反光和光柱倒影，不采样世界反射。

## 声音

真名解放只有两种声音。日语原声是 48 kHz 单声道，爆破声是 44.1 kHz 单声道，均为 Ogg Vorbis。它们位于 `assets/starcrowndoll/sounds/excalibur`。其他技能沿用原有资源。

| 成品文件 | Sci-Fi Sounds 采样 | RPG Sounds 采样 | 用途 |
|---|---|---|---|
| veil.ogg | thrusterFire_001, forceField_002 | — | 风王结界隐匿 |
| reveal.ogg | forceField_001 | drawKnife2 | 解除结界 |
| wind_charge.ogg | thrusterFire_000 | cloth2 | 风压起势 |
| chant.ogg | 日语原声 | — | 两段吟唱与呼名 |
| wind.ogg | thrusterFire_003, lowFrequency_explosion_001 | knifeSlice | 风王铁槌冲击 |
| solid_impact.ogg | 原创合成 | — | 爆炸光出现时播放一次 |
| slash.ogg | impactMetal_002 | knifeSlice2 | 直接命中、弹开投射物和黄金光波 |
| sanctuary.ogg | forceField_000, forceField_004, spaceEngineLow_002 | — | 阿瓦隆展开 |
| heal.ogg | forceField_003 | handleCoins2 | 治疗生效时的短提示音 |

### 1.20.86 的挥砍声

普攻有两个独立的破风声。横扫的 `swing.ogg` 低频较重，回斩的 `return.ogg` 起音更快，时长分别为 0.56 秒和 0.51 秒。两段都采用 48 kHz 单声道 Ogg Vorbis，可以在游戏中定位。合成使用下面三组 [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/) 录音。

| 素材与作者 | 横扫 | 回斩 | 在混音中的作用 |
|---|---|---|---|
| artisticdude 的 [Swishes Sound Pack](https://opengameart.org/content/swishes-sound-pack) · [下载](https://opengameart.org/sites/default/files/swishes.zip) | swish-8.wav | swish-9.wav | 取自为开源 RPG《Summoning Wars》创作的重挥组，降调后构成低频主体 |
| qubodup 的 [Swish Bamboo Stick](https://opengameart.org/content/swish-bamboo-stick-weapon-swhoshes) · [下载](https://opengameart.org/sites/default/files/swoshes.7z) | swosh-37.flac | swosh-19.flac | 实录空气掠过声，保留起伏，缩短底噪 |
| artisticdude 的 [RPG Sound Pack](https://opengameart.org/content/rpg-sound-pack) · [下载](https://opengameart.org/sites/default/files/rpg_sound_pack.zip) | sword-unsheathe4.wav | sword-unsheathe2.wav | 降调、滤波后轻混入刃音，避免空挥时出现金属撞击 |

在仓库根目录运行 `python tools/fate/excalibur_swing.py 素材目录` 可以重建两段声音。目录中放入上表的三个原始压缩包。脚本先核对 SHA-256，再处理采样、合成风噪和短泛音。需要 NumPy、SciPy、FFmpeg 和支持 7z 的 bsdtar。成品已随源码提供，编译模组无需另行下载素材。

客户端收到剑气事件后，按当前挥砍方向选择声音。第一人称普通挥砍最多提前两刻起音，让能量峰值落在剑刃掠过画面中心时。服务器确认直接命中后，客户端把金属声排到对应的剑气时点。没有匹配剑气时立即反馈。空挥、光束命中闪光都不会触发这层金属声。弹开投射物、黄金光波和真名解放沿用各自的触发规则。

### 日语原声与落点爆破

本版直接使用随项目提供的 `Excalibur-Saber-JA-1.20.56.zip` 内的 `assets/starcrowndoll/sounds/excalibur/chant.ogg`。录音来自《崩坏：星穹铁道》与《Fate/stay night [Unlimited Blade Works]》联动中 Saber 的两条日语语音，由川澄绫子配音。录音及相关权利归原权利方。[官方声优信息](https://www.hoyolab.com/article/39914593)

JAR 中的 Ogg 与源文件逐字节相同，长 583,369 帧（12.15352 秒），SHA-256 为 `582c788d81d070c3539684998b1ea6d03e22af197be11360cc9456e799fc8821`。原声按正常语速播放，两句的可听部分间隔约两秒。吟唱跟随施法者，延迟加入从对应位置开始，换物品打断时停止。

从吟唱开始计 11.60 秒后发射。客户端以收到的光束坐标和时间为准，在第 16 刻同时开始爆炸光和 `solid_impact.ogg`。每束光只触发一次，声源固定在光束终点，不随镜头移动。关闭地形破坏不会静音。爆破声全长 2.8 秒，只有一次起音，随后低频衰减。

### 重建原创资源

在仓库根目录执行以下命令。纹理生成需要 Python 3、NumPy、SciPy 和 Pillow。爆破声使用 Python 标准库与支持 libvorbis 的 FFmpeg 生成。两者都不会写入 `chant.ogg`。

```powershell
python tools/fate/excalibur_radiance.py
python tools/fate/excalibur_solid_impact.py
```

## 1.20.91 持剑关节

关节使用运行时读取的玩家网格和原有材质。制作台只导出姿势偏移数据，沿用项目已有的模型、贴图与音频。没有打包参考模组的动作文件或模型。
