package ttk.muxiuesd.system;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import game.muxiuesd.bedrockcore.data.JsonDataWriter;
import game.muxiuesd.bedrockcore.serialization.DataResult;
import game.muxiuesd.bedrockcore.serialization.RawObject;
import game.muxiuesd.bedrockcore.serialization.RawObjectJsonConverter;
import game.muxiuesd.bedrockcore.util.Log;
import game.muxiuesd.bedrockcore.util.Timer;
import game.muxiuesd.bedrockcore.util.UnifiedFileUtil;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.data.PlayerDataOutput;
import ttk.muxiuesd.event.EventBus;
import ttk.muxiuesd.event.EventTypes;
import ttk.muxiuesd.event.poster.EventPosterPlayerDeath;
import ttk.muxiuesd.interfaces.Tickable;
import ttk.muxiuesd.key.KeyBindings;
import ttk.muxiuesd.registrant.Gets;
import ttk.muxiuesd.registrant.Registries;
import ttk.muxiuesd.registry.*;
import ttk.muxiuesd.system.abs.WorldSystem;
import ttk.muxiuesd.system.game.GUISystem;
import ttk.muxiuesd.system.game.SpatialAudioSystem;
import ttk.muxiuesd.ui.screen.PlayerHUDUIScreen;
import ttk.muxiuesd.ui.screen.PlayerUIScreen;
import ttk.muxiuesd.util.Direction;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.block.abs.Block;
import ttk.muxiuesd.world.block.instance.BlockAir;
import ttk.muxiuesd.world.block.instance.BlockWater;
import ttk.muxiuesd.world.entity.ItemEntity;
import ttk.muxiuesd.world.entity.player.GameMode;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.entity.player.PlayerDebugger;
import ttk.muxiuesd.world.item.ItemStack;

/**
 * 玩家系统
 * <p>
 * 游戏的玩家实体必须由此系统管理，由此系统提供玩家实体才是合法的
 * */
public class PlayerSystem extends WorldSystem implements Tickable {
    public static final String PLAYER_DATA_FILE_NAME = "player_data.json";

    /// 脚步粒子同一时间最多存在的数量
    private static final int MAX_FOOTSTEP_PARTICLES = 16;

    public static boolean debugMode = true; //是否启用debug模式

    //玩家相关的GUIScreen
    public static PlayerHUDUIScreen PLAYER_HUD_SCREEN;
    public static PlayerUIScreen PLAYER_INVENTORY_SCREEN;

    private Player player;
    private Vector2 playerLastPosition;
    private boolean playerLoaded;   //本世界是否读取了已游玩的玩家存档（true=进入时回到上次退出位置）

    private Timer<?> bubbleEmitTimer;  //气泡粒子发射计时器
    /// 每帧采样的移动方向（已归一化，零向量表示无输入）：加速度在 tick 里按逻辑帧写入
    //private float moveInputX, moveInputY;

    public PlayerSystem(World world) {
        super(world);
        this.bubbleEmitTimer = new Timer<>(0.5f);

        WorldInfoTypes.INT.putIfNull(Fight.PLAYER_VISUAL_RANGE);
        WorldInfoTypes.FLOAT.putIfNull(Fight.PLAYER_HEARING_RANGE);
        WorldInfoTypes.FLOAT.putIfNull(Fight.PLAYER_PICKUP_RANGE);

        PLAYER_HUD_SCREEN = new PlayerHUDUIScreen(this);
        PLAYER_INVENTORY_SCREEN = new PlayerUIScreen(this);
    }

    @Override
    public void initialize () {
        //有玩家数据就读取（含上次退出的位置 → 重新进入回到那里）
        if (UnifiedFileUtil.fileExists(Fight.getPathSavePlayer(), PLAYER_DATA_FILE_NAME)) {
            this.setPlayer(this.readPlayerData());
            this.playerLoaded = true;   //已游玩过：进入时保持上次退出位置
            Log.print(TAG(), "探查到玩家数据文件，读取玩家数据");
        }else {
            Player newPlayer = Entities.PLAYER.create(getWorld());
            //仅新玩家采用创建世界时选择的初始模式；读取已有玩家存档时不覆盖当前模式
            newPlayer.setGameMode(GameMode.fromId(
                WorldInfoTypes.STRING.get(Fight.INITIAL_GAME_MODE)
            ));
            this.setPlayer(newPlayer);
            this.playerLoaded = false;   //首次进入：进入时放到出生点
            Log.print(TAG(), "未探查到玩家数据文件，新建玩家实体");
        }

        this.playerLastPosition = this.getPlayer().getPosition();

        GUISystem.getInstance().setCurScreen(PLAYER_HUD_SCREEN);

        //逻辑帧写入移动加速度：初始化顺序早于 EntitySystem，tick 注册也早于它，
        //保证本 tick 的移动意图在 EntitySystem 结算速度之前写入
        this.getManager().getSystem(TimeSystem.class).add(this);

        Log.print(TAG(), "PlayerSystem初始化完成！");
    }

