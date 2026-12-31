---
name: fight-remake-dev
description: fight_remake（Java17+libGDX 1.14.2 的 2D 游戏）项目的开发经验与规范。当涉及该项目的编译构建、地图/群系生成（height/BiomeSampler/BiomeBand/噪声）、区块系统（ChunkSystem）、存档（WorldInfo/CodecChunk）、出生点/玩家位置、实体与生物的新增/注册、渲染器分层与 Context 池化、贴图路径与资源加载、UI/坐标/物品/事件/渲染约定、聊天与命令系统（ChatSystem/CommandDispatcher/Registries.COMMAND/输入独占）、headless 数值验证、问题清单维护时使用。
---

# fight_remake 开发经验

## 一、项目概况

- **技术栈**：Java 17 + libGDX 1.14.2，Gradle（`projectVersion=0.0.25-beta`）。核心代码在 `core/src/main/java/`。
- **包结构职责（强约束）**：
  - `game.muxiuesd.bedrockcore`：**底层可复用框架**（与具体游戏无关）。
  - `ttk.muxiuesd`：**游戏强相关逻辑**。
  - **禁止反向依赖**：框架层不得依赖游戏层；框架需要的能力不要直接引 ttk 的工具类。
- **这是 2D 世界**：区块 16×16，世界坐标是 x/y。`Chunk.heights` 是"地形类型标量"（决定生成什么方块），**不是 Z 坐标，不参与渲染/碰撞/物理**。
  - 高度的唯一生产者 = `MainWorldChunkGenerator`；唯一持久化 = `CodecChunk`；唯一消费 = `Biome.decideBlock(height)`。
- 启动链：`FightCore.create` → 主菜单/世界列表/`MainGameScreen`（单例常驻，切档复用它）。`MainGameScreen.show()` 每次进入都 `new MainWorld`。退出世界：`WorldInputHandleSystem` → `mainGameScreen.dispose()` → `world.dispose()`。

## 二、构建与测试

- 编译（**必须加 `--console=plain`**：不加时命令行输出被偶发 kill，原因未查明，别去试；offline 用本地缓存）：
  ```
  .\gradlew.bat :core:compileJava --offline --console=plain -q
  ```
- **Headless 数值测试**（验证算法/分布，不启动游戏）：
  - 测试类写到项目外（如 `%TEMP%\opencode\gdx_src`），编译用 `core\build\classes\java\main`。
  - 需要 gdx 时从 `~/.gradle/caches/modules-2/files-2.1/com.badlogicgames.gdx/` 找 `gdx`、`gdx-backend-headless`、`gdx-jnigen-loader`、`gdx-platform-*-natives-desktop` 组 classpath。
  - **陷阱**：涉及 `Blocks`/`Biomes` 静态初始化的代码会加载贴图资源，headless 下崩溃。验证群系逻辑时**复刻公式**（不实例化 `Blocks`/`Biomes`）来统计分布/尺寸。
  - 测试完删除临时测试文件。

## 三、核心架构约定

- **注册体系**（`Registries`/`RegistryKeys`）：
  - `Identifier` 值语义（equals/hashCode 基于 id 字符串）。
  - 注册后不可改 id；同注册表 id 不可重复；方块与其方块物品共享 identifier。
  - 唯一实例元素直接注册实例（Item/普通Block）；多实例注册工厂（`EntityProvider`/`BlockEntityProvider`）或自带工厂方法。
  - 实体以 `EntityProvider` 为注册与 identifier 单一数据源。
  - 注册阶段务必把 id 写回实例（如 `Biomes.register` 必须 `biome.setId(identifier)`，否则 `getId()` 为 null 致 NPE——本项目踩过）。
- **系统分类**：`GameSystem`（整个程序生命周期，单例）/ `WorldSystem`（仅游戏游玩阶段，每世界一个）。
- **系统初始化顺序（关键，易踩坑）**：`World.addSystem` → `SystemManager.addSystem` 往 `LinkedHashMap` 里存（`SystemManager.java:18` 注释明写"使用LinkedHashMap确保初始化的顺序为添加系统时的顺序"），`initAllSystems()`（`SystemManager.java:75-79`）遍历 `this.systems.values()` 逐个 `initialize()`，`MainGameScreen.java` 每次进世界调用。**注册顺序就是初始化顺序，改顺序 = 改初始化时序**。
  - 所有系统都只在这两处注册：`world/MainWorld.java`（世界系统，共 20 个）与 `FightCore.java`（全局系统 `InputHandleSystem`/`GUISystem`/`SpatialAudioSystem`）。
  - 当前世界系统的真实插入顺序：`TimeSystem` → `EventSystem` → `PlayerSystem` → `ChunkSystem` → `ChunkRenderSystem` → `PathfindingSystem` → `EntitySystem` → `UndergroundEntityRenderSystem` → `GroundEntityRenderSystem` → `ParticleSystem` → `CameraFollowSystem` → `GroundEntityCollisionSystem` → `BulletCollisionSystem` → `WorldInputHandleSystem` → `SoundSystem` → `MonsterGenerationSystem` → `UndergroundCreatureGenSystem` → `LightSystem` → `TestSystem` → `ChatSystem`。
  - 三条会被咬的时序：①`EventSystem` 最早 → 世界事件（进世界/玩家生成/实体死亡等）的订阅必须先挂上，后注册的系统才收得到；②`PlayerSystem` 在 `ChunkSystem` 前 → 玩家数据/位置先就绪，区块再按玩家位置加载；③`EntitySystem` 在 `ChunkSystem` 之后 → 实体依赖区块已加载；④`ChatSystem` 最后 → `update` 里切屏（打开/提交/取消聊天）后，本帧不会再有更晚的世界系统继续处理旧屏/新屏输入。
  - **新增世界系统的插入位置**：渲染类系统排在两个实体渲染系统旁边；只在游玩期跑、且要用到实体/区块的系统，必须排在它依赖的系统**后面**（拿不准就按"被依赖者在前"排，不要插到 `ChunkSystem`/`EntitySystem` 之前）；需要延迟切屏的聊天/命令相关系统参考 `ChatSystem` 放在最后。
  - **目标 TPS**：`Fight.TARGET_TPS` 是游戏配置（当前默认 **60**），`FightCore.create()` 用它构造 `FixedTickClock`；`FixedTickClock` 自身默认构造值是 20（独立使用/测试时才会用到）。运行中改 TPS 用 `FightCore#setTicksPerSecond(int)`。
  - **输入独占**：模态界面（`ChatUIScreen`）在 `UIScreen` 构造时 `setInputCaptured(true)` → `GUISystem.setCurScreen` 调用 `InputBinding.setCaptured`；独占期间所有游戏绑定采样为未按下、鼠标世界坐标归零，退出后按住的键鼠抑制到物理松开，`WorldInputHandleSystem.tick` 首行直接丢弃输入。新增模态界面统一走这套，不要各自拦 `Gdx.input`。
  - **组件归属同步**：`UIScreen.syncComponentAttachment(component, required)` + `handleDelayEvents()` 幂等同步组件是否属于当前屏幕（`ChatSystem` 的 HUD 消息栏、`ChatUIScreen` 的输入框/历史/滚动条/提示层都这样管理），不要用 `visible=false` 假隐藏仍留在组件集合里。
- **信息/设置**：`Fight` 里 `Info` 常量（`WORLD_SEED`/`SPAWN_X` 等），简单配置用 `Fight.XXX.getValue()`。
- **UI 文案**：`Text.ofText(Fight.ID("xxx"))` + `assets/lang/zh_cn.json` 的 `text.fight:xxx` 键；`Text` 支持 `{0}` 占位符 + `set(index,value)`。

## 四、地图/群系生成（本项目重点，多轮迭代）

### 核心数据流
```
纯噪声 → 逐格高度 height ∈ [0,256]
  → 区块级海陆：3×3 平滑区块中心高度 vs SEA_LEVEL
  → 逐格群系：lookupLandBiome(逐格 temp, 逐格 humid, height)   // 方式A：逐格采样 → 边界沿温湿等值线自然过渡
  → 方块：biome.decideBlock(height)（高度断点分带表）
  → 存档 CodecChunk 保存 height + biome id
```

### 关键常量（`Chunk.java` / `ChunkSystem.java`）
- `LowestHeight=0`、`HighestHeight=256`、`SEA_LEVEL=150`、`BEACH_MAX=156`、`GRASS_TOP=200`、`STONE_TOP=235`、`SNOWLINE=236`。
- `ChunkSystem.Slope=1000`：世界坐标→噪声坐标的分频；**Slope 越大，地形/大陆越大越平缓**（100→大陆仅几区块的碎片；1000→几十区块）。

