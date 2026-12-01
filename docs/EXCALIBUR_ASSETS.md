# 誓约胜利之剑与阿瓦隆的特效、音效来源

三套特效素材均由 Kenney Vleugels 发布，下载档案内各自的许可证均标为 CC0 1.0。1.20.56 公开版的圣剑音轨也由这些素材混制，JAR 与实机演示里听到的是两段无人声蓄力音效。游戏从本地 JAR 加载贴图与声音，离线游玩也可以触发。金色光束、聚光、剑风与护界的形状和时序在本模组内组合。

| 素材包 | 作者页面与下载档 | 下载 ZIP 的 SHA-256 |
|---|---|---|
| Particle Pack | [Kenney 发布页](https://kenney.nl/assets/particle-pack) · [作者上传的下载档](https://opengameart.org/sites/default/files/kenney_particlePack.zip) | 163b839ba7f62f8a420da93a62beaa80013588d5d6b1eb30841e1a553635ad70 |
| Sci-Fi Sounds | [Kenney 发布页](https://kenney.nl/assets/sci-fi-sounds) · [作者上传的下载档](https://opengameart.org/sites/default/files/sci-fi_sounds.zip) | 119340f351a5098ad814f78719438c0da355a9ce8a4c8a3af6a8d48aa3d49e04 |
| RPG Sounds | [作者发布页](https://opengameart.org/content/50-rpg-sound-effects) · [作者上传的下载档](https://opengameart.org/sites/default/files/RPGsounds_Kenney.zip) | 3ae398ad63e293f9c450bda22d5d81c3af69c74df66fc1400f33c012c0bbc231 |

Particle Pack 的滤镜模板另署名 Indigo Ray、Craig Nisbet、Zoltan Erdokovy、Heliagon、ThreeDee、Killst4r、Tim2501。三个下载档所附许可原文已收录在源码和 JAR 的目录 `META-INF/licenses/excalibur`。[CC0 1.0 法律文本](https://creativecommons.org/publicdomain/zero/1.0/legalcode)

## 贴图

《Fate/stay night [Unlimited Blade Works]》第 7 话官网的 Saber 近景里，紧握的手套前能看见夜景，手套下方只有几缕灰白空气。ufotable 的 Saber 番宣短片提供了挥动与交锋的节奏参考。Good Smile 的「約束された勝利の剣」与 Parfom Saber 商品图展示从侧面绕行剑轴的长卷边，以及风带之间的空隙。[动画第 7 话与剧照](https://www.fate-sn.com/ubw/story/08.html) · [ufotable 的 Saber 番宣](https://www.youtube.com/watch?v=jyH7wWmjcpQ) · [Good Smile 1/7 Saber](https://www.goodsmile.info/en/product/2780/) · [Parfom Saber](https://www.goodsmile.info/en/product/6183/)

模组用 Kenney 的 `slash_03.png`、`trace_02.png`、`trace_06.png` 和 `flame_03.png` 制作风王结界。两股青白风纹贴着不可见剑身向剑尖卷动，每股都有较亮的卷边和半透明的薄面。内层另有更细的气流，透过间隙可以看到背景。两层风壳合计 234 个四边形，左右手和两种人称均沿用圣剑的模型变换。挥动最快时，剑身中段、近剑尖和下段各拖出一条收尖的风痕，另加 54 个四边形。内外层与挥剑风痕从同一张动画贴图取样，共用一个材质。每帧 128×128，36 帧在 1.8 秒内循环。向生成脚本传入原素材包的 PNG 目录，即可重建动画和网格。[风压资源生成脚本](../tools/fate/excalibur_wind.py)

按住聚风时，三股气流在护手与剑尖之间盘旋，主风带亮边背后带一层淡青色薄面。松手释放风王铁槌后，三股长短不同的尾流追在前缘的三段卷边风弧之后。约第 2 至 11 刻，两道大小错开的冷白风拱在前方扫过，拱心透出背景。双拱形状取自原片 0:46 和 5:34 附近反复出现的画面，每道用 12 个四边形。整发风王铁槌每帧最多提交 99 个四边形，手中聚风最多 32 个，两者共用世界特效图集。圣剑解除隐匿时，灰白旋风先散开，随后显出象牙白的闪点和金色光圈。[第一次双拱](https://www.bilibili.com/video/BV1J8xt62EjJ/?t=45) · [第二次双拱](https://www.bilibili.com/video/BV1J8xt62EjJ/?t=334)

从 Particle Pack 的 PNG 原图提取亮度作为透明度，避免四周出现黑色方块。将选定图形缩放到 128×128，拼成 512×512 图集，运行时用顶点颜色着金、象牙白、薄荷白或灰白色。成品位于 `assets/starcrowndoll/textures/effect/excalibur.png`。

| 格号 | 原文件 | 游戏中的用途 |
|---|---|---|
| 0 | trace_07.png | 从中心裁切一条连续横截面，再旋转拉伸，用于圣剑光束、风轨和护界光环的软边 |
| 1 | trace_02.png | 旋转为横向 streak，作为光束落点的飞散光线 |
| 2 | slash_01.png | 风压近战命中 |
| 3 | star_06.png | 剑锋闪光、光束落点 |
| 4 | circle_05.png | 聚光核心与落点外晕 |
| 5 | twirl_03.png | 风王结界切换时的旋涡 |
| 6 | circle_02.png | 圣剑显形时的光圈 |
| 7 | fire_01.png | 光束前端的爆发纹理 |
| 8 | scratch_01.png | 显形圣剑近战命中 |
| 9 | magic_01.png | 阿瓦隆护界的金色纹章 |
| 10 | magic_05.png | 聚魔力的光点、飞散碎光与阿瓦隆治疗 |
| 11 | smoke_09.png | 剑身切换时的气流与真名解放的冲击纹 |
| 12–15 | 原创程序纹理 | 同一幅 128×128 的周期金丝纹横向重复四次，让举剑冲天时的开口扇形光焰呈现纵向流动的金丝 |

## 真名解放的落点

这次预览的真名解放画面取自同一段 B 站模组演示中的两次施放，约在 1:03–1:17 和 7:23–7:36。第二次施放较容易看清地面的琥珀色环流、剑前的斜向闪芒，以及离开前景剑束后仍在远处旋转的金柱。风王结界另以 8:25–8:37 的片段为参照，隐形剑轴上可见断续的蓝白风丝，解封时先掠过浅青风片，再亮起金环。[第一次施放](https://www.bilibili.com/video/BV1J8xt62EjJ/?t=63) · [第二次施放](https://www.bilibili.com/video/BV1J8xt62EjJ/?t=443) · [风王结界演示](https://www.bilibili.com/video/BV1J8xt62EjJ/?t=505)

早期版本的演出参考了《崩坏：星穹铁道》官方 Saber 角色前瞻中的终结技动图。动图后段先出现十字闪芒与圆顶外缘，随后金色光带缠绕亮柱升起。[官方 Saber 角色前瞻](https://www.hoyolab.com/article/39875225) · [官方《走近星穹》Saber 演示](https://www.youtube.com/watch?v=yPxdsZ36LXc)

1.20.56 使用本机《崩坏：星穹铁道》4.7.0 的两份资料校准。游戏内联动指南 `StreamingAssets/Video/Windows/Guide/Activity_Fate_Guide_SaberShowVideo.usm` 的第 150–256 帧展示了剑面闪芒、上宽下尖的金色光焰、横向斩光和命中后的大金环。这段画面以 30 帧/秒播放。设计数据 `Persistent/DesignData/Windows/73b3d10f574211fe5df50448d5b2ecb7.bytes` 内的 `Skill03` 将武器、命中、预爆、主爆和环境亮光分别挂在不同节点。首个命中特效、预爆、主爆和最后的镜头闪光依次位于原动作的 62.85%、63.55%、67.99% 和 69.71%。

显形圣剑开始蓄力时，持剑者周围七格半径内最多浮起 48 枚金色与象牙白主星，使用剑身的同一格 `magic_05.png`。光点按圆盘面积均匀分布，从实际地面起飞。第一段吟唱响起后，36 枚主星从各自落脚点错落上升，少数越过头顶。另有 12 枚在约 0.9 秒内逐渐转向持剑者，沿短弧线收拢到头部附近，拖出细金尾迹。每枚主星上方还有一枚更小的副星，二者错开闪烁，整场最多绘制 96 枚星点。玩家移动时，后续光点在新位置周围生成。

原片 7:23–7:28 的地面仍能看清草色，宽阔的琥珀色流纹上只有局部波峰发亮。游戏按方块碰撞表面的高度绘制流纹，蓄力开始后的前 7 刻逐渐显出。烟金色的薄纹连续铺在波峰之间，边缘在地面上散开。波心留出 0.36 格，基础波速为每秒 2.5 格，相邻波峰间距约 2.35 格，最远延至 6.8 格。旋纹随吟唱向内收紧，和贴地向外流动的波纹交错。剑光冲天时，八瓣长短不一的金色溅光从持剑者脚下放射出去。地表流纹持续到释放或中断。[地表着色器](../src/main/resources/assets/starcrowndoll/shaders/core/excalibur_ground_ripples.fsh)

原片 1:08.8 左右，竖直的剑刃呈珍珠白色。到 1:09.25–1:09.6，斜向十字从护手附近突然撑开。1:10.4–1:12.2 可见根部很窄、向上张开的扇形光焰，中间流过白金色亮丝，两翼呈橙金色。随后光焰收回剑周，聚成一团紧贴剑身的金光。

第一、第三人称所见的白金剑刃都是原圣剑 OBJ 的 `part_1`。显形圣剑进入蓄力后，着色器按现有 UV 给刃面、剑尖和底盖加上自发光。原网格的法线参与亮度计算，转动时仍能分辨剑脊和两侧斜面，护手和剑柄沿用各自的材质。发光分 64 档，蓄力开始约 12 刻时亮度达到约 63%，吟唱第 103 刻约 83%，随后 45 刻升至满亮。[剑身材质](../src/main/resources/assets/starcrowndoll/shaders/core/excalibur_gold.fsh)

游戏以第一段吟唱的起点计时。前约 98 刻以白刃为主，第 98–109 刻出现斜向十字，在第 103 刻（5.15 秒）开始举剑。约第 105–150 刻，扇形从近护手的剑刃张开。第 150–159 刻扇形收窄，剑周金光持续到下劈。第一人称的扇形沿手中剑轴展开，第三人称沿世界竖直方向升起。个人预览沿用日语原录的两段语音及两秒停顿。第 232 刻（11.60 秒）由服务端按玩家最终瞄准方向发射，射程最多 64 格、基础伤害 40、冷却 15 秒。

原片中，前方光锥在约 1:12.6 或 7:32.0 压向目标。约 1:13.5 或 7:32.9，近束上方闪过斜向四芒。远端随后短暂出现白金色锯齿半冠，再升起竖直金柱和橙色宽螺带。近束先散去，远柱及底部的低矮金环还保留片刻。以下刻数从服务端发射的瞬间重新计时。

| 发射后 | 游戏中的画面 |
|---|---|
| 0–16 刻 | 金色剑束沿瞄准方向射出，束尾从第 5 刻起离开剑尖向前收拢。束身有 24 个分面和三道短折光，第 10–16 刻束头上方闪过斜向四芒。 |
| 16–24 刻 | 远端第 16 刻亮起带 11 个短齿的白金半冠，基准半径为 12 格。命中方块时，镜头随起爆产生一次强震。横束在第 24 刻收尽。金柱在第 19–24 刻升至 32 格，柱身基础宽度参数为 9。 |
| 24–84 刻 | 橙色螺带绕柱约 2.85 圈。命中方块时，外侧地表冲击波向外传播一次，到柱光消失时抵达 32 格坑沿。内圈在柱脚周围约 15 格范围内循环。镜头维持低频震动，第 78–84 刻随金柱淡出。整段释放画面约 4.2 秒，其中命中后的震动持续约 3.4 秒。 |

默认从吟唱开始使用 Minecraft 原版第三人称背视，玩家可照常转动视角。84 刻释放尾相结束后，游戏还原施放前的视角。中途按 F5 会立即交回视角选择。若在客户端关闭 `excaliburReleaseCamera`，整个过程沿用玩家所选视角。

地面、墙壁和天花板上的接触效果按实际碰撞面定向，空中射程终点也能形成悬空金柱。沿途伤害在服务端发射时结算，每次最多显示八处命中闪光。光束命中方块后，服务端在落点半冠亮起的第 16 刻触发爆震。

## 声音

下表中的音效均为 44.1 kHz 单声道 Ogg Vorbis，可依游戏内位置进行声像定位。混音对采样作了剪辑、变调、分频、增益包络和部分回声处理。文件位于 `assets/starcrowndoll/sounds/excalibur`。音效事件、字幕键信息见同一资源包的 `sounds.json`。

| 成品文件 | Sci-Fi Sounds 采样 | RPG Sounds 采样 | 用途 |
|---|---|---|---|
| veil.ogg | thrusterFire_001, forceField_002 | — | 风王结界隐匿 |
| reveal.ogg | forceField_001 | drawKnife2 | 解除结界 |
| wind_charge.ogg | thrusterFire_000 | cloth2 | 风压起势 |
| charge.ogg | forceField_004, spaceEngineLow_001 | — | 魔力聚集起势 |
| wind.ogg | thrusterFire_003, lowFrequency_explosion_001 | knifeSlice | 风王铁槌冲击 |
| beam.ogg | laserLarge_001, lowFrequency_explosion_000, thrusterFire_004, forceField_004 | — | 从剑前释放的金色光束 |
| impact.ogg | explosionCrunch_002, lowFrequency_explosion_000 | — | 射向空中时，光束尽头的轰鸣 |
| solid_impact.ogg | 原创合成 | — | 真实方块落点延迟 16 刻的爆震 |
| slash.ogg | impactMetal_002 | knifeSlice2 | 命中与弹开投射物 |
| sanctuary.ogg | forceField_000, forceField_004, spaceEngineLow_002 | — | 阿瓦隆展开 |
| heal.ogg | forceField_003 | handleCoins2 | 治疗生效时的短提示音 |

### 落点爆震

真名光束碰到地面、墙壁或天花板时，服务端在光束发出后第 16 刻播放一次 `starcrowndoll:excalibur_solid_impact`，与落点亮起对齐。爆震的收听半径为 88 格，强度由「玩家」音量滑杆控制。施法者处在圣剑演出镜头时保留碰撞点方位，旁观者按真实世界位置听到声音。关闭地形破坏也能听到爆震。

音轨长 2.80 秒（123,480 帧）。起音用宽频裂响，随后是从 120 Hz 下沉到 43 Hz 的冲击和几层不同频带的碎响。五次回响逐步吸收高频并衰减。使用 Python 3 的标准库和支持 libvorbis 的 FFmpeg 即可从固定随机种子重建。[落点爆震合成脚本](../tools/fate/excalibur_solid_impact.py)

```powershell
python tools/fate/excalibur_solid_impact.py
```

## 公开版的双段蓄力声

公开版的 [`chant.ogg`](../src/main/resources/assets/starcrowndoll/sounds/excalibur/chant.ogg) 由同目录的 `charge.ogg`、`sanctuary.ogg` 与 `reveal.ogg` 混制。第一段从低沉的蓄力声上升，举剑时叠入护界的高音。5.77 至 7.77 秒之间静默两秒，随后蓄势声再次响起，11.60 秒下劈发射时可听见金属亮音。导出格式为 48 kHz 单声道 Ogg Vorbis，全长 583,369 个采样帧（12.15352 秒）。JAR 的音频署名随附在 `META-INF/licenses/excalibur/Excalibur-Audio.txt`。

在仓库根目录运行下列命令可重建公开音轨。脚本读取已随源码提供的三项空间音效。[双段音效生成脚本](../tools/fate/excalibur_public_audio.py)

```powershell
python tools/fate/excalibur_public_audio.py
```

## 个人日语资源包

若自行备有获准个人使用的两份 WAV，可以在本地生成用于 Minecraft 1.20.1 的日语资源包。录音来自《崩坏：星穹铁道》与《Fate/stay night [Unlimited Blade Works]》联动中 Saber 的两条角色档案语音，配音为川澄绫子（川澄綾子）。文件编号用于核对输入，录音及其使用权归相应权利方。公开仓库、JAR 和演示视频均使用上节的 Kenney 音效。[联动官方声优信息](https://www.hoyolab.com/article/39914593)

| 顺序 | 档案事件 | WEM ID | 已核对的 4.7.0 来源 | 单声道 PCM 帧数 |
|---|---|---|---|---:|
| 1 | 选择终结技 | `432944184` | `VoBanks7.pck` | 282,853 |
| 2 | 普通速度释放终结技 | `877602325` | `VoBanks5.pck` | 216,649 |

1. 准备两段 48 kHz、16 位单声道 PCM WAV，并安装 Python 3 与支持 libvorbis 的 FFmpeg。
2. 在仓库根目录运行下面的命令，将输入路径替换为自己的 WAV。脚本会核对音频格式、帧数和 PCM 的 SHA-256，然后写出 ZIP。[本地资源包生成脚本](../tools/fate/excalibur_chant.py)

   ```powershell
   python tools/fate/excalibur_chant.py 432944184.wav 877602325.wav --resource-pack Saber-JP.zip
   ```

3. 在 Minecraft 客户端进入「选项 → 资源包 → 打开资源包文件夹」，把 `Saber-JP.zip` 复制进去，在资源包列表中启用。若其他资源包也替换了圣剑音轨，将本包移至其上方。停用本包便恢复公开版音效。

个人资源包保持原语速，将第二份 WAV 放在第 366,720 帧，首段结束与呼名起声之间恰有两秒。两种音轨都使用同一个声音事件，光束均在蓄力开始后 11.60 秒发射。