    /**
     * 决定玩家进入世界的位置（由 ChunkSystem 在确定出生点后调用）：
     * <ul>
     *   <li>首次进入（新建玩家）：设置位置到出生点；</li>
     *   <li>重新进入已游玩存档（读档玩家）：保持读出的<b>上次退出位置</b>。</li>
     * </ul>
     * 此处<b>不加载区块</b>——玩家脚下的初始区块统一由 {@code ChunkSystem} 的预加载
     * （{@code update(-1.2f)}）加载，避免与预加载对同一区块重复 {@code addChunk}。
     */
    public void placePlayerAtInitialPosition (Vector2 spawn) {
        if (this.playerLoaded) {
            //读档位置已由玩家数据读出，保持不动（初始区块由预加载加载）
            //同步上一 tick 位置，避免首帧插值从 (0,0) 拖回读档位置
            this.player.syncPrevPosition();
            return;
        }
        //首次进入 → 设置到出生点（初始区块由预加载加载）
        this.player.setPosition(spawn.x, spawn.y);
        this.player.syncPrevPosition();
    }

    @Override
    public void update (float delta) {
        //默认为false
        this.bubbleEmitTimer.update(delta);

        Player player = this.getPlayer();
        //玩家同样遵守实体活跃规则：在静默组中（新加入尚未到下一 tick 判定）时不写任何玩家状态
        if (player == null || this.getManager().getSystem(EntitySystem.class).getIncationEntity().contains(player, true)) return;
        //玩家速度计算
        ChunkSystem cs = getManager().getSystem(ChunkSystem.class);
        Vector2 playerCenter = this.player.getCenterPos();
        //是否游泳：按中心点取样（取样点约定见 Entity.getCenterPos()）
        Block block = cs.getBlock(playerCenter.x, playerCenter.y);

        //玩家游泳
        if (this.bubbleEmitTimer.isReady() && block instanceof BlockWater) {
            //发射气泡粒子
            ParticleSystem pts = getManager().getSystem(ParticleSystem.class);
            pts.emitParticle(ParticleEmitters.ENTITY_SWIMMING, MathUtils.random(3, 7),
                playerCenter.set(playerCenter.x, playerCenter.y - 0.4f),
                new Vector2(MathUtils.random(1, 2), 0),
                player.getOrigin(),
                player.getSize().scl(0.2f), player.getSize().scl(0.05f),
                player.getScale(), MathUtils.random(0, 360), 2f);
        }

        //玩家行走脚下粒子（移速越快脚步越密集、粒子越多）
        this.emitFootstepParticle(player, cs);

        //实时更新立体音效的接听者坐标为玩家的坐标
        SpatialAudioSystem.getInstance().getAudioListener().setPos(this.player.getX(), this.player.getY(), 0f);
    }