### 避免"群系区块硬切"的核心经验
1. **逐格判定群系**（不要用"区块中心一次采样定整块"）：逐格 `sampleTemp/sampleHumidity/sampleHeight` → `lookupLandBiome` → `decideBlock`。温湿是连续噪声场 → 群系沿等值线自然渐变。实测相邻格群系跳变率仅 0.35%。
2. **温度与湿度必须解耦**：若同频同偏移会强正相关（曾 r=0.74）→ 无"高温干旱"气候 → **沙漠不出现**。解法：湿度大相位偏移（`HUMID_OFFSET=3000`）→ r≈0。**改温湿参数后必测相关系数与各群系占比**。
3. **频率不能过高**：高频分量（如 0.02，周期 50 格）把群系切成 2 区块碎片。低频（0.0006，周期约 100 区块）让群系成片大块。
4. **群系竞争策略**：特殊群系（雪原/沙漠/森林）用 `Biome.matchDegree(temp,humid)`（按配置的温/湿 range 算"区间饱和匹配度"）竞争；湿地/山地用高度绝对门槛；**平原只兜底、不参与 max 竞争**，否则宽范围群系吞掉所有特殊群系。
5. **统一高程带 + 群系覆盖（`BiomeBand`）**：断点 `BiomeBand.of(startHeight, block)`，语义"高度≥start 用此块，延续到下一断点"，天然无缝无重叠。`Biome.DEFAULT_BANDS` 为默认模板（沙→草→石→雪），特殊群系显式 `bands(...)`。
   - `decideBlock`：从高到低找第一个 `height≥start`，未命中回落 `surfaceBlock`。
   - 平原 `(150沙,157草,228石)` → 草 90.6%、石 0.4%；山地 `(150沙,157石,244雪)` → 石 85.1%、雪 14.9%。
6. **群系归属 vs 方块分离**：区块的 `chunk.setBiome(...)`（供存档/信息面板/canSpawn 的标签）可继续用区块级平滑高度判定；**实际方块走逐格**。

### 噪声经验（`WorldMapNoise`）
- 输出 [-1,1]，均值≈0；`getNorNoise(x,y,scl)` 内部乘 `scl`，传参**只乘一次频率**（曾双重乘导致地形几乎恒定）。
- `sampleHeight` 用 `noise(wx/Slope, wy/Slope)`。
- `generateGradient` 的 hash 用 int 乘法，大坐标可能溢出（低风险，必要时改 long）。
- 高度/温度/湿度分别用**不同 offset** 避免相关性。

### 其它
- 河流/湖泊：噪声带/斑块把高度压到海平面下。湿地：`wetlandStrength` + `isWetlandPondCell` 撒浅水塘。
- 出生点查找 `SpawnPointFinder`：螺旋 `initChunk` 隔离生成**不 addChunk**（避免探查区块写盘），检查 `hasLandCell`（非水格）即可（不依赖 `canSpawn`，海岛也能出生）。

## 五、区块系统经验（`ChunkSystem`，易踩坑）

- `getChunk` **只查 `activeChunks`**（不查 `_loadChunks`）；`addChunk` **无去重**（直接 `_loadChunks.add`）。
- `initChunk` 只生成不 add；`loadChunkBlocking(ChunkPosition)` 是同步入口（`/tp`、复活传送用）：返回已活动区块；`_loadChunks` 排队则立即并入 active；在途 `chunkLoadingTasks` 等待 Future 后 `addChunk + loadEntities + 激活`；正在卸载写盘返回 null；否则 `initChunk + addChunk + loadEntities + 激活`（当前已修复旧 `N8` 的同坐标双实例问题）。
- **重复添加陷阱**：同一区块被"两处加载"会产生两个实例。原则：**玩家初始区块统一由预加载 `update(-1.2f)` 加载一次**，其他流程（进世界设位置）不要重复加载。
- 加载/卸载走线程池（`ChunkLoadTask`/`ChunkUnloadTask`）；卸载有"任务已提交则跳过"防并发写同一文件。
- 玩家位置语义：
  - **初始出生点**（`SPAWN_X/Y`）：首次进入/死亡复活用。
  - **最后退出位置**：随玩家数据（`Player.CODEC` 含 x/y）保存；重新进入已游玩存档时保持。
  - `PlayerSystem.playerLoaded` 区分首进入（放出生点）/读档（保持最后位置）。

## 六、存档系统经验

- **`WorldInfoTypes.INT/LONG/FLOAT/STRING` 是静态全局单例**，且被注册表注册；每个 `World` 的 `WorldInfo.information` 只**引用**它们。`World.readWorldInfo()` 读档前会遍历 `Registries.WORLD_INFO_HASH_MAP` 统一 `clear()` 所有已注册 map（当前即这四个），防止切档残留串档；新增 info 类型必须通过 `WorldInfoTypes.register` 注册才会进入清空范围。
- `WorldInfoTypes` 里的 key（`Fight.SPAWN_X/Y/WORLD_SEED/game_time` 等）随 `worldInfo.json` 读写。
- `Biome` 是注册表单例，序列化只存 id，反序列化用 `Biome.byId(id)` 反查。
- 区块存档 `CodecChunk` 存 blocks/walls/botany/heights/canSpawn/biome；高度范围校验用 `Chunk.LowestHeight/HighestHeight`。
- Codec 惯用法：`RawObject.ofString/ofMap/ofList`；解码子值时 `Codec.STRING.decode(Codec.wrap(value))`；`DataResult` 的 `result()`/`error()`；部分失败时保留已解码数据。
- **给已有存档加字段一律用 `optionalField`，不要用 `field`**：旧档没有这个键是常态，`field` 会记一条 `xxx: Missing;` 并把整次解码打成 error。`optionalField(name, getter, setter, codec)` 缺了就不动（保留工厂/构造器给的值），`optionalField(..., Supplier)` 缺了就写入默认值。默认值必须"等价于缺省状态"（集合给空集合、背包给默认大小），且要传 `Supplier` 而不是实例——默认值可能是可变对象。
- **战利品表的"空条目"用 `LootEntry.of(ItemStack.VOID, ...)` 表达**（例如鸡 9:1 空掉落）：`LootEntry.get()` 会先判 `itemStack.isVoid()` 并直接返回 `ItemStack.VOID`，由 `EntityDeathLootTable.generate` 的 `isVoid()` 跳过。**不要对 VOID 调 `copy()`**——`ItemStack.VOID` 是私有空构造器造出来的，`property` 为 null，`copy()` 第一行就空指针。
- **身份类字段仍用 `field`**（`id`/`type`/`block_pos`/`item`/`amount`/`damage`、`Entity` 的 `x/y/vel*/speed/width/height/origin*/scale*/rotation`）：缺了就是坏档，不要拿默认值糊过去；`paramField` 缺失时 `ObjectCodec` 直接返回 error 且不构造对象（不会再出现"null 塞进工厂再抛 NPE"）。
- **判断"单格/单个对象解码成功"要用 `result().isPresent()`，不要用 `isSuccess()`**：`DataResult.ErrorWithPartial` 的 `isSuccess()` 是 false，但实例已经构造出来了。`CodecChunk` 的方块/墙体/附着物三处就是因为用 `isSuccess()`，导致任一字段坏掉就整格消失。唯一例外是背包槽位（`Inventory`）：那里宁可丢一件物品，也不要塞回数量为 0 的坏栈。

- **文本读取一律走 `FileUtil.readText (FileHandle file)`**（`core/src/main/java/game/muxiuesd/bedrockcore/util/FileUtil.java`）：内部是 `new String(file.readBytes(), StandardCharsets.UTF_8)`，并把首字符的 BOM 剥掉——这是全项目唯一的文本读取入口。**不要再直接写 `file.readString()`**：它默认也是 UTF-8，但会留下 `\uFEFF`，带 BOM 的 json 会让 `JsonReader` 直接解析失败。写端同理显式传编码：`file.writeString(content, false, StandardCharsets.UTF_8.name())`。

- **取 `FileHandle` 一律走 `UnifiedFileUtil`**（`core/src/main/java/game/muxiuesd/bedrockcore/util/UnifiedFileUtil.java`）：路径不带标记、且明确知道根时用 `internalFile(path)`（assets 内部）或 `absoluteFile(path)`；路径自带 `I:@`/`A:@`/`E:@`/`L:@` 标记时才用 `getFileHandle(path)`。**别把裸路径交给 `getFileHandle`**：`getFileUtil` 对无标记路径默认返回 LOCAL（`Gdx.files.local`），而 `FightFileHandleResolver` 对同一路径默认 INTERNAL（`Gdx.files.internal`）——写错会静默读不到 assets 里的文件。资源加载走 `AssetsLoader`（内部就是 `FightFileHandleResolver`），存档与语言包/字体/音频的句柄走 `UnifiedFileUtil`，不要在业务代码里直接 `Gdx.files.internal/absolute`。

## 七、坐标系与 libgdx 绘制（易踩坑）

