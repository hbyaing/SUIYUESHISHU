# 誓约胜利之剑与阿瓦隆的特效、音效来源

风王结界、阿瓦隆与普通攻击的音效采用 Kenney Vleugels 的 CC0 1.0 素材。风王结界与风王铁槌的流动纹理由本项目生成。真名解放沿用原始日语录音，另有一项程序合成的爆破声。

| 素材包 | 作者页面与下载档 | 下载 ZIP 的 SHA-256 |
|---|---|---|
| Particle Pack | [Kenney 发布页](https://kenney.nl/assets/particle-pack) · [作者上传的下载档](https://opengameart.org/sites/default/files/kenney_particlePack.zip) | 163b839ba7f62f8a420da93a62beaa80013588d5d6b1eb30841e1a553635ad70 |
| Sci-Fi Sounds | [Kenney 发布页](https://kenney.nl/assets/sci-fi-sounds) · [作者上传的下载档](https://opengameart.org/sites/default/files/sci-fi_sounds.zip) | 119340f351a5098ad814f78719438c0da355a9ce8a4c8a3af6a8d48aa3d49e04 |
| RPG Sounds | [作者发布页](https://opengameart.org/content/50-rpg-sound-effects) · [作者上传的下载档](https://opengameart.org/sites/default/files/RPGsounds_Kenney.zip) | 3ae398ad63e293f9c450bda22d5d81c3af69c74df66fc1400f33c012c0bbc231 |

Particle Pack 的滤镜模板另署名 Indigo Ray、Craig Nisbet、Zoltan Erdokovy、Heliagon、ThreeDee、Killst4r、Tim2501。三个下载档所附许可原文已收录在源码和 JAR 的目录 `META-INF/licenses/excalibur`。[CC0 1.0 法律文本](https://creativecommons.org/publicdomain/zero/1.0/legalcode)

## 贴图

《Fate/stay night [Unlimited Blade Works]》第 7 话官网的 Saber 近景里，紧握的手套前能看见夜景，手套下方只有几缕灰白空气。ufotable 的 Saber 番宣短片提供了挥动与交锋的节奏参考。Good Smile 的「約束された勝利の剣」与 Parfom Saber 商品图展示从侧面绕行剑轴的长卷边，以及风带之间的空隙。[动画第 7 话与剧照](https://www.fate-sn.com/ubw/story/08.html) · [ufotable 的 Saber 番宣](https://www.youtube.com/watch?v=jyH7wWmjcpQ) · [Good Smile 1/7 Saber](https://www.goodsmile.info/en/product/2780/) · [Parfom Saber](https://www.goodsmile.info/en/product/6183/)

### 1.20.81 的解封动作与战斗衔接

解封使用手持圣剑的原始 OBJ。渲染时沿护手至剑尖移动截面，对跨过截面的四边形插值位置、UV 和法线。风丝、金色亮边与截面共享进度，主副手和光影下均跟随实际剑身。隐剑起手时先聚风，约在吟唱起点开始显形，约一秒后到达剑尖，余风随后消散。已经显形时跳过这段动作。

风压在服务端沿发送给观察者的起点、终点和飞行时间逐段结算。新增突进、斩击、完美格挡效果复用已有纹理和音频。真名解放沿用原声和单次落点爆破，回到隐剑时不额外播放封剑音效。联机需要两端使用 1.20.81，避免技能状态不同步。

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

### 1.20.79 的真名解放

[程序纹理脚本](../tools/fate/excalibur_radiance.py) 生成 `excalibur_radiance.png`，有 16 条光效纹理。采样随施法时间滚动，光屑、剑刃流光、落点光幕和冲击波共用图集。第一人称取手中模型的护手与剑尖位置，第三人称取玩家实际挥剑时的剑身位置。光影环境下先记录屏幕中的剑轴，再在合成后绘制半透明光效。地表反光使用场景深度与碰撞面方向，不会改变世界时间。

| 吟唱开始后 | 动作与光效 |
|---|---|
| 0–103 刻 | 脚下出现随视角变化的水面反光。多组涟漪在覆盖地形的局部着色层内叠加，地面光点上浮。 |
| 103–159 刻 | 白金束芯随举剑上升，外层金色颗粒向四周散开。剑光收回后，余下碎片逐渐落下消散。 |
| 153–232 刻 | 刃口流光逐渐收紧。下劈的剑痕按实际剑身轨迹绘制，服务端在第 232 刻按最终瞄准方向发射。 |

| 发射后 | 动作与光效 |
|---|---|
| 0–16 刻 | 束芯沿服务端确定的射线前进。两侧的金色光锋依次扬起，后方只留下短暂的碎光。 |
| 16–24 刻 | 终点的爆炸光和单次爆破声同步出现。底部冲击环展开，金色光柱升起。 |
| 24–84 刻 | 空中的光环随柱体升高而扩展，地面三重波纹依次扩散。光柱和余烬渐隐。释放演出共 4.2 秒。 |

默认从吟唱开始使用 Minecraft 原版第三人称背视，玩家可照常转动视角。84 刻释放尾相结束后，游戏还原施放前的视角。中途按 F5 会立即交回视角选择。若在客户端关闭 `excaliburReleaseCamera`，整个过程沿用玩家所选视角。

地面、墙壁和天花板上的接触效果按实际碰撞面定向，空中射程终点也能形成悬空金柱。沿途伤害在服务端发射时结算，每次最多显示八处命中闪光。此次增大的光柱、冲击波与两侧光浪只改变画面，不改变命中判定或地形破坏范围。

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
| solid_impact.ogg | 原创合成 | — | 爆炸光出现时播放一次，空中和方块终点共用 |
| slash.ogg | impactMetal_002 | knifeSlice2 | 命中与弹开投射物 |
| sanctuary.ogg | forceField_000, forceField_004, spaceEngineLow_002 | — | 阿瓦隆展开 |
| heal.ogg | forceField_003 | handleCoins2 | 治疗生效时的短提示音 |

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