    /**
     * 逻辑帧：把本帧采样的移动方向写成加速度（每 tick 只写一次，由 EntitySystem 统一结算）
     * */
    @Override
    public void tick (World world, float delta) {
        Player curPlayer = this.getPlayer();
        //玩家同样遵守实体活跃规则：静默期间不写加速度（新玩家第一个 tick 时 PlayerSystem 先于 EntitySystem 执行）
        if (curPlayer == null
            || this.getManager().getSystem(EntitySystem.class).getIncationEntity().contains(curPlayer, true)) return;

        curPlayer.setUsingItem(false);
        if (curPlayer.isDeath()) {
            EventBus.post(EventTypes.PLAYER_DEATH, new EventPosterPlayerDeath(getWorld(), curPlayer));
            this.remakePlayer();
            return;
        }

        this.handleInput(delta);

        float moveInputX = 0f;
        float moveInputY = 0f;
        //当前必须是 HUD 屏幕才处理玩家输入（背包/菜单打开时不处理）
        boolean isHUD = GUISystem.getInstance().getCurScreen() == PLAYER_HUD_SCREEN;
        if (isHUD) {
            //击退中不受输入控制（速度由击退物理接管，输入会覆盖击退速度）
            if (curPlayer.isKnockback()) return;

            //移动方向（放在 HUD 守卫内：打开GUI时不能移动）
            int inputX = 0;
            int inputY = 0;
            if (KeyBindings.PlayerWalkUp.wasPressed()) {
                inputY += 1;
            }
            if (KeyBindings.PlayerWalkDown.wasPressed()) {
                inputY -= 1;
            }
            if (KeyBindings.PlayerWalkLeft.wasPressed()) {
                inputX -= 1;
            }
            if (KeyBindings.PlayerWalkRight.wasPressed()) {
                inputX += 1;
            }

            if (inputX != 0 || inputY != 0) {
                // 计算方向向量的长度
                float length = (float) Math.sqrt(inputX * inputX + inputY * inputY);
                // 归一化并采样方向：真正写加速度在 tick 里（每逻辑帧只写一次）
                moveInputX = inputX / length;
                moveInputY = inputY / length;
            }
            if (moveInputX == 0f && moveInputY == 0f) return;

            float aMax = curPlayer.getMoveAcceleration();
            curPlayer.addAcceleration(moveInputX * aMax, moveInputY * aMax);
        }
    }

    /**
     * 玩家行走脚下粒子
     * <p>
     * 玩家移动（且脚下有方块）时，周期性向行走方向的反方向发出脚下碎片粒子。
     * 脚步间隔与每次粒子数量随移动速度变化：移速越快间隔越短、粒子越多
     * */
    private void emitFootstepParticle (Player player, ChunkSystem cs) {
        //只要玩家在移动就产生脚步粒子
        float curSpeed = player.getCurSpeed();
        if (curSpeed <= EntitySystem.MIN_SPEED) return;

        //是否踩在方块上：按中心点取样（取样点约定见 Entity.getCenterPos()）
        Vector2 playerCenter = player.getCenterPos();
        Block standingBlock = cs.getBlock(playerCenter.x, playerCenter.y);
        //空气方块与水方块不可产生脚步粒子
        if (standingBlock == null || standingBlock == Blocks.ARI || standingBlock == Blocks.WATER) return;
        //发射点在脚底：实体坐标是碰撞箱中心，脚底 = 中心 - 半高（碎片从脚下扬起，而不是从身体中心）
        Vector2 footPos = new Vector2(player.getX(), player.getY() - player.getHeight() / 2f);

        //移速挂钩：0~1 归一化（Player.MOVE_SPEED 为最大移速）
        float speedRatio = MathUtils.clamp(curSpeed / Player.MOVE_SPEED, 0f, 1f);

        //每次粒子数量：慢速 4~6 → 全速 7~9（移速越快越多）
        int count = MathUtils.round(MathUtils.lerp(4, 8, speedRatio)) + MathUtils.random(-1, 1);
        count = MathUtils.clamp(count, 4, 9);

        //上限控制：同一时间存在的脚步粒子最多 16 个，达到上限则不再发射（避免过量堆积）
        int activeCount = ParticleEmitters.FOOTSTEP.getActiveParticlesCount();
        if (activeCount >= MAX_FOOTSTEP_PARTICLES) return;
        count = Math.min(count, MAX_FOOTSTEP_PARTICLES - activeCount);

        //粒子向行走方向的反方向发出（玩家向前走，碎片向后扬起）
        Vector2 reverseVel = new Vector2(-player.getVelX(), -player.getVelY());

        ParticleSystem pts = getManager().getSystem(ParticleSystem.class);
        pts.footstepParticle(standingBlock, footPos, reverseVel, count, 0.5f);
    }