- `GUICamera`：`setToOrtho(false)` → **y 轴向上**，原点屏幕中心，视口基准 512×512。鼠标 GUI 坐标用 `Util.getMouseUIPosition()`。
- `PlayerCamera`：y 轴向上，原点世界中心。**渲染手/物品角度必须用世界坐标**，不要混用窗口像素坐标。渲染阶段用**当前帧相机**下的鼠标世界坐标（`CameraUtil.getMousePosForCamera(PlayerCamera.INSTANCE.getCamera())`）+ 实体渲染位置 `getRenderX()/getRenderY()`；tick 逻辑阶段才用帧首采样快照 `Util.getMouseWorldPosition()` + 逻辑中心 `getCenterPos()`。两者混用或渲染时用帧首采样（旧相机）会导致移动时方向抖动。
- 组件 `getX()/getY()` 是相对父面板；`getAbsX()/getAbsY()` 是绝对坐标。
- `SpriteBatch.draw(region,x,y,w,h)` 的 `y` 是**矩形底部**；`BitmapFont.draw` 的 `y` 是**文本基线**（字形向上）；行高用 `font.getLineHeight()`（**不要** `ascent+descent`，descent 为负）。
- 计算文本基线让其居中于框：基线 = 框顶 - padding - ascent。
- **`getDirection()` 的语义（别假设它等于速度）**：基类 `LivingEntity.getDirection()`（`world/entity/abs/LivingEntity.java:452-454`）就是 `return new Direction(getVelX(), getVelY());`，**每帧新建对象**，所以不要在一帧里反复调。大部分实体的朝向 = 速度朝向，**但 `Player` 覆写了**它（`world/entity/player/Player.java:139`），即**鼠标方向**，与速度无关，且**分阶段**：tick 逻辑阶段（`InputBinding.isTicking()`）=`Util.getDirection(getCenterPos())`（逻辑中心 + 帧首采样的鼠标世界坐标）；渲染/帧表现阶段=以插值渲染中心 `(getRenderX(), getRenderY())` 为起点、用当前帧相机实时换算的鼠标世界坐标构造 `Direction`（所以 `LivingEntityRenderer` 的手持物品旋转、`ItemRenderer.StandardRenderer.drawOnHand`、`TorchRenderer`、`FishPoleRenderer` 都无需各自处理）。任何"按朝向办事"的功能都必须接受"朝向的定义由实体自己管"。取朝向的调用点散布在近战挥砍方向、**远程子弹发射方向**（`world/item/weapon/RangedWeapon.java:51`）、手持物品旋转角、丢弃物品初速度等 **16 处以上**（用 `getDirection\s*\(` 全项目搜一遍就能拿到当前清单），**改动朝向语义前必须先搜全部调用点**。
- **水平镜像贴图只能靠换 UV**：`SpriteBatch` 的 9 参 `draw(TextureRegion,x,y,originX,originY,w,h,scaleX,scaleY,rotation)` 把 `u = region.u; u2 = region.u2;` **原样写进顶点，没有任何跟 scale/origin/rotation 相关的分支** → 调 `originX/scaleX` 只改四边形几何（例如 `originX=16, scaleX=-1` 只是把整体右移一个贴图宽度），**做不到镜像**。15 个 draw 重载里带 `flipX/flipY` 的 3 个首参都是 `Texture`，`TextureRegion` 的 5 个重载一个都没有，`Batch`/`SpriteBatch` 也没有 `setFlip`。可行做法：`new TextureRegion(region)` 复制一份 UV 后 `flip(true,false)`（拷贝构造复用同一张 `Texture`，不是第二张纹理；注意 `TextureRegion.flip` **返回 void**，不能链式 `new TextureRegion(r).flip(...)`）。本项目现成实现见 `interfaces/render/world/entity/EntityRenderer.java` 的 `StandardRenderer.getFlippedTextureRegion()` 与 `render/world/entity/LivingEntityRenderer.java` 的 `flipWhenFacing`。

## 八、UI / 物品 / 事件 / 渲染约定

- **UIButton 左键采用方案 B（按下→松开触发）**：按下帧只记 `pendingClick`+坐标，每帧检测松开且 `isMouseOver()` 为真才触发；按住但悬停状态已被清除/不可见/禁用则取消。其他组件（快捷栏 SlotUI 等）保持方案 A（按下即发）。组件移除时取消 `pendingClick` 防残留。
- **拖出按钮后松手仍触发点击不是问题（2026-12-30 用户确认）**：在按钮上按下后按住拖出按钮（含拖出所在顶层面板）再松开，仍会执行本次点击；这是预期行为，**不得再当“误触”缺陷登记，也不要改为“拖出即取消”**（见 `docs/问题清单.md` 的 `I-E5`）。
- **玩家输入门控**：鼠标悬停 HUD UI 时不处理鼠标操作与世界交互（`!mouseOverUI()` 门控）；但键盘操作（移动/丢弃/数字键）只受 `curScreen==HUD` 门控。`mouseOverUI()` 在 tick 中实时调用 `UIScreen.isPointerOverUI` 纯查询（当前屏幕顶层组件矩形 + 本帧鼠标 GUI 坐标 + 帧首采样左键状态），不读上一帧 `UIScreen.mouseOver` 缓存；UI 组件 update/点击仍只在 GUI update 每帧执行一次，不要搬进 tick。
- **游戏模式（生存/创造）**：`Player.gameMode` 由 `GameMode` 枚举保存（`Player.CODEC` 的 `optionalField("gameMode")`，旧存档缺字段按生存）。HUD 下 G 键（`PlayerSwitchGameMode`）切换模式，重生继承旧模式。创造模式：`LivingEntity.applyDamage` 入口由 `canBeDamaged()` 免伤；敌人 `updateTarget`/`isInvalidTarget` 把创造玩家当无效目标；`BulletCollisionSystem` 敌方子弹目标排除创造玩家并跳过 `!canBeDamaged()`，子弹穿过不销毁；HUD 血条隐藏；背包界面的 F 仅在创造模式切换创造背包。新增外部伤害或索敌入口时必须复用这组门控。
- **物品**：
  - **鼠标与物品的分工（2026-09-27 定案，改物品交互前先看这条）**：
    - **左键 = 使用物品本身**，不认目标：`PlayerSystem.handleInput` → `LivingEntity.useItem(World)` → `ItemStack.use(World, LivingEntity)` → `IItemStackBehaviour.use` → `Item.use(物品堆叠, 世界, 使用者)`。空手左键仍是破坏（`WorldInputHandleSystem` 里被 `handItemStack.isVoid()` 挡着，两者不冲突）。
    - **右键 = 交互**，空手与手持都算：空手走 `BlockEntity.interact(...)` / 拆墙；**手持物品走 `LivingEntity.useOn(World, Vector2)` → `ItemStack.useOn` → `IItemStackBehaviour.useOn` → `Item.useOn(物品堆叠, 世界, 使用者, 目标坐标)`**，目标坐标就是鼠标指向的世界坐标。接线在 `system/WorldInputHandleSystem.java` 的右键分支（原来那个 `//TODO 玩家手持物品交互` 已被填上）。
    - **`Item.use` 与 `Item.useOn` 的默认实现都是 `return false`，并且都不播任何音效**（接口里的 `IItemStackBehaviour.useOn` 也是 `default return false`，所以现有物品一个都没被影响）。**失败要静默**：用不上的时候既不能响也不能扣数量 —— 消耗品的"扣一个"完全由返回值驱动（`ConsumptionItemStackBehaviour` 里 `use` 与 `useOn` 共用同一个 `consume()`）。
    - **真做成了事的子类才覆写，并在成功路径上自己播音效**：`Item#playUseSound(World, LivingEntity)`（protected）就是给子类在成功时调的（`BlockItem`/`WallItem`/`SpawnEggItem`/`RangedWeapon`/`ItemFishPole`/`EquipmentItem` 都这么写；`Sword` 早就自己播、`return hitAnything`；`EffectItem` 自己按 `consumeSounds` 播）。**默认若返回 true，等于没覆写的物品（所有普通材料：`BONE`/`STICK`/`WHEAT`…都是 `ConsumptionItem`）左键点一下就被"成功"消耗掉**，这是曾经的坑。
    - **不需要同时覆写两个**：一个物品要么"使用自己"（覆写 `use`，如食物/剑/鱼竿/刷怪蛋/方块物品），要么"对着东西用"（覆写 `useOn`，如骨粉、种子）。**只覆写 `useOn` 就自动获得了"左键不消耗也不响"**（继承 `Item.use` 的 false），不用再写空的 `use`。
    - **右键点方块实体时方块实体优先**：`WorldInputHandleSystem` 里 `blockEntity.interactWithItem(...)` 返回 `SUCCESS` 就直接 `return`（那件物品已经被方块实体收下了，如放进熔炉），只有返回 `FAILURE` 才轮到物品自己的 `useOn()`。空手分支同理直接 `return`。
  - 行为由 `getBehaviour()` 覆写返回注册的静态行为决定（`Item.Type` 已删除）。
  - 浅拷贝策略：仅 `ShallowCopyable` 的类调 `copy()`（现仅 `CatsHolder`），其余共享引用（规定语义，非 bug）。
  - 堆叠条件：同类 + `Property.equals`（值语义）；`ItemStack.copy(0)` 会被 `Math.max(amount,1)` 抬升为 1，空掉落用 `ItemStack.VOID`。
  - `useTimer` 初始化为已 ready（`new Timer<>(span,span)`）；`isUsing()` 用 `curSpan<maxSpan` 判断（**不要** `!isReady()`，它有归零副作用）。使用中的物品不可切换（`setHandIndex` 拦截，存档初始化直接赋字段绕过）。
  - 近战武器命中才扣耐久（空挥不扣）；挥手动画照常。
  - 战利品：`LootGroup`(互斥组)/`LootEntry`(权重+数量区间)/`LootGenerator`(抽取)；去重用 `Iterator.remove()`（for-each 内 remove 会 CME）。
- **事件**：`EventBus` 全局静态；世界事件由 `EventSystem` 初始化时订阅，`dispose()` 统一退订（防重进世界累积重复订阅/事件双触发）。`Event` 无 equals/hashCode，按引用匹配。
- **渲染管线**：世界渲染处理器随 `MainGameScreen.dispose()→unregisterWorldRenderProcessors()` 注销；**`GUIRenderProcessor` 全局常驻，退出世界必须 `setMainGameScreen(null)`**（否则主菜单对已 dispose 世界做光照后处理）。
- **聊天/命令（2026-12-29 新增，详见 `docs/模块逻辑/16-聊天与命令.md`）**：
  - `ChatSystem` 是每世界一份的 `WorldSystem + Tickable`，注册在 `MainWorld` 最后；消息只由 `ChatSystem` 持有（最多 128 条、HUD 显示 5 秒），HUD 覆盖层与聊天屏使用各自的 `ChatHudOverlay` 实例展示同一份记录。
  - `HUD` 按 Enter（`KeyBindings.ChatOpen`）或直接输入 `/` 打开聊天；`ChatSystem.tick` 只记 `openRequested`，`ChatSystem.update` 统一 `GUISystem.setCurScreen(chatScreen)`/切回 HUD，并在切屏后立即同步 HUD 消息栏归属。
  - **命令注册**：`Registries.COMMAND`（`RegistryKeys.COMMAND`）存 `Identifier`（`fight:xxx`）→ `Command`；内置命令在 `registry/Commands.java` 的 `static` 字段注册，`MainGameScreen.show()` 在 `Items.init()` 之后调用 `Commands.init()`。`Command` 只实现 `getDescription()`/`getParameters()`/`execute()`；`CommandParameter` 统一声明必填/可选/字面量参数与 `SuggestionProvider` 候选，`RegisteredCommand` 自动生成省略 `fight:` 的输入名与 usage；`CommandDispatcher.INSTANCE` 实时读注册表，不维护第二份命令表。
  - **补全**：`CommandAssistant` 是纯状态机（按文本+光标解析根命令/参数上下文、生成 `CommandSuggestion` 候选、↑↓ 只移高亮），`ChatUIScreen` 在 Tab 时调用 `confirmCompletion()` 才把候选写回输入框并补空格；Enter 提交/Esc 取消仍由 `ChatUIScreen` 记录请求、`ChatSystem.update` 切屏后执行。`ChatCommandHintsOverlay` 只读展示用法/参数说明/候选，与聊天窗口共用 `ChatDisplayLayout` 的 16 行预算。
  - **输入独占**：聊天屏构造 `setInputCaptured(true)`；`GUISystem.setCurScreen` 同步 `InputBinding.setCaptured`。独占期间所有游戏按键采样为未按下、鼠标世界坐标归零，`WorldInputHandleSystem.tick` 首行 `isCaptured()` 直接清空积压输入并 return；退出后物理按住的键鼠抑制到松开（`suppressedKeys/suppressedButtons`）。
  - **聊天组件挂载**：`ChatUIScreen.syncChatInterface()` 用 `UIScreen.syncComponentAttachment` 幂等增删输入框/历史/滚动条/命令提示层并立即 `handleDelayEvents()`；命令上下文只挂提示层，普通上下文只挂历史/滚动条，不靠 `visible=false` 假隐藏。
  - **显示安全**：`ChatMessageWidget` 直接 `BitmapFont.draw` 而不经 `TextUtil.draw`，玩家输入里的 `&&x` 不会被当成颜色标记；修改聊天消息列表要走 `ChatSystem.addMessage`（递增 `revision`），否则 `ChatHudOverlay` 布局缓存不会刷新。
  - **内置命令**：`/help [命令]`、`/gamemode <survival|creative>`、`/time set <day|night>`、`/tp <x> <y>`（先 `ChunkSystem.loadChunkBlocking` 再确认 `getChunk` 可用才移动玩家，并 `setVelocity(0,0)+syncPrevPosition`）、`/give <命名空间:路径> [1~9999]`（完整物品 id，放不下的余量用 `Player.dropItem` 掉落）。

## 九、开发工作流规范（用户强调，务必遵守）

1. **较大的改动先给方案**：先读相关代码 → 思考方案 → 详细列出，等用户确认（用户说"开始实施方案/开始重构"才动手；说"先不修改代码"就只分析）。
2. **数值/数学/算法类问题必须先验证再改**：写采样测试或数学推导确认，不能凭直觉改（本项目多次踩坑：温湿相关性、噪声频率、Voronoi 均值偏移、群系斑块尺寸）。
3. **用户未反馈异常的问题默认不是 bug**：找不到实际触发场景或数值证据就不改。
4. **修改后必须能解释"为什么旧行为是错的"**，解释不了就不改。
5. **修复后必审查**：边界情况、竞态条件、错误处理（失败路径）、副作用、调用方受影响情况。
6. **每修复一个问题，同步更新 `docs/问题清单.md`**：条目状态 + 头部"会话进展"追加（触发现象、根因、修复内容、影响面）。
7. **动手前先读相关文件当前状态**（代码可能与记忆不符），不要臆想代码内容。
8. **改动后清理未使用的 import**；类/字段/方法多写中文注释。
9. 用中文与用户交流；不主动 commit（除非明确要求）。
10. Git 提交信息用中文，格式如 `新增：xxx` / `修复：xxx` / `修改：xxx` / `更新：xxx` / `测试性更新：xxx`。
11. **不要写多余的防卫、守卫、兜底代码**（用户强调）：有问题就**直接找出问题并解决**，不要靠"多加一层判空 / 多加一个 fallback / 多写一个 if 挡住"掩盖问题。判空只写调用方可能合法传入 null 且 null 有明确语义的地方；只有外部输入（存档 / 配置 / 用户输入 / 第三方数据）才值得防御性校验；内部调用链上的"防卫"一律不写。补一句 `if (x == null) return;` 不算修好——要回答"x 为什么会是 null、谁该负责让它不是 null"，然后改那一处。捕获异常后吞掉、或把错误改成默认值，同属此类毛病。
12. **如无必要，勿增新字段或者变量**：优先复用已有字段、参数、局部变量或现有状态/容器，不要为了省事新增冗余字段、临时变量、开关或缓存；新增字段/变量前先说明它承载什么状态、生命周期多长、为什么现有字段无法表达，避免出现重复状态或需要手动同步的多份来源。

## 十、常见陷阱速查