    /**
     * 键鼠输入处理
     * */
    private void handleInput (float delta) {
        Player curPlayer = this.getPlayer();

        //当前必须是 HUD 屏幕才处理玩家输入（背包/菜单打开时不处理）
        boolean isHUD = GUISystem.getInstance().getCurScreen() == PLAYER_HUD_SCREEN;

        //鼠标操作：悬停 HUD 的 UI 组件时禁用，避免既操作 UI 又触发玩家操作/与世界交互
        if (isHUD && !GUISystem.getInstance().mouseOverUI()) {
            //左键使用物品
            if (KeyBindings.PlayerUseItem.wasJustPressed()) {
                curPlayer.setUsingItem(curPlayer.useItem(getWorld()));
            }
            //头两个物品槽（0号和1号）快捷循环（鼠标中键，属鼠标操作）
            if (KeyBindings.PlayerChangeItem.wasJustPressed()) {
                if (curPlayer.getHandIndex() == 0) curPlayer.setHandIndex(1);
                else if (curPlayer.getHandIndex() == 1) curPlayer.setHandIndex(0);
            }
        }

        //键盘操作：只要在 HUD 屏幕就可执行（不受鼠标是否悬停 UI 影响，保证移动等键盘操作不被 UI 阻塞）
        if (isHUD) {
            //切换游戏模式（生存模式 <-> 创造模式）
            if (KeyBindings.PlayerSwitchGameMode.wasJustPressed()) {
                this.switchGameMode(curPlayer);
            }
            if (KeyBindings.PlayerDropItem.wasJustPressed()) {
                curPlayer.dropItem(curPlayer.getHandIndex(), 1);
            }
            if (KeyBindings.PlayerShortcutKey_1.wasJustPressed()) curPlayer.setHandIndex(0);
            if (KeyBindings.PlayerShortcutKey_2.wasJustPressed()) curPlayer.setHandIndex(1);
            if (KeyBindings.PlayerShortcutKey_3.wasJustPressed()) curPlayer.setHandIndex(2);
            if (KeyBindings.PlayerShortcutKey_4.wasJustPressed()) curPlayer.setHandIndex(3);
            if (KeyBindings.PlayerShortcutKey_5.wasJustPressed()) curPlayer.setHandIndex(4);
            if (KeyBindings.PlayerShortcutKey_6.wasJustPressed()) curPlayer.setHandIndex(5);
            if (KeyBindings.PlayerShortcutKey_7.wasJustPressed()) curPlayer.setHandIndex(6);
            if (KeyBindings.PlayerShortcutKey_8.wasJustPressed()) curPlayer.setHandIndex(7);
            if (KeyBindings.PlayerShortcutKey_9.wasJustPressed()) curPlayer.setHandIndex(8);
        }
    }

    /**
     * 切换玩家游戏模式（生存模式 <-> 创造模式）
     * */
    public void switchGameMode (Player player) {
        if (player == null) return;
        GameMode newGameMode = player.getGameMode() == GameMode.SURVIVAL
            ? GameMode.CREATIVE
            : GameMode.SURVIVAL;
        player.setGameMode(newGameMode);
        Log.print(TAG(), "玩家切换游戏模式：" + newGameMode.getDisplayName());
    }

    /**
     * 把当前玩家设置为指定的游戏模式，供命令等需要明确结果的入口使用。
     */
    public void setGameMode (GameMode gameMode) {
        if (gameMode == null) {
            throw new IllegalArgumentException("gameMode must not be null");
        }
        Player player = this.getPlayer();
        if (player == null) {
            throw new IllegalStateException("current player is unavailable");
        }
        player.setGameMode(gameMode);
        Log.print(TAG(), "玩家切换游戏模式：" + gameMode.getDisplayName());
    }

    /**
     * 玩家重开
     * */
    private void remakePlayer () {
        //移除旧的玩家实体
        Player oldPlayer = this.getPlayer();
        GameMode oldGameMode = oldPlayer.getGameMode();
        EntitySystem es = getManager().getSystem(EntitySystem.class);
        es.remove(oldPlayer);

        //生成新的玩家实体
        Player newPlayer = Entities.PLAYER.create(getWorld());
        //重生后保留原来的游戏模式
        newPlayer.setGameMode(oldGameMode);
        newPlayer.setEntitySystem(es);
        this.setPlayer(newPlayer);

        //复活到出生点（出生点是存档属性，已在世界信息中记录）
        float sx = WorldInfoTypes.FLOAT.get(Fight.SPAWN_X);
        float sy = WorldInfoTypes.FLOAT.get(Fight.SPAWN_Y);
        this.teleportToSpawnPoint(newPlayer, new Vector2(sx, sy));
        this.playerLastPosition = newPlayer.getPosition();
        es.add(newPlayer);

        //更新其他与玩家有关的配置
        CameraFollowSystem cfs = getManager().getSystem(CameraFollowSystem.class);
        cfs.setFollower(newPlayer);

        //播放复活音频
        getManager().getSystem(SoundSystem.class).playSpatialSound(Sounds.PLAYER_RESURRECTION, newPlayer);
    }