| 陷阱 | 教训 |
|------|------|
| 群系被切成 2 区块碎片 | 温湿高频分量太高，降频 |
| 沙漠完全不出现 | 温湿强正相关（同 freq/offset），加大湿度 offset 解耦 |
| 平原吞掉特殊群系 | 平原不应参与 max 竞争，只兜底 |
| 群系区块边界硬切 | 用逐格判定（方式A），不要区块级整块定群系 |
| 玩家脚下区块被添加两次 | `getChunk` 只查 activeChunks + `addChunk` 无去重，统一由预加载加载一次 |
| 切档数据串档 | `WorldInfoTypes` 静态 map 读档前没 clear |
| 重新进入回到出生点 | spawn 流程无条件 setPosition 覆盖了读档位置 |
| `getId()` NPE | 注册时没把 id 写回 Biome 实例 |
| 高度/群系几乎恒定 | `getNorNoise` 双重乘频率 |
| 大陆只有几区块 | `Slope` 太小（特征是 `Slope/16` 区块） |
| headless 测试崩溃 | 触碰了 `Blocks`（贴图），改用复刻公式 |
| 实体背包容量传 0 | `Backpack.setSize` 对 `<1` **只打错误日志然后 return，字段不赋值**，之后 `getItemStack(0)` 抛 `IndexOutOfBoundsException`；基类要求的最小合法容量是 **1** |
| 贴图被移动到子目录后运行时崩 | `register(name)` 这类简写重载拼的是 `item/{name}.png`，贴图一移动就命中 `AssetsLoader.singleLoad` 的 `IllegalStateException("资源加载失败: ...")`；**编译期查不出来**，用显式路径 `Fight.ItemTexturePath("foods/xxx.png")` |
| 想靠 `originX/scaleX` 把贴图镜像 | UV 是按 `region.u/u2` 原样写进顶点的，**做不到**；镜像只能换 UV（复制一份 `TextureRegion` 后 `flip(true,false)`） |
| 运行时替换贴图没效果 | `AssetsLoader.load` 按 id 缓存，改文件后必须重启游戏 |
| 改 `LivingEntity.getDirection()` 语义 | 它的调用点散布在挥砍方向、**远程子弹发射方向**、手持物品旋转角等 16 处，且 `Player` 覆写为鼠标方向并**分阶段**（tick：逻辑中心+采样鼠标世界坐标；渲染：渲染位置+当前相机实时鼠标世界坐标）；动它之前先搜全部调用点，渲染层不要混用采样快照/逻辑中心否则移动时方向抖动 |
| 新加的附着物"右键毫无反应" | 90% 是忘了在 `registry/AttachmentPlacements` 里登记放置规则——**没登记过的附着物一处都放不了**；剩下 10% 是登记的是白名单但没包含脚下的方块 |
| 土豆点耕地"有时能种有时不能" / 点了没反应 | 已经修过了：附着物的支撑方块就是**它自己那一格坐标处的方块**，点耕地就种在耕地那一格。**再出现这种症状先查放置规则表和 `getBlock(wx, wy)`（同一格，不是 y 减 1）拿到的方块**，别去怀疑输入链路（右键 → `useOn` → `CropItem.useOn` 这条链是通的，失败是**静默**的：不扣数量、不播音效、也不报错） |
| **左键**拿种子/骨粉点没反应 | 设计如此：种植与催熟都是"物品对着方块交互"，走 `useOn()`（右键）。左键走的是 `use()`，`CropItem`/`BoneMealItem` 都没覆写它 → 继承 `Item.use` 的 `return false`，**既不消耗也不出声** |
| 右键用骨粉没反应 | 目标格不是 `Botany` 实例，或那株已经 `isFullyGrown()`（到上限）——两种都是 `BoneMealItem.useOn` 返回 false，静默不消耗。**先确认鼠标指着的就是作物那一格**（与种植同一套 `fastRound` 取整），再看它是不是早满了 |
| 骨粉左键白扣一个 | 不可能再发生了（`Item.use` 已改为静默 `return false`）；**若又出现，说明有人给某个物品覆写 `use()` 却写了"只播音效 / 无条件 `return true`"**——消耗品减一完全由返回值驱动（见第八章"鼠标与物品的分工"） |
| 左键拿材料（骨头/木棍/小麦…）点一下就少一个 | 老问题：`Item.use()` 曾经**默认播音效并 `return true`**，而这些材料都是 `ConsumptionItem` 且没覆写 `use()` → 点一下算"使用成功"。现已改为默认静默 `false`；新写物品时**别在 `use()` 里无条件 `return true`** |
| 改昼夜时间段或"想让夜晚/清晨有颜色" | 时间段集中在 `TimeSystem`（`getPhase()`/`getPhaseProgress()`/`isDay/isDusk/isNight/isDawn`，半开区间：白天 `[0,9.6)`、黄昏 `[9.6,12)`、夜晚 `[12,21.6)`、清晨 `[21.6,24)`；现实 8/2/8/2 分钟）；**染色在 `LightSystem.afterProcess()` 的 FBO 环境色，不在 `daynight` 着色器**（它的片元只做 `texture * v_color`，没有昼夜 uniform）。改颜色改 `LightSystem` 的四段插值，别去改 shader 文件；新增时段时记得同步所有 `isNight()`（刷怪）/`isDay()`（刷生物、作物）调用方 |
| 附着物放置规则登记早了 | 规则要引用 `Blocks.XXX`，必须在 `Blocks.init()` 之后；`Blocks.READY` 与 `AttachmentPlacements.init()` 里的检查就是防这个——顺序错了 `Blocks.POTATO` 还是 null，`registerWhitelist` 只会报错然后把**唯一那条规则静默丢掉** |
| 附着物判定用方块对象当键 | 植物每格一个实例，`==` 比较在放置时必然查不到；规则表和 `ChunkSystem.getBlockKey` 都用 `Identifier` |
| 读档出来的植物"不再生长"或"挖掉它下面的方块就崩`实例从未添加过`" | 同一个根因：每格独享附着物的运行时登记（`blockInstances` + `TimeSystem` tick）**不随存档回来**，必须由 `ChunkSystem.addChunk` 遍历 `attachments` 列重新 `addBlockInstance()`。改动区块加载/卸载代码时先确认这一对还在 |
| `Botany` 的 `createSelf()` 忘了复制配置 | 现在由 `Botany.createInstance()` 统一复制 `identifier`/`renderer`，子类只写 `createSelf()`；**别去覆写 `createInstance()`** |
| 新方块 / 新附着物不显示（或进世界就空指针） | 渲染器现在由 `Blocks.register` 在注册时**绑到方块原型上**（`block.setRenderer(renderer)`），渲染热路径直接读 `block.getRenderer()`、不再查 `BlockRendererRegistry`。所以方块**必须经 `Blocks.register` 注册**；每格独享的实例（`Botany`、`BlockWithEntity` 的 `createSelf()`）还要复制 `renderer`，否则渲染时空指针（故意 fail fast，不是静默不画） |
| 破坏方块/植物/墙体时有的出残渣粒子、有的不出现，或粒子颜色不对 | 粒子贴图统一从 `Block.getTextureRegion()` 取（问自己的渲染器），**不要再查 `BlockRendererRegistry`**。所以：① 自定义渲染器持有贴图却没覆写 `getTextureRegion()` → 该物体永远没粒子；② 贴图随状态变化（作物按生长阶段）却只覆写了无参版 → 永远只能取到第 0 帧；③ 墙体也一样——`Walls.register` 会把渲染器绑到原型、`Wall.createSelf` 自动复制到每格实例 |
| 区块渲染少画了格子 / 新放的方块不出现 | `Chunk` 的 `blocks`/`walls`/`attachments` 三个数组只能经 `setBlock`/`setWall`/`setAttachment` 写——三层占用位图（`blockBits`/`wallBits`/`attachmentBits`）就在这三个方法里维护，绕过它们直接写数组 → 位图不置位 → 渲染直接跳过该格 |
| 逻辑帧一帧内某段代码连跑 2–5 次（粒子/音效/事件多次）或"在 update 里做玩法决策" | **tick 是唯一模拟逻辑时间轴**（固定步长 `1/TPS`），一帧可能连跑 0～多步（`MAX_STEPS_PER_FRAME`），多步时每一步都是完整一步：模拟副作用（生成实体/粒子、开火、播音效、事件）在 `tick` 里按逻辑步触发就是正确语义，不要再挪回 `update()`。`WorldTickEvent` 由 `TimeSystem.tick` 每逻辑步派发一次（不再每帧一次，mod 的 `callWorldTickEvent` 随之每 tick 一次）。`update(delta)` 只做每帧一次的表现与 IO（渲染/插值准备、粒子、相机/UI、音频监听、区块装卸与存档 IO、调试键、帧阶段菜单/UI 输入），不得再推进任何模拟状态或用帧 delta 位移/碰撞。详见 `docs/开发规范约定.md` 一.7 |
| 调高/调低 TPS 后熔炉、作物等计时跟着变快/变慢，或改完 TPS 手感/节奏变化 | 按时间推进的量必须写**现实秒**：进度/冷却/燃烧/使用计时写 `变化量 × delta`，概率按秒折算 `1 - (1 - 每秒概率)^delta`，不要每 tick `+1` 计数或每 tick 掷骰（只有语义本身是"每逻辑步一次"的 AI 决策、每步事件才按 tick 写）。熔炉 `curCookTime`/`curEnergy` 为秒（一炉 3s），燃料 `Fuels.register(item, 秒)`；存读档键为 `"cookTime"`/`"energy"`（`CatFloat`）。作物用 `Botany.tryGrowByTime(delta, 每秒概率)`（土豆/小麦 0.02）。详见 `docs/开发规范约定.md` 一.7 |
| 输入在 tick 里读到旧边沿/漏按/同一按下多次触发/右键交互顺序出问题 | 输入每帧由 `FightCore.render()` 开头的 `InputBinding.sample()` 采样一次（按住、本帧边沿、待消费边沿、鼠标世界坐标）；每步 tick 前 `beginTick()` 把自上一 tick 以来的边沿锁进本 tick，`endTick()` 在 finally 里复位。`KeyBinding.wasPressed()` 两个阶段都返回最新采样；`wasJustPressed()` 在 tick 内返回**本 tick 边沿**、在帧阶段（菜单/UI/相机）返回**本帧边沿**，**读取不消费**——同一 tick 内多个系统（如 `PlayerUseItem` 与 `PlayerShoot`）共享同一条边沿。0 tick 的帧里边沿会保留到下一个 tick，多 tick 的帧只有第一个 tick 看到该边沿。玩法判定一律走 `KeyBindings.X.wasPressed()/wasJustPressed()`，不要再直接调 `Gdx.input`（`Util.getMouseWorldPosition()` 返回每帧采样的鼠标世界坐标快照，`getMouseUIPosition()` 仍是 GUI 坐标） |
| 鼠标移入 UI 同一帧点击仍挖方块/用物品，或移出后第一下点击被吞、切屏后 UI 命中残留 | tick 在 GUI update 之前执行，**不要读 `UIScreen.mouseOver` 上一帧缓存做世界门控**。统一用 `GUISystem.mouseOverUI()` → `UIScreen.isPointerOverUI(mouseX, mouseY, leftPressed)` 做只读纯几何查询（当前屏幕顶层 `enabled && visible && interactGridSize != null` 组件矩形；拖拽捕获且左键按住视为在 UI 上），不触发 UI 回调、不改组件状态、不把 `UIScreen.update` 搬进 tick。`UIScreen.update` 末尾复用同一方法刷新屏幕字段，`UIScreen.hide` 清屏幕 `mouseOver`；`FightUIScreen.show` 先 `handleDelayEvents()` 结算延迟挂载，避免首个 tick 看到旧组件树。调整命中规则时只改 `isPointerOverUI` 一处 |
| 实体移动/传送/新生成后绘制“拉丝”或位置闪一下 | 渲染读 `entity.getRenderX()/getRenderY()`（上一 tick 与当前 tick 位置按 `FightCore.getAlpha()` 插值）。游戏逻辑里的位移（`setPosition`/`positionChange`）不会自动同步上一 tick 位置：新生成 `_add`、读档、失活后重新激活、传送/切世界（含 `PlayerSystem.placePlayerAtInitialPosition` 的首次进入与读档、`teleportToSpawnPoint` 重生）、`Model` 直接改坐标后都要调 `syncPrevPosition()`；否则会从旧位置拉丝，初进世界时相机还会被 `getRenderX()` 拖向原点再飞回玩家。UI/调试若要真实模拟位置，读 `getX()/getY()` 而不是 `getRenderX()/getRenderY()`。相机、实体/物品/鱼线/鱼钩渲染、手持物品方向与鼠标显示都已改用渲染坐标/采样坐标。实体命中箱的调试绘制（`EntitySystem.renderShape`）也把矩形/方向线按 `getRenderX()-getX()`、`getRenderY()-getY()` 平移后再画，碰撞箱数据与碰撞检测本身仍是逻辑坐标 |
| 失活实体仍在位移/被挤/参与碰撞，或失活后仍然被画出来 | 活跃判定只在 `EntitySystem.tick` 开头由既有的 `calculateNeedActiveEntity()`/`calculateInactionEntity()` 按到玩家距离（≤ `ENTITY_UPDATE_RANGE=32`）重排 `updatableEntity`/`incationEntity` 分组并同步渲染层级，每 tick 做一次；活跃/失活只由这两个既有列表表示，不设 `Entity.active` 字段，也不新增 `EntitySystem` 字段或方法。只有活跃实体才会被 update 遍历（其中仅表现）并参与 tick、位移与墙体碰撞/子弹碰撞/推挤、进入渲染层级与调试碰撞箱。失活 = 速度/坐标/加速度/计时器等全部状态冻结，重新活跃后从冻结状态继续；**子弹同样按距离失活冻结，没有例外**。新增任何写实体状态的入口（伤害/击退/推挤/渲染遍历）都必须先用 `es.getIncationEntity().contains(entity, true)` 判断失活；`PlayerSystem.tick` 写玩家状态前同样先判。区块卸载只从 `incationEntity` 收集实体，读档实体也先进入 `incationEntity`；排查"不活跃实体还在动/还在打人/还在显示"先查这里 |
| 新建或读档的实体第一瞬间不更新、不渲染 | 设计如此：`_add` 会把实体放入静默组 `incationEntity`，不直接进渲染层；要到下一个逻辑帧 `tick` 开头判定为活跃后，才加入 `updatableEntity` 与对应渲染层（最多延迟一个 tick）。不要为了“立刻生效”把活跃判定补回 `EntitySystem.update`，那会破坏“每个逻辑帧 tick 只判定一次”的快照语义，也不要新增活跃字段绕过这两个列表 |
| 创造模式玩家仍被敌人追/被敌方子弹打/掉血，或生存模式按 F 进了创造背包 | 模式门控是分层的，五处必须一起工作：① 伤害入口 `LivingEntity.applyDamage` 先判 `canBeDamaged()`（`Player` 覆写为 `!isCreative()`，直接 return，连受击/击退都不触发）；② 敌人 `Enemy.updateTarget` 对创造玩家清空 `curTarget` 并 return，`Enemy.isInvalidTarget` 把创造玩家判为无效目标并用于状态机/`checkAttackAvailable`/`meleeAttack`；③ `BulletCollisionSystem` 敌方子弹目标列表排除创造玩家，`findHitTarget` 跳过 `!canBeDamaged()`，列表为空直接 return，所以子弹穿过不销毁；④ 血条在 `PlayerHotbarUIPanel.draw` 按模式 `setVisible`（隐藏靠 `UIPanel` 的 `isVisible` 过滤）；⑤ 背包 F 仅在 `PlayerUIScreen.update` 的 `creative` 分支切换创造面板。另：`FlowFieldDisplay` 也用 F，必须限定 HUD；游戏模式存于 `Player.CODEC` 的 `optionalField("gameMode")`（旧存档→生存）；G 键 `PlayerSwitchGameMode` 仅 HUD 响应 |
| 生物走路没声音/只响开头一声/贴墙不动也响/每逻辑帧重叠成一团/只改了 `SoundSystem` 没反应 | 走路音**已不在 `SoundSystem`**：由 `LivingEntity.updateWalkSound(delta)` 触发，**调用点在 `GroundEntityCollisionSystem.tick` 完成位移碰撞后的第二遍遍历**（`EntitySystem.settleEntitySpeed` 不再调用；失活时 `EntitySystem.deactivateEntity` 调 `stopWalkSound()`）。依赖 `EntitySystem` 先 tick（开头 `syncPrevPosition`）再由碰撞系统位移，`MainWorld` 注册顺序不可颠倒。判定移动只用实际位移：`movedDistance = sqrt((x-prevX)^2+(y-prevY)^2)`，`delta` 为固定逻辑帧时长，死亡/击退或 `movedDistance <= MIN_WALK_SPEED(0.03f) * delta` 就 `stopWalkSound()` 置 `1f`（贴墙净位移≈0 静音；不要用加速度判定）。节奏用累计进度：`walkSoundProgress` 初值/停止/失活为 `1f`，每帧 `+= movedDistance / WALK_STEP_DISTANCE(2f)` 并钳在 `1f`，满 `1f` 播放 `this.playSound(group.random())` 后归零；靠唯一 float 字段 `walkSoundProgress`，不进存档、不保留上一首下标。**不要**写成“播放时设 `cooldown = 2f / getCurSpeed()`、每帧 `-= delta`”：起步首帧速度只有 `加速度×tickSpan`，间隔会被错误拉长到 2~12 秒，短距离只响一声（2026-12-23 修复）。边界：实体会被 `fixCollisions` 零速度重叠修正推出，这种非行走位移可能误播一次脚步（低概率已接受）。材质取 `ChunkSystem.getBlock(getCenterPos())` 所在方块，空气/水返回 `null` 不播（进度保持在 `1f` 等落地再响）；`group = block.getProperty().getSounds().getWalkGroup()`；播放 `this.playSound(group.random())`（`Entity.playSound → SoundSystem.playSpatialSound(AudioHolder, Entity)`）。`SoundSystem` 的 `playWalkSound/updatePlayerWalkSoundEffect/walkAudioCache/WALK_SWITCH_SPAN/muteWalkSound` 已删除，不要再加回；`Sounds` 注册无需为走路音改动 |
| 改 `FixedTickClock.DEFAULT_TICKS_PER_SECOND` 或以为默认是 20 TPS | 游戏实际用 `Fight.TARGET_TPS`（当前默认 **60**）创建 `FixedTickClock`；`FixedTickClock.DEFAULT_TICKS_PER_SECOND=20` 只是无参构造回退值。改默认改 `Fight.TARGET_TPS`，运行中改 `FightCore#setTicksPerSecond` |
| 打开聊天后角色还能移动/按键穿透到世界/退出聊天后仍按住的键触发移动 | 模态输入统一走 `UIScreen.setInputCaptured(true)` → `GUISystem.setCurScreen` → `InputBinding.setCaptured`；独占期间 `InputBinding.sample()` 全部游戏绑定归零并记录物理按住的键，`WorldInputHandleSystem.tick` 首行 `isCaptured()` 清空队列并 return，退出时 `suppressedKeys/suppressedButtons` 抑制到物理松开。不要绕过 `GUISystem.setCurScreen` 或自行在业务里判屏 |
| 聊天消息/命令提示层“隐藏”后仍被遍历/响应，或重新显示布局错位 | 用 `UIScreen.syncComponentAttachment(component, required)` + `handleDelayEvents()` 真正增删组件（`ChatUIScreen.syncChatInterface` 统一管理输入框/历史/滚动条/提示层），不要只设 `visible=false`；重新挂载前按当前 GUI 视口刷新尺寸 |
| 新增命令不出现在 `/help`/Tab 补全/提示里，或 usage 与参数不一致 | 命令必须注册进 `Registries.COMMAND`（在 `registry/Commands.java` 注册并在 `MainGameScreen.show()` 的 `Items.init()` 后调用 `Commands.init()`）；参数元数据必须写在 `Command.getParameters()`（`CommandParameter` 提供必填/可选/字面量、说明与 `SuggestionProvider`），usage/根候选/提示层都从这一份元数据实时生成；`Command` 不要自己保存名字/usage |
| 聊天消息里的 `&&x` 被解析成颜色/样式，或新消息不刷新显示 | `ChatMessageWidget` 直接 `BitmapFont.draw`，不走 `TextUtil.draw`；修改消息列表必须走 `ChatSystem.addMessage`（追加会递增 `revision` 并重算布局缓存），不要直接改 `ChatSystem.getMessages()` 返回的内部数组 |
| `/tp` 传送后目标区块未加载/玩家位置与渲染位置错位 | `/tp` 先 `ChunkSystem.loadChunkBlocking(targetChunk)`（已处理活动/排队/在途/卸载中），再用 `getChunk` 确认可用才 `setPosition`，并必须 `setVelocity(0,0)` + `syncPrevPosition()`；`loadChunkBlocking` 会同步等待在途 Future，属于低频传送入口，不要放进每帧热路径 |

## 十一、新增一个生物 / 实体

以新增生物 Chicken 为例（`world/entity/creature/Chicken.java`，30 行；生物在 `world/entity/creature/`，敌人看 `world/entity/enemy/`）：

1. **类与构造**：`extends CreatureEntity<T>`，构造 `super(world, entityType, 生命值, 最大生命值, 背包容量)` → `setSize(DEFAULT_SIZE)` → `fastAddBodyHitBox()` → `setSpeed(移速)`。
   - **背包容量必须 ≥ 1**（`world/entity/Backpack.java:48-51`：`if (size < 1)` 只 `Log.error` 然后 `return`，字段不赋值）。"不需要背包"也传 1 并写注释；基类要求的最小容器就是这个数。
   - 尺寸通常声明成 `public static final Vector2 DEFAULT_SIZE`（碰撞箱与渲染尺寸同源）。
2. **行为基本不用写**：`CreatureEntity` 构造里已 `setFleeWhenHurt(true)`；基类默认 `randomWalkPath` **就是陆地偏好**（取随机点要求该处无墙且不是水）→ 陆生生物连它都不用覆写，只有水生才覆写成趋水（参照 `world/entity/creature/PufferFish.java`，它另外覆写 `canSwim()` 与 `getRenderLayer()`）。状态机（休息/随机游走）由 `EntitySystem.add()` 末尾的 `lazyInitialize()` 自动启动，不用手动 `initialize()`。
3. **注册**：`registry/Entities.java` 加 `register("chicken", EntityProvider.Builder.<Chicken>create(Chicken::new).setDefaultType(EntityTypes.CREATURE).setRenderer(...).setCodec(LivingEntity.CODEC).build())`；`canBeSaved` 默认 true（进存档）。
   - **贴图路径拼接规则**（错了编译期查不出来，运行时才崩）：实体 = `Fight.EntityTexturePath(relativePath)` → `assets/texture/entity/{relativePath}`（渲染器构造收的是"去掉 `entity/` 前缀"的相对路径，如 `"chicken/chicken.png"` → `assets/texture/entity/chicken/chicken.png`）；物品 = `Fight.ItemTexturePath(relativePath)` → `assets/texture/item/{relativePath}`；`Items.register(name)` 简写拼 `item/{name}.png`；刷怪蛋用 `registerSpawnEgg("spawn_egg_chicken", Entities.CHICKEN)` → `item/spawn_eggs/{name}.png`。**贴图不在简写规则对应的目录里就必须写显式路径**。
   - 贴图运行时直读（`Gdx.files.internal`，不是资源清单）→ 不用登记，但**按 id 缓存，加了/换了贴图必须重启游戏**。`Resource.ofTextureRegion` 是延迟加载（构造只登记 id→路径，首次 `get()` 才加载）。
   - 音效同理：`Sounds` 里没有的类别沿用现成的（生物受击音效**不用自己挂**——`EventSystem.java:42` 把 `EventEnemyAttacked` 订阅到 `EventTypes.ENTITY_HURT`，`world/event/EventEnemyAttacked.java:18` 统一播 `Sounds.ENTITY_HURT_3`，音频文件是 `assets/audio/sound/entity/damage/hit_3.ogg`）。