    /**
     * 把玩家传送到指定出生点坐标（出生点是首次进入/复活时用的位置）
     */
    private void teleportToSpawnPoint (Player player, Vector2 spawn) {
        player.setPosition(spawn.x, spawn.y);
        //确保出生点所在区块已加载
        ChunkSystem cs = getManager().getSystem(ChunkSystem.class);
        cs.loadChunkBlocking(cs.getChunkPos(spawn.x, spawn.y));
        //防御：万一出生点不在可站立位置，向上找安全处兜底
        this.ensureSafeSpawnPosition();
        //传送后同步上一 tick 位置，避免插值从传送前的位置拖到出生点
        player.syncPrevPosition();
    }

    /**
     * 确保玩家重生位置安全：向上搜索第一个可站立的位置
     * */
    private void ensureSafeSpawnPosition () {
        ChunkSystem cs = getManager().getSystem(ChunkSystem.class);
        float px = this.player.getX();
        float py = this.player.getY();
        //脚底 = 碰撞箱中心 - 半高（向上搜索可站立格时以脚为准，保证玩家的脚能落在那格上）
        float halfH = this.player.getHeight() / 2f;
        for (int i = 0; i < 64; i++) {
            float checkY = py + i;
            Block b = cs.getBlock(px, checkY - halfH);
            //空气方块可站立
            if (b == Blocks.ARI || b instanceof BlockAir) {
                this.player.setPosition(px, checkY);
                return;
            }
        }
        //找不到安全位置就保持默认位置
    }

    @Override
    public void dispose () {
        this.savePlayerData();
    }

    /**
     * 保存玩家数据
     * */
    public void savePlayerData () {
        JsonDataWriter dataWriter = new JsonDataWriter();
        RawObjectJsonConverter.toJson(dataWriter, Player.CODEC.encode(this.getPlayer()));

        PlayerDataOutput playerDataOutput = new PlayerDataOutput();
        playerDataOutput.output(dataWriter);

        Log.print(TAG(), "玩家数据保存成功！");
    }

    /**
     * 读取玩家数据
     * */
    public Player readPlayerData () {
        String playerJson = UnifiedFileUtil.readFileAsString(Fight.getPathSavePlayer(), PLAYER_DATA_FILE_NAME);
        RawObject playerRaw = RawObjectJsonConverter.fromJson(playerJson);
        DataResult<Player> playerResult = Player.CODEC.decode(playerRaw);
        //error 但 result 有值时也使用解码结果（如旧存档缺失新字段导致的部分失败），避免玩家数据整体丢失
        if (playerResult.result().isPresent()) {
            return playerResult.result().get();
        }
        Log.error(TAG(), "玩家读取失败！json原文：" + playerJson);
        //必须经 EntityProvider 创建（实体持有 provider，直接 new 会导致 provider 为 null）
        return Entities.PLAYER.create(getWorld());
    }


    /**
     * 获取玩家的唯一方式，其他地方获取玩家也是通过这个方法
     * */
    public Player getPlayer () {
        return this.player;
    }

    /**
     * 设置玩家实体
     * <p>
     * 不支持外部随意设置玩家实体，防止出问题，所以是私有方法
     * */
    private void setPlayer (Player newPlayer) {
        if (newPlayer != null) {
            this.player = newPlayer;
            if (debugMode) {
                PlayerDebugger.items(newPlayer);
            }
        }
    }

    /**
     * 检查玩家是否移动
     * */
    public boolean playerMoved () {
        Vector2 lp = this.playerLastPosition;
        Vector2 np = this.getPlayer().getPosition();
        boolean result = !lp.equals(np);
        if (result) this.playerLastPosition = np;
        return result;
    }

    private void test () {
        Registries.ITEM.getMap().values().forEach(item -> {
            ItemStack itemStack = new ItemStack(item);
            ItemEntity itemEntity = (ItemEntity) Gets.ENTITY(Entities.ITEM_ENTITY, this.getPlayer().getEntitySystem());
            itemEntity.setItemStack(itemStack);
            Direction direction = this.player.getDirection();
            itemEntity.setVelocity(direction, MathUtils.random(0.7f, 1.2f));
            itemEntity.setSpeed(3f);
            itemEntity.setPosition(this.player.getCenterPos());
        });

        Array<ItemEntity> entityArray = this.getPlayer().getEntitySystem().getEntityArray(EntityTypes.ITEM_ENTITY);
        System.out.println(entityArray.size);
    }
}