4. **不用动的**：`screen/MainGameScreen.java` 的注册顺序（`EntityTypes.init()` :48 → `Entities.init()` :49 → `Items.init()` :51 → `ItemGroups.init()` :53 → `BlockDropLootTables.init()` :55 → `EntityDeathLootTables.init()` :56）已经全了；死亡掉落按实体 id 查表，改 `registry/EntityDeathLootTables.java` 注册 `LootGroup.of(...)` 即可，不需改 `MainGameScreen`。
   - **概率掉落**用权重表达：要"90% 掉 1 个"，就 `LootEntry.of(物品, 1, 1, 9f)` + `LootEntry.of(ItemStack.VOID, 1, 1, 1f)`；命中的 `VOID` 被 `world/loottable/entity/EntityDeathLootTable.java` 的 `if (itemStack.isVoid()) continue;` 跳过，**不会生成"空气物品实体"**。
5. **刷怪蛋 vs 自然刷新**：只要刷怪蛋就用 `Items.registerSpawnEgg(...)`；自然刷新是另一件事——实现 `interfaces/world/entity/LivingEntityGenFactory<T>`：`getGenInterval()` 返回该工厂刷怪间隔（现实秒，>0）、`create(World, float genX, float genY)` 返回本次要生成的实体数组最多 `ONCE_MAX_GEN` 只、按需覆写 `isValidGenPos(world, x, y)` 声明环境规则（默认中心格 `isWalkable()`）；墙体/实体碰撞与就近落位由 `EntityGenSystem` 统一处理，工厂不要自己做。然后在对应时段系统的 `registerFactories()` 里 `addGenFactory(Fight.ID("id"), new XxxGenFactory())`：夜晚用 `MonsterGenerationSystem`（上限 30，现有 slime 40s / zombie 20s），白天用 `UndergroundCreatureGenSystem`（上限 20，现有 puffer_fish 60s / chicken 50s）；系统只需 `getMaxCount()` 上限，不再有 `maxGenSpan`。`world/item/consumption/SpawnEggItem.java` 的 `use()` 直接把实体放到鼠标世界坐标，**不做 canStand 校验**（既有行为，所有刷怪蛋共用）。
6. **要加"实体固定属性"（生命上限 / 移速 / 攻击力……）时，不要往实体类加字段**：走 `world/entity/abs/AttributesModifier`（挂在 `Entity.Property` 上，每实体一份）。流程是——① `registry/PropertyTypes.java` 加一个 `PropertyType<T>` 键；② `getXxx()` 读 **当前值**（`getOrDefault(type, 默认值)`；**当前值缺省就等于原始值**，只有被效果改过才有自己的条目）、`setXxx()` 通常写 **原始值**（`setBase(type, value)`，只改原始值、不会清掉正在生效的当前值），但同一个键若"原始值 = 固定上限、当前值 = 会变的量"，写当前值要用 `set(type, value)`（见 `setCurHealth`）；③ 需要临时增益就只 `set(type, 当前值)`、结束时 `restore(type)`，**不要**自己存"改之前是多少"（存进效果自己的 map 会随存档丢，`EffectMoveSpeed` 的老 TODO 就是这么来的）；④ 落盘：**原始值和当前值都由 `AttributesModifier.CODEC` 写进 `"attributes"` 字段**（结构 `{"base": …, "current": …}`，current 只存与原始值不同的项），所以只要经 `setBase` / `set` 写入就会自动入档，**不要再往 `writeCatData` 里塞属性值**（`cats` 现在只剩派生数据：`curSpeed`、`handIndex`）。当前血量这种"不从原始值派生"的数据正是靠 `current` 层存的，改成只存原始值就会读档回满血。已有示例：`LivingEntity.getMaxHealth/setMaxHealth`、`LivingEntity.getCurHealth/setCurHealth`（`ENTITY_HEALTH` 一个键存两值：原始值 = 最大血量、当前值 = 当前血量；`setCurHealth()` 只写当前值（钳到 `[0, 最大血量]`）、`setMaxHealth()` 才写原始值并压当前血量）、`Entity.getSpeed/setSpeed/getBaseSpeed`、`Enemy.getMeleeDamage/setMeleeDamage`。

## 十二、渲染器分层与 Context 池化

- `EntityProvider.Builder.setRenderer(Supplier)` 是**注册期立即 `get()`**（`interfaces/world/entity/EntityProvider.java`），`renderer` 为 final 字段 → **每种实体只有一个渲染器实例**，允许在渲染器里缓存东西；但**不要让它每帧 new 对象**。
- 三层结构，按需覆写：
  - `interfaces/render/world/entity/EntityRenderer.java` 的 `StandardRenderer<T>`：一个 `bodyTextureRegion` + `draw(batch, entity, context)`（9 参 `batch.draw`）+ 空的 `drawShape`（实体是**贴图**还是**纯色形状**由子类决定）。
  - `render/world/entity/LivingEntityRenderer.java`：身体绘制之外做受击变红、手持物品；`flipWhenFacing`（贴图水平镜像开关，默认 false）在这里。**影子不在这里画**——`drawShadow` 只转发 `EntityRenderer.Shadow.draw`，由 `EntityRenderSystem` 的"影子趟"统一调用（同一渲染层内先画完所有影子、再画所有身体）。
  - 子类只做装配：`EnemyRenderer`（16 行）、`PlayerRenderer`（仅构造装配，贴图 `player/player.png`）。
- **`Context` 是池化对象**，实体/物品/方块/BlockEntityRenderer **各有独立的 `Context implements Pool.Poolable`（4 个，无公共基类）**；**墙体渲染器不再自带 Context，复用 `BlockRenderer.Context`**（`WallRenderer extends BlockRenderer`）。每帧流程是 `renderer.getContext(entity)` → `renderer.draw(batch, entity, context)` → `renderer.freeContext(context)`（`system/abs/EntityRenderSystem.java:31-46`，形状走 `:48-63`）。
  - **给 `Context` 加字段，必须同时加到 `reset()` 里复位**，否则上一帧/上一个实体（或另一张地图）的取值会泄漏到下一个实体，表现为随机闪一下。
- 渲染器与实体互不认识具体生物类：要区分外观就加**渲染器自己的开关/子类**，不要 `instanceof`；而"这个实体是否需要某能力"的开关放在渲染器实例上、由注册处配置。

## 十三、新增一个附着物 / 植物

附着物（`Attachment`）= "必须附着在下方方块之上、被破坏就破碎掉落物品"的方块；植物（`Botany`）是它的**有状态子类**。它们**单独占 `Chunk` 的一列**（`Chunk.attachments`），不进 `blocks` 数组 → **不参与碰撞与寻路，实体能穿过去**（想挡路得走 `Wall` 体系）。

以新增植物为例（现成参照 `world/block/instance/attachment/BotanyPotato.java`）：

1. **类**：植物 `extends Botany`，构造 `super(new Property())`；必须写四块——`tick(World, float)`（生长逻辑）、`public int maxGrowLevel()`（**抽象方法，不写编译不过**；取值 = 阶段贴图张数 − 1）、`protected Xxx createSelf()`（`return new Xxx()`）、其它什么都不用写。`tick` 里的上限守卫用 `isFullyGrown()`，别自己写 `getGrowLevel() >= 数字`（上限散写两处早晚不一致）。共享型装饰物直接 `extends Attachment`（不实现 `Tickable`，就不进 tick 列表）。
   - **不要覆写 `createInstance()`**：`Botany` 已经写好"出副本 + 从原型复制 `identifier`/`renderer`"；只覆写 `createSelf()`。
   - `Botany.createSelf()` 的返回类型是**协变的**（`protected abstract Botany createSelf()`），子类返回自己的类型即可，调用方不用强转。
2. **注册**：`registry/Blocks.java` 里
   - 植物：`registerBotany("potato", BotanyPotato::new, "potatoes_stage_0.png", ..., "potatoes_stage_3.png")` — 多个贴图按**生长等级从小到大**给，渲染器按 `getGrowLevel()` 选帧、超出就拿最后一帧（`AttachmentRenderer` 里 `Math.min(level, length - 1)`，所以上限写大了只会一直画最后一张、不会崩，但**上限的正确取值就是"贴图张数 − 1"**：土豆 4 张配 3、小麦 8 张配 7）。
   - 单贴图装饰物：`registerAttachment("torch", TorchAttachment::new, "torch.png")`。
   - 贴图根目录是 `assets/texture/blocks/attachment/crops/`（`Fight.AttachmentTexturePath("crops/xxx.png")` → `ATTACHMENT_TEXTURE_ROOT = BLOCK_TEXTURE_ROOT + "attachment/"`）；**方块**的贴图目录也是 `texture/blocks/`，贴图目录少写一层 `blocks/` 就会在启动时报资源加载失败。
3. **登记放置规则**（**必做，漏了就是"右键毫无反应"**）：在 `registry/AttachmentPlacements.java` 里登记，二选一，**一个附着物只能选一种方案**：
   - `registerWhitelist(Blocks.POTATO, Blocks.FARMLAND_DRY)` — 只能放在这些方块上；
   - `registerBlacklist(Blocks.SUNFLOWER, Blocks.WATER)` — 不能放在这些方块上，其他都能放。
   - 登记位置就在该类的 **`static { ... }` 静态块**里（与现有那行土豆规则放一起）；`init()` 只负责打日志，由 `MainGameScreen.show()` 在 `Blocks.init()` **之后**调用以触发类加载。**规则数据必须等方块注册完才能登记**（要引用 `Blocks.XXX`），所以别把它挪到 `Blocks` 之前——真挪错了会在启动时报"方块还没注册完就登记了附着物的放置规则"。
   - 判定：**空气方块一律不能附着**（无条件保底，空黑名单 = 除了空气哪都能放）；**没登记过的附着物一处都放不了**；方案记在内部的 `ATTACHMENT_RULE` 里，所以两张表**不存在"同时命中谁优先"**，换方案重复注册会报错并忽略；同方案可多次注册**累加**（重复方块自动去重）。
   - 规则**只在玩家放置时生效**，读档直接写进区块、不查表。
   - **"附着物的支撑方块"就是它自己那一格坐标处的方块**（**别理解成 y 减 1 那一格**）：`placeAttachment` 把鼠标坐标 `Util.fastRound` 成格坐标后，**附着物就放在这一格**，同时拿**这一格的方块**去查放置规则。所以白名单里写"耕地方块"就等于"鼠标点耕地就能种在耕地上"，附着物和耕地同处一格。放置成功后两者再无引用关系，格子里那个方块只是当初允许放置的依据；该格方块一变，这一格的附着物就该跟着没（`removeBlock`/`replaceBlock` 用**同一格坐标、不加 y 偏移**去 `destroyAttachment`）。
4. **掉落物**：掉落**只有掉落表一条路**——在 `registry/BlockDropLootTables.java` 的 `static {}` 里 `register(<方块>.getIdentifier(), Builder.create().setGroups(...).build())`，掉自身的方块直接用 `dropSelf(...)` 列进去；作物按 `LootCondition.IMMATURE`/`MATURE` 分组（成熟度由 `Attachment#beDestroyed` 传进 `generate`），未成熟组掉种子、成熟组掉收获物。`Attachment` 上**没有** `droppedItem` 字段，别再写 `setDroppedItem`。**没登记表的方块/墙体/附着物被打掉后什么都不掉**（没有"掉自身物品"的兜底，注册期也不校验），所以新方块想要掉落就必须来登记。
5. **玩家放置**：用 `CropItem`（`world/item/consumption/CropItem.java`）—— **种植是"物品对着方块交互"，所以它覆写的是 `useOn()`（右键）而不是 `use()`（左键）**：`useOn` 只做"`placeAttachment` 成功吗"，**不再硬编码任何方块**（能不能种由步骤 3 的规则表决定），失败不消耗物品、不播音效。**左键拿在手里点不会有任何反应、也不会消耗**（继承 `Item.use` 的 `false`）。左键破坏**天然优先于同格的方块**（`WorldInputHandleSystem` 的空手左键分支先查附着物）；同格方块被挖/被替换时，`ChunkSystem.removeBlock`/`replaceBlock` 会调 `destroyAttachment(round.x, round.y)`（**同一格坐标、不加 y 偏移**）把失去支撑的附着物一并破坏。**不用改 `MainGameScreen`。**
6. **存档**：走 `Attachment.CODEC`（每格状态由 `Botany.readCatData/writeCatData` 存进 `Cats`，键 `"growLevel"`）；JSON 键名是历史遗留的 `"botany"`，**别改**，改了旧存档读不出来。加新的每格状态就在 `readCatData`/`writeCatData` 里加一对键。
7. **区块挂载要重新登记（写新附着物时不用管，但改动 `ChunkSystem` 时务必记得）**：每格独享的附着物**只把数据存进区块**，它的"运行时登记"（`blockInstances` 那一条 + `TimeSystem` 的 tick）不会随存档回来。`ChunkSystem.addChunk` 遍历 `blocks` 列时**必须顺带遍历 `attachments` 列**并 `addBlockInstance()`，`removeChunk` 对称地只摘除、**不掉包**。漏掉加载侧的后果有两个而且都很隐蔽：读档出来的植物**不再生长**，以及**挖掉它下面的方块会崩**（`destroyAttachment → removeBlockInstance` 用 `id@instance.hashCode` 当键，查不到就报"实例从未添加过"，异常抛在世界更新链上会打断整帧）。

## 十四、新增聊天命令 / 接入聊天界面

1. **注册命令**：在 `ttk.muxiuesd.command` 新建 `Command` 实现，在 `registry/Commands.java` 加 `public static final Command XXX = register("xxx", new XxxCommand());`（id 变为 `fight:xxx`；`MainGameScreen.show()` 的 `Commands.init()` 会触发类初始化/注册，位于 `Items.init()` 之后）。
2. **声明参数元数据**：实现 `getParameters()` 返回按输入顺序排列的 `CommandParameter` 列表（`required`/`optional`/`literal`，每个参数带说明与 `SuggestionProvider`）；`/help` 用法、根候选、Tab 补全与 `ChatCommandHintsOverlay` 都读取这一份，不要手写 usage。
3. **执行**：实现 `execute(CommandContext, CommandArguments, CommandFeedback)`；用 `CommandArguments.requireCount/requireCoordinate/requirePositiveInt` 校验并抛出 `CommandArgumentException`（显示时自动附带 usage）；通过 `feedback.info/error` 输出，**不要**在命令里直接切屏、改消息栏或持有 `World` 之外的静态状态。`CommandContext` 提供 `getWorld/getPlayer/getPlayerSystem/getTimeSystem/getChunkSystem`。
4. **补全候选**：`SuggestionProvider` 只读游戏状态，返回 `List<CommandSuggestion>`（`value` 是 Tab 写入的完整值，可带说明）；`CommandParameter`/`CommandAssistant` 会按当前前缀过滤与去重；无候选来源用 `SuggestionProvider.NONE`。
5. **聊天界面**：`ChatUIScreen` 继承 `FightUIScreen`，构造时 `setInputCaptured(true)`；所有子组件由 `syncChatInterface()` 经 `UIScreen.syncComponentAttachment` 管理；消息通过 `ChatSystem.addMessage` 追加；输入框用 `FightUITextField`（最大长度 256）；Enter/Esc 只记录请求，由 `ChatSystem.update` 统一切屏；补全在 `ChatUIScreen.keyDown` 的 Tab 分支调 `commandAssistant.confirm()`，↑↓ 只移动高亮。
6. **输入独占**：不要直接拦 `Gdx.input`；界面级需求用 `UIScreen.setInputCaptured(true)`，世界交互/玩法系统依赖 `InputBinding.isCaptured()` 或既有的屏幕/`mouseOverUI` 门控。`WorldInputHandleSystem.tick` 在独占期间会清空积压事件并直接 return。
7. **新增聊天相关 UI/逻辑的联动文档**：改聊天/命令交接点时同时更新 `docs/模块逻辑/16-聊天与命令.md` 与 `docs/架构说明.md` §10.7。
