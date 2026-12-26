package ttk.muxiuesd.system;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import game.muxiuesd.bedrockcore.util.Log;
import game.muxiuesd.bedrockcore.util.Timer;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.event.EventBus;
import ttk.muxiuesd.event.EventTypes;
import ttk.muxiuesd.event.poster.EventPosterBlockReplace;
import ttk.muxiuesd.interfaces.Tickable;
import ttk.muxiuesd.registrant.Registries;
import ttk.muxiuesd.registry.AttachmentPlacements;
import ttk.muxiuesd.registry.Biomes;
import ttk.muxiuesd.registry.BlockDropLootTables;
import ttk.muxiuesd.registry.Blocks;
import ttk.muxiuesd.registry.WorldInfoTypes;
import ttk.muxiuesd.system.abs.WorldSystem;
import ttk.muxiuesd.util.ChunkPosition;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.util.WorldMapNoise;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.biome.Biome;
import ttk.muxiuesd.world.biome.BiomeSampler;
import ttk.muxiuesd.world.block.BlockPos;
import ttk.muxiuesd.world.block.abs.Attachment;
import ttk.muxiuesd.world.block.abs.Block;
import ttk.muxiuesd.world.block.abs.BlockEntity;
import ttk.muxiuesd.world.block.abs.BlockWithEntity;
import ttk.muxiuesd.world.block.instance.BlockAir;
import ttk.muxiuesd.world.block.instance.BlockWater;
import ttk.muxiuesd.world.chunk.Chunk;
import ttk.muxiuesd.world.chunk.ChunkLoadTask;
import ttk.muxiuesd.world.chunk.ChunkUnloadTask;
import ttk.muxiuesd.world.chunk.MainWorldChunkGenerator;
import ttk.muxiuesd.world.chunk.abs.ChunkGenerator;
import ttk.muxiuesd.world.entity.abs.Entity;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.hitbox.RectHitbox;
import ttk.muxiuesd.world.spawn.SpawnPointFinder;
import ttk.muxiuesd.world.wall.Wall;

import java.util.ArrayList;
import java.util.Objects;
import java.util.concurrent.*;

/**
 * 区块系统
 * <p>
 * 世界地图运行的核心系统，每一个区块持有方块、墙体以及植物的数据，这个系统负责统筹世界上所有的区块
 * */
public class ChunkSystem extends WorldSystem {
    public final String TAG = this.getClass().getName();
    public static final float Slope = 1000.0f;   // 地形坡度，生成地形时的参数（世界坐标→噪声坐标分频；越大地形越平缓、大陆越大）

    private Player player;
    private Vector2 playerLastPosition;
    private WorldMapNoise worldNoise;
    private BiomeSampler biomeSampler;   //群系采样器（Voronoi 海陆 + 温度湿度高度查表 + 河流湖泊）
    private Timer<?> chunkLoadTimer = new Timer<>(0.5f, 0.5f);

    //方块实例，不带有方块实体的同一种方块在world里只有一个实例，带有方块实体的方块都是单独一个实例
    private final ConcurrentHashMap<String, Block> blockInstances = new ConcurrentHashMap<>();
    //方块实体，每一个方块实体都是一个单独的实例
    private final ConcurrentHashMap<BlockWithEntity, BlockEntity> blockEntities = new ConcurrentHashMap<>();

    // 当前活跃的线程
    private ArrayList<Chunk> activeChunks = new ArrayList<>();
    // 加载和卸载区块的延迟队列
    private ArrayList<Chunk> _loadChunks = new ArrayList<>();
    private ArrayList<Chunk> _unloadChunks = new ArrayList<>();
    // 线程池
    private ExecutorService executor;
    private ConcurrentHashMap<ChunkPosition, Future<Chunk>> chunkLoadingTasks;
    private ConcurrentHashMap<ChunkPosition, Future<Chunk>> chunkUnloadingTasks;


    public ChunkSystem(World world) {
        super(world);
    }

    @Override
    public void initialize () {
        Long seed = WorldInfoTypes.LONG.get(Fight.WORLD_SEED);
        this.worldNoise = new WorldMapNoise(seed);
        //触发 Biomes 类静态初始化（注册全部群系到 Registries.BIOME），再建采样器
        Biomes.init();
        this.biomeSampler = new BiomeSampler(seed, Registries.BIOME.getMap().values());

        PlayerSystem ps = getWorld().getSystem(PlayerSystem.class);
        this.player = ps.getPlayer();
        this.playerLastPosition = new Vector2(this.player.getX() + 10000, this.player.getY() + 10000);

        this.initPool();

        //确定出生点（存档无出生点数据时，用种子计算并保存到世界信息）
        Vector2 spawnPoint = this.ensurePlayerSpawnPoint(seed);
        //决定玩家进入位置：首次进入→出生点；重新进入已游玩存档→上次退出位置
        //（确保出生点被计算后，再交给 PlayerSystem 判断用出生点还是读档位置）
        ps.placePlayerAtInitialPosition(spawnPoint);

        // 预加载一次（基于玩家确定后的最终位置）
        this.update(-1.2f);
        Log.print(TAG, "ChunkSystem初始化完成！");
    }

    /**
     * 确保玩家出生点存在并返回出生点坐标（出生点是存档属性，随世界信息读写）
     * <p>
     * 存档无出生点 → 用种子计算一个合法的陆地出生点（非海洋/河流/湖泊、方块非水）并保存；
     * 已有 → 读取。*不在此处移动玩家*——玩家首次进世界/复活是否用出生点由 PlayerSystem 决定。
     */
    private Vector2 ensurePlayerSpawnPoint (long seed) {
        float spawnX, spawnY;
        if (!WorldInfoTypes.FLOAT.containsKey(Fight.SPAWN_X.getKey())) {
            //存档无出生点 → 计算并保存
            Vector2 spawn = new SpawnPointFinder(seed, this).findLandSpawn();
            spawnX = spawn.x;
            spawnY = spawn.y;
            WorldInfoTypes.FLOAT.put(Fight.SPAWN_X.getKey(), spawnX);
            WorldInfoTypes.FLOAT.put(Fight.SPAWN_Y.getKey(), spawnY);
        } else {
            //有出生点 → 读取
            spawnX = WorldInfoTypes.FLOAT.get(Fight.SPAWN_X.getKey());
            spawnY = WorldInfoTypes.FLOAT.get(Fight.SPAWN_Y.getKey());
        }
        return new Vector2(spawnX, spawnY);
    }

    @Override
    public void update(float delta) {
        if (delta == -1.2f) {
            // 预加载
            // 先强制加载一次玩家所在的区块
            ChunkPosition playerChunkPosition = this.getPlayerChunkPosition();
            Chunk chunk = this.initChunk(playerChunkPosition.getX(), playerChunkPosition.getY());
            this.addChunk(chunk);

            EntitySystem es = getWorld().getSystem(EntitySystem.class);
            es.initLoadEntities(playerChunkPosition);
            return;
        }

        PlayerSystem ps = getWorld().getSystem(PlayerSystem.class);
        this.player = ps.getPlayer();
        this.chunkLoadTimer.update(delta);

        // 检查线程池里的区块是否加载完成
        if (!this.chunkLoadingTasks.isEmpty()) {
            for (ChunkPosition position : this.chunkLoadingTasks.keySet()) {
                if (this.isChunkLoaded(position)) {
                    // 如果加载完成，则将区块加入活跃队列
                    Chunk chunk = this.getLoadedChunk(position);
                    if (chunk != null) {
                        //因为有量子幽灵线程，不这么写会导致初始加载的几个区块中的某个位置的区块凭空添加两个实例
                        boolean exit = false;
                        for (Chunk loadChunk : this._loadChunks) {
                            if (loadChunk.getChunkPosition().equals(chunk.getChunkPosition())) {
                                exit = true;
                                break;
                            }
                        }
                        if (!exit) this.addChunk(chunk);
                        EntitySystem entitySystem = getManager().getSystem(EntitySystem.class);
                        entitySystem.loadEntities(this, chunk);
                    }
                    //移除任务
                    this.chunkLoadingTasks.remove(position);
                }
            }
        }
        if (!this.chunkUnloadingTasks.isEmpty()) {
            for (ChunkPosition position : this.chunkUnloadingTasks.keySet()) {
                if (this.isChunkUnloaded(position)) {
                    Chunk chunk = this.getUnloadedChunk(position);
                    if (chunk != null) {
                        this._unloadChunks.remove(chunk);
                        this.removeChunk(chunk);
                    }
                    this.chunkUnloadingTasks.remove(position);
                }
            }
        }

        if (!this._loadChunks.isEmpty()) {
            this.activeChunks.addAll(this._loadChunks);
            this._loadChunks.clear();
        }

        //把需要被卸载的区块放进线程池
        if (!this._unloadChunks.isEmpty()) {
            for (Chunk chunk : this._unloadChunks) {
                // 已经提交过卸载任务的区块跳过，避免重复提交导致并发写同一文件
                if (this.chunkUnloadingTasks.containsKey(chunk.getChunkPosition())) continue;
                // 生成任务并提交到线程池里卸载区块
                ChunkUnloadTask task = new ChunkUnloadTask(this, chunk);
                Future<Chunk> future = this.executor.submit(task);
                this.chunkUnloadingTasks.put(chunk.getChunkPosition(), future);
            }
            this.activeChunks.removeAll(this._unloadChunks);
            // 提交后立即清空，防止下一帧重复提交同样的卸载任务
            this._unloadChunks.clear();
        }

        // 更新正在活跃的区块
        for (Chunk chunk : this.activeChunks) {
            chunk.update(delta);
        }

        //更新方块实体
        for (BlockEntity blockEntity : this.blockEntities.values()) {
            blockEntity.update(delta);
        }

        if (this.chunkLoadTimer.isReady() && this.playerMoved()) {
            this.calculateNeedLoadedChunk();
            this.calculateNeedUnloadedChunk();
            this.playerLastPosition.set(this.player.getX(), this.player.getY());
        }
    }

    @Override
    public void dispose() {
        this.saveAllChunks();
        this.shutdownChunkLoadPool();
    }

    /**
     * 卸载保存现有的所有区块
     * */
    private void saveAllChunks() {
        Log.print(TAG, "保存游戏所有的区块信息。。。");
        for (Chunk chunk : this.activeChunks) {
            ChunkUnloadTask chunkUnloadTask = new ChunkUnloadTask(this, chunk);
            chunkUnloadTask.call();
        }
        Log.print(TAG, "游戏所有的区块信息完成保存！");
    }

    /**
     * 添加区块
     * */
    public void addChunk (Chunk chunk) {
        chunk.traversal((x, y) -> {
            //把区块里的方块实例加进系统里
            Block block = chunk.getBlock(x, y);
            this.addBlock(block, chunk.getWorldX(x), chunk.getWorldY(y));

            //每格独享的附着物读档出来之后也要重新挂回系统，否则它只活在区块数组里：
            //被破坏时removeBlockInstance会找不到它的实例而报错，也不会再进tick更新（不再生长）
            Attachment attachment = chunk.getAttachment(x, y);
            if (attachment != null && this.isInstanceAttachment(attachment)) {
                this.addBlockInstance(attachment);
            }
        });
        this._loadChunks.add(chunk);
    }

    /**
     * 移除区块
     * */
    public void removeChunk (Chunk chunk) {
        chunk.traversal((x, y) -> {
            //把区块里的方块实体实例从系统里移除
            Block block = chunk.getBlock(x, y);
            if (block instanceof BlockWithEntity blockWithEntity) {
                this.removeBlockInstance(blockWithEntity);
                //区块卸载：只从系统移除，不掉包。
                //方块实体的完整内容物已由 ChunkUnloadTask 随区块存档写盘保留，
                //若这里再走 beDestroyed 掉包会使内容物复制（同批物品既在存档又掉一份进世界）。
                this.removeBlockEntity(blockWithEntity, false);
            }

            //每格独享的附着物同样只从系统移除，内容还在区块数组里、随区块存档写盘，
            //区块再加载时由addChunk重新挂回，所以这里也不能走beDestroyed掉包
            Attachment attachment = chunk.getAttachment(x, y);
            if (attachment != null && this.isInstanceAttachment(attachment)) {
                this.removeBlockInstance(attachment);
            }
        });
    }

    /**
     * 添加方块，确切地说，是把这个方块的实例放进区块系统里确保可以被查询到
     * */
    public void addBlock (Block block, float wx, float wy) {
        Vector2 round = Util.fastRound(wx, wy);
        //如果新的方块是带有方块实体的方块
        if (block instanceof BlockWithEntity blockWithEntity) {
            //添加方块实体
            BlockEntity blockEntity = blockWithEntity.getBlockEntity();
            if (blockEntity == null) {
                blockEntity = blockWithEntity.createBlockEntity(new BlockPos(round), getWorld());
            }
            blockWithEntity.setBlockEntity(blockEntity);
            blockEntity.setBlock(blockWithEntity);

            this.addBlockEntity(blockWithEntity, blockEntity);
            this.addBlockInstance(blockWithEntity);
            //TODO 事件：添加方块实体

        }
        else if (block instanceof Attachment attachment) {
            //如果是附着物方块
            this.addBlockInstance(attachment);
        }
        else {
            //普通方块
            this.addBlockInstance(block);
        }
    }

    /**
     * 移除方块
     * */
    public Block removeBlock (float wx, float wy) {
        Block removed = this.getBlock(wx, wy);
        Vector2 round = Util.fastRound(wx, wy);

        Chunk chunk = this.getChunk(this.getChunkPosition(round));
        //区块未加载时无法移除
        if (chunk == null) return removed;
        GridPoint2 chunkBlockPos = Chunk.worldToChunk(round.x, round.y);

        //只移除独立实例（带方块实体/每格独享的附着物），全世界共享的实例（普通方块、共享型附着物）不能移除
        if (removed instanceof BlockWithEntity blockWithEntity) {
            this.removeBlockInstance(blockWithEntity);
        }else if (removed instanceof Attachment attachment && isInstanceAttachment(attachment)) {
            this.removeBlockInstance(attachment);
        }
        //附着物就跟它的支撑方块在同一格里：这一格的方块没了，这一格的附着物就悬空了，一并破坏掉
        //（用取整后的格子坐标算，不加偏移——附着物不在上面一格，它就在这一格）
        this.destroyAttachment(round.x, round.y);

        //用空气方块占位（不能直接 setBlock(null)，会触发 addBlock(null) NPE）
        chunk.setBlock(Blocks.ARI, chunkBlockPos.x, chunkBlockPos.y);

        //破坏方块粒子：被移除的非空气方块生成残渣粒子
        if (removed != Blocks.ARI) {
            this.getWorld().getSystem(ParticleSystem.class).blockBreakParticle(removed, round);
        }

        return removed;
    }


    /**
     * 向世界添加方块实例
     * <p>
     * 普通方块、共享型附着物全世界一个实例，方块实体、每格独享型附着物（植物等）每一个都是单独实例
     * */
    private void addBlockInstance (Block block) {
        String blockKey = this.getBlockKey(block);
        if (! this.blockInstances.containsKey(blockKey)) {
            this.blockInstances.put(blockKey, block);
        }

        //如果方快实现了tick方法就加进去执行tick更新
        if (block instanceof Tickable tickableBlock) {
            TimeSystem timeSystem = getWorld().getSystem(TimeSystem.class);
            timeSystem.add(tickableBlock);
        }
    }

    /**
     * 移除方块在这个区块系统所持有的实例
     * */
    private Block removeBlockInstance (Block block) {
        //如果方快实现了tick方法就移除它的tick更新
        if (block instanceof Tickable tickableBlock) {
            TimeSystem timeSystem = getWorld().getSystem(TimeSystem.class);
            timeSystem.remove(tickableBlock);
        }

        String blockKey = this.getBlockKey(block);
        //如果是带有方块实体的方块
        if (block instanceof BlockWithEntity blockWithEntity) {
            return this.blockInstances.remove(this.getBlockKey(blockWithEntity));
        }

        //普通方块与每格独享的附着物（附着物的键是实例的hashCode）
        //查不到键说明这个实例压根没登记过，是真缺陷，直接报错
        if (!this.blockInstances.containsKey(blockKey)) {
            throw new IllegalArgumentException("方块：" + blockKey + " 的实例从未添加过！！！");
        }

        return this.blockInstances.remove(blockKey);
    }

    /**
     * 添加方块实体
     * */
    private void addBlockEntity(BlockWithEntity block, BlockEntity blockEntity) {
        if (block == null || blockEntity == null) return;

        TimeSystem ts = getWorld().getSystem(TimeSystem.class);
        ts.add(blockEntity);
        this.getBlockEntities().put(block, blockEntity);

        blockEntity.setWorld(getWorld());
        blockEntity.bePlaced(getWorld(), this.player);
    }

    /**
     * 移除方块实体
     * */
    private BlockEntity removeBlockEntity (BlockWithEntity block) {
        return this.removeBlockEntity(block, true);
    }

    /**
     * 从系统中移除一个方块实体
     * @param block 带方块实体的方块
     * @param dropItems 是否把方块实体的内容物全部掉落进世界
     *                  <p>方块被玩家破坏时传 true（行为等同被摧毁，掉包）；
     *                  区块正常卸载传 false（内容物由 {@link ChunkUnloadTask} 随存档保留，绝不能再掉包，否则复制物品）
     * */
    private BlockEntity removeBlockEntity (BlockWithEntity block, boolean dropItems) {
        BlockEntity removed = this.getBlockEntities().remove(block);
        if (removed == null) return null;

        TimeSystem ts = getWorld().getSystem(TimeSystem.class);
        ts.remove(removed);
        if (dropItems) {
            removed.beDestroyed(getWorld(), this.player);
        }

        return removed;
    }

    /**
     * 放置方块
     * <p>
     * 这一格原本就有方块的话会被替换掉，被替换下来的旧方块走完整的破坏收尾（破坏音 + 残渣粒子 + 掉落）
     * @return 放置成功返回true；区块未加载等放不上来的情况返回false
     * */
    public boolean placeBlock (Block newBlock, float wx, float wy) {
        if (newBlock == null) {
            throw new NullPointerException("newBlock 不能为null！！！");
        }
        Vector2 round = Util.fastRound(wx, wy);
        Chunk chunk = this.getChunk(this.getChunkPosition(round));
        //区块未加载时无法放置
        if (chunk == null) return false;
        GridPoint2 chunkBlockPos = Chunk.worldToChunk(round.x, round.y);
        Block oldBlock = chunk.getBlock(chunkBlockPos.x, chunkBlockPos.y);

        //如果旧的方块是带有方块实体的方块
        if (oldBlock instanceof BlockWithEntity blockWithEntity) {
            this.removeBlockEntity(blockWithEntity);
            //TODO 事件：移除方块实体
            //移除对应的方块实例
            this.removeBlockInstance(oldBlock);
        }

        //这一格原来有方块，现在被换掉了，跟它同格的附着物就失去了支撑，一并破坏掉
        //（附着物和它的支撑方块在同一格里，所以这里不加偏移，就用这一格的坐标；
        //  这一格原本是空气的话不碰——没有方块可以失去，附着物继续附着在下方方块上）
        //旧方块自己也要走完破坏收尾：破坏音 + 残渣粒子 + 掉落
        //（损坏存档里未知id的格子解码失败会保持null，这种格子什么都不做）
        if (oldBlock != null && oldBlock != Blocks.ARI) {
            this.destroyAttachment(round.x, round.y);
            this.getWorld().getSystem(SoundSystem.class).playDestroySound(oldBlock, round.x, round.y);
            this.getWorld().getSystem(ParticleSystem.class).blockBreakParticle(oldBlock, round);
            this.dropDestroyed(oldBlock, round.x, round.y);
        }

        //如果新方块是带有方块实体的方块，需要新建一个实例再添加
        //createSelf() 里已经带好了标识符和渲染器，这里不用再补
        //setBlock 内部会统一调用 addBlock（只执行一次，避免 bePlaced 重复触发）
        if (newBlock instanceof BlockWithEntity blockWithEntity) {
            BlockWithEntity instance = blockWithEntity.createSelf();
            chunk.setBlock(instance, chunkBlockPos.x, chunkBlockPos.y);
        }else {
            chunk.setBlock(newBlock, chunkBlockPos.x, chunkBlockPos.y);
        }

        EventBus.post(EventTypes.BLOCK_REPLACE, new EventPosterBlockReplace(getWorld(), newBlock, oldBlock, wx, wy));

        return true;
    }

    /**
     * 破坏方块
     * <p>
     * 等价于把这一格替换成空气方块，破坏音、残渣粒子、掉落都由 {@link #placeBlock} 统一处理
     * */
    public void destroyBlock (Vector2 position) {
        this.destroyBlock(position.x, position.y);
    }
    public void destroyBlock (float wx, float wy) {
        this.placeBlock(Blocks.ARI, wx, wy);
    }

    /**
     * 放置墙体
     * <p>
     * 与方块物品放置方块一致：这一格原本有墙体的话会被替换掉，旧墙体走完整的破坏收尾
     * <p>
     * 与方块不同的是墙体是填满一格的障碍，放置前要检测目标格上有没有实体，有实体就放不了
     * @return 放置成功返回true，否则为false
     * */
    public boolean placeWall (Wall<?> wall, float wx, float wy) {
        Vector2 round = Util.fastRound(wx, wy);
        Chunk chunk = this.getChunk(this.getChunkPosition(round));
        //区块未加载时无法放置
        if (chunk == null) return false;
        GridPoint2 chunkWallPos = Chunk.worldToChunk(round.x, round.y);
        Block block = chunk.getBlock(chunkWallPos.x, chunkWallPos.y);
        //在空气方块或者水方块上不得放置墙体
        if (block instanceof BlockAir || block instanceof BlockWater) return false;

        //每一个墙体都是一个单独的实例，先建出来——碰撞检测要用它的碰撞箱
        //（原型墙的碰撞箱中心在世界原点，拿它判重叠永远判不中）
        Wall<?> instance = wall.createSelf(round);
        //目标格上站着实体就不能放，否则实体被卡在墙体里面
        for (Entity<?> entity : this.getWorld().getSystem(EntitySystem.class).getEntities()) {
            if (entity.getBodyHitbox() instanceof RectHitbox rectHitbox
                && instance.getHitboxRectangle().overlaps(rectHitbox.getRectangle())) return false;
        }

        //这一格原本有墙体，被替换下来的旧墙体走完整的破坏收尾
        Wall<?> oldWall = chunk.getWall(chunkWallPos.x, chunkWallPos.y);
        if (oldWall != null) {
            this.getWorld().getSystem(SoundSystem.class).playDestroySound(oldWall, round.x, round.y);
            this.getWorld().getSystem(ParticleSystem.class).blockBreakParticle(oldWall, round);
            this.dropDestroyed(oldWall, round.x, round.y);
        }

        chunk.setWall(instance, chunkWallPos.x, chunkWallPos.y);

        //通知寻路系统该格不可走了
        PathfindingSystem pathfindingSystem = this.getWorld().getSystem(PathfindingSystem.class);
        if (pathfindingSystem != null) pathfindingSystem.onWallChanged(round.x, round.y);

        return true;
    }

    /**
     * 破坏墙体
     * <p>
     * 清空这一格的墙体，然后破坏音、残渣粒子、掉落，与方块的破坏收尾完全一致
     * */
    public void destroyWall (Vector2 position) {
        this.destroyWall(position.x, position.y);
    }
    public void destroyWall (float wx, float wy) {
        Vector2 round = Util.fastRound(wx, wy);
        Chunk chunk = this.getChunk(this.getChunkPosition(round));
        //区块未加载时无法破坏
        if (chunk == null) return;
        GridPoint2 cp = Chunk.worldToChunk(round.x, round.y);
        Wall<?> wall = chunk.getWall(cp.x, cp.y);
        //没有墙体就什么都不做
        if (wall == null) return;
        chunk.setWall(null, cp.x, cp.y);

        //通知寻路系统该格可行走了
        PathfindingSystem pathfindingSystem = this.getWorld().getSystem(PathfindingSystem.class);
        if (pathfindingSystem != null) pathfindingSystem.onWallChanged(round.x, round.y);

        this.getWorld().getSystem(SoundSystem.class).playDestroySound(wall, round.x, round.y);
        this.getWorld().getSystem(ParticleSystem.class).blockBreakParticle(wall, round);
        this.dropDestroyed(wall, round.x, round.y);
    }

    /**
     * 一个方块类（方块、墙体、附着物）被打掉之后的掉落
     * <p>
     * 掉什么完全由掉落表决定：没登记表的方块/墙体/附着物打掉之后什么都不掉
     * */
    private void dropDestroyed (Block destroyed, float wx, float wy) {
        //方块与墙体没有成熟度，一律按未成熟处理
        BlockDropLootTables.generate(getWorld(), destroyed, new Vector2(wx, wy), false);
    }

    /**
     * 放置附着物
     * <p>
     * 当对应坐标上没有其他附着物、且正对着的方块允许它附着时才放置
     * @return 放置成功返回true，否则为false
     * */
    public boolean placeAttachment (Attachment attachment, float wx, float wy) {
        Chunk chunk = this.getChunk(wx, wy);
        //区块未加载时无法放置
        if (chunk == null) return false;
        //这里就这么写，没问题别动
        Vector2 round = Util.fastRound(wx, wy);
        GridPoint2 chunkPos = Chunk.worldToChunk(round.x, round.y);
        //如果这个坐标上没有其他附着物就可以放置
        if (chunk.hasAttachment(chunkPos.x, chunkPos.y)) return false;

        //附着物必须能放在下方的方块上，能放哪些由放置规则注册表决定
        Block below = this.getBlock(wx, wy);
        if (!AttachmentPlacements.canPlaceOn(below, attachment)) return false;

        //产生新的实例并添加
        Attachment instance = attachment.createInstance();
        this.addBlock(instance, wx, wy);
        chunk.setAttachment(instance, chunkPos.x, chunkPos.y);
        return true;
    }

    /**
     * 破坏附着物
     * @param position 世界坐标
     * @return 被移除的附着物，如果这个坐标上没有附着物就返回空
     * */
    public Attachment destroyAttachment (Vector2 position) {
        return this.destroyAttachment(position.x, position.y);
    }
    /**
     * 破坏附着物
     * @return 返回被破坏的附着物的实例
     * */
    public Attachment destroyAttachment (float wx, float wy) {
        Chunk chunk = this.getChunk(wx, wy);
        //区块未加载时无法破坏
        if (chunk == null) return null;
        Vector2 roundPos = Util.fastRound(wx, wy);
        GridPoint2 chunkPos = Chunk.worldToChunk(roundPos.x, roundPos.y);

        if (chunk.hasAttachment(chunkPos.x, chunkPos.y)) {
            //有附着物就破坏，并且返回被破坏的附着物实例
            Attachment attachmentInstance = chunk.getAttachment(chunkPos.x, chunkPos.y);
            //移除这个附着物的实例（每格独享的附着物都是登记过的：放置与读档都走addBlock/addChunk）
            //共享型附着物全世界只有一个原型、从不登记进blockInstances，不能走实例移除
            if (this.isInstanceAttachment(attachmentInstance)) this.removeBlockInstance(attachmentInstance);
            chunk.setAttachment(null, chunkPos.x, chunkPos.y);
            //调用被破坏方法
            attachmentInstance.beDestroyed(getWorld(), roundPos);
            //播放附着物的破坏音效（附着物与方块、墙体共用同一个音效入口）
            this.getWorld().getSystem(SoundSystem.class).playDestroySound(attachmentInstance, roundPos.x, roundPos.y);
            //破坏附着物粒子：生成残渣粒子
            this.getWorld().getSystem(ParticleSystem.class).blockBreakParticle(attachmentInstance, roundPos);
            return attachmentInstance;
        }

        return null;
    }



    /**
     * 计算需要被加载的区块
     */
    private void calculateNeedLoadedChunk() {
        // 计算玩家所在区块坐标编号
        ChunkPosition chunkPosition = this.getPlayerChunkPosition(this.player);
        int playerChunkX = chunkPosition.getX();
        int playerChunkY = chunkPosition.getY();
        Vector2 playerCenter = this.player.getCenterPos();

        // System.out.println("("+ player.x+ "," + player.y +")" + "("+ playerChunkX + "," + playerChunkY +")");
        // TODO 实现更好的循环
        Integer value = Fight.PLAYER_VISUAL_RANGE.getValue();
        for (int y = -value; y < value + 1; y++) {
            for (int x = -value; x < value + 1; x++) {
                int newChunkX = playerChunkX + x;
                int newChunkY = playerChunkY + y;
                float distance = Util.getDistance(
                    playerCenter.x, playerCenter.y,
                    newChunkX * Chunk.ChunkWidth + Chunk.ChunkWidth / 2f,
                    newChunkY * Chunk.ChunkHeight + Chunk.ChunkHeight / 2f
                );

                if (distance <= value * (Chunk.ChunkWidth + Chunk.ChunkHeight) / 2f) {
                    this.loadChunk(newChunkX, newChunkY);
                }
            }
        }
    }

    /**
     * 计算需要被卸载的区块
     */
    private void calculateNeedUnloadedChunk() {
        Integer value = Fight.PLAYER_VISUAL_RANGE.getValue();
        for (Chunk chunk : this.activeChunks) {
            float distance = Util.getDistance(this.player.getX(), this.player.getY(),
                chunk.getChunkPosition().getX() * Chunk.ChunkWidth + Chunk.ChunkWidth / 2f,
                chunk.getChunkPosition().getY() * Chunk.ChunkHeight + Chunk.ChunkHeight / 2f
            );

            if (distance > value * (Chunk.ChunkWidth + Chunk.ChunkHeight) / 2f) {
                this.unloadChunk(chunk);
            }
        }
    }

    /**
     * 加载区块
     */
    public void loadChunk(int chunkX, int chunkY) {
        ChunkPosition loadChunkPosition = new ChunkPosition(chunkX, chunkY);
        //检查是否加载过或者正在加载这个区块
        boolean chunkExist = this.chunkExist(loadChunkPosition);

        if (chunkExist) {
            // TODO 实现如果区块已存在的更多操作，比如加载保存的此区块的数据
            return;
        }

        // 生成任务并提交到线程池里加载区块
        ChunkLoadTask task = new ChunkLoadTask(this, loadChunkPosition);
        Future<Chunk> future = this.executor.submit(task);
        this.chunkLoadingTasks.put(loadChunkPosition, future);
    }

    /**
     * 检查区块是否加载已经完成
     */
    public boolean isChunkLoaded(ChunkPosition position) {
        Future<Chunk> future = this.chunkLoadingTasks.get(position);
        return future != null && future.isDone();
    }

    /**
     * 获取已加载的区块
     */
    public Chunk getLoadedChunk(ChunkPosition position) {
        Future<Chunk> future = this.chunkLoadingTasks.get(position);
        if (future != null && future.isDone()) {
            try {
                return future.get();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return null;
    }


    /**
     * 卸载区块
     */
    public void unloadChunk(Chunk chunk) {
        boolean removed = false;
        // 先在正在加载的任务里面找
        Future<Chunk> future = this.chunkLoadingTasks.remove(chunk.getChunkPosition());
        if (future != null && !future.isDone()) {
            future.cancel(true);    // 取消未完成的任务
            return;
        }

        // 后在加载延迟队列里查找
        for (Chunk loadChunk : this._loadChunks) {
            if (Objects.equals(chunk, loadChunk)) {
                this._loadChunks.remove(chunk);
                removed = true;
                // Log.print(TAG, "卸载编号为：(" + chunk.chunkX +","+ chunk.chunkY +")的区块");
                break;
            }
        }
        if (removed) {
            return;
        }
        // 执行到这就是要卸载的区块在活跃队列里，延迟卸载
        this._unloadChunks.add(chunk);

        //通知实体系统卸载区块上的实体
        EntitySystem es = getWorld().getSystem(EntitySystem.class);
        es.unloadEntities(this, chunk);

        // Log.print(TAG, "卸载编号为：(" + chunk.chunkX +","+ chunk.chunkY +")的区块");
    }

    /**
     * 检查区块是否已经卸载完成
     */
    public boolean isChunkUnloaded(ChunkPosition position) {
        Future<Chunk> future = this.chunkUnloadingTasks.get(position);
        return future != null && future.isDone();
    }

    /**
     * 获取已卸载的区块
     */
    public Chunk getUnloadedChunk(ChunkPosition position) {
        Future<Chunk> future = this.chunkUnloadingTasks.get(position);
        if (future != null && future.isDone()) {
            try {
                return future.get();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return null;
    }

    /**
     * 根据区块坐标来判断区块是否已经存在
     * */
    private boolean chunkExist(ChunkPosition position) {
        //在活跃区块里找
        for (Chunk chunk : this.activeChunks) {
            if (chunk.getChunkPosition().equals(position)) return true;
        }

        //在加载任务里面找
        ConcurrentHashMap.KeySetView<ChunkPosition, Future<Chunk>> chunkPositions = this.chunkLoadingTasks.keySet();
        for (ChunkPosition chunkPosition : chunkPositions) {
            if (chunkPosition.equals(position)) return true;
        }

        //后在加载延迟队列里查找
        for (Chunk loadChunk : this._loadChunks) {
            if (loadChunk.getChunkPosition().equals(position)) return true;
        }

        //在卸载任务里查找（卸载中的区块也算存在，避免加载与卸载并发读写同一文件）
        if (this.chunkUnloadingTasks.containsKey(position)) return true;

        //在卸载延迟队列里查找
        for (Chunk unloadChunk : this._unloadChunks) {
            if (unloadChunk.getChunkPosition().equals(position)) return true;
        }

        return false;
    }

    /**
     * 初始化线程池
     */
    private void initPool() {
        int coreSize = Runtime.getRuntime().availableProcessors();
        Log.print(TAG, "初始化区块加载线程池，核心线程数：" + coreSize);
        this.executor = Executors.newFixedThreadPool(48);
        this.chunkLoadingTasks = new ConcurrentHashMap<>();
        this.chunkUnloadingTasks = new ConcurrentHashMap<>();
    }

    /**
     * （主线程）加载区块
     */
    public Chunk initChunk(int chunkX, int chunkY) {
        ChunkLoadTask chunkLoadTask = new ChunkLoadTask(this, new ChunkPosition(chunkX, chunkY));
        return chunkLoadTask.call();
    }

    /**
     * 同步加载并激活一个区块（主线程）
     * <p>
     * 供出生点查找等需要在加载后立即用 {@link #getBlock} 校验方块的场景。
     */
    public Chunk loadChunkBlocking (ChunkPosition chunkPosition) {
        Chunk loaded = this.getChunk(chunkPosition);
        if (loaded != null) return loaded;

        //已经排队、等待主线程激活的区块不需要重新生成。
        for (Chunk queued : this._loadChunks) {
            if (queued.getChunkPosition().equals(chunkPosition)) {
                this.activateBlockingChunk(queued);
                return queued;
            }
        }

        //尚未完成的后台任务直接等待其结果，避免同一坐标生成两份区块。
        Future<Chunk> loading = this.chunkLoadingTasks.get(chunkPosition);
        if (loading != null) {
            try {
                Chunk chunk = loading.get();
                if (chunk == null) return null;
                this.chunkLoadingTasks.remove(chunkPosition, loading);
                this.addChunk(chunk);
                this.getManager().getSystem(EntitySystem.class).loadEntities(this, chunk);
                this.activateBlockingChunk(chunk);
                return chunk;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                Log.error(TAG, "同步加载区块被中断：" + chunkPosition);
                return null;
            } catch (ExecutionException | CancellationException exception) {
                Log.error(TAG, "同步加载区块失败：" + chunkPosition + "，" + exception.getMessage());
                return null;
            }
        }

        //卸载写盘在途时不能重新读取，否则可能读到尚未写完的存档。
        if (this.chunkUnloadingTasks.containsKey(chunkPosition)) return null;
        Chunk chunk = this.initChunk(chunkPosition.getX(), chunkPosition.getY());
        if (chunk == null) return null;
        this.addChunk(chunk);
        this.getManager().getSystem(EntitySystem.class).loadEntities(this, chunk);
        this.activateBlockingChunk(chunk);
        return chunk;
    }

    /** 将刚加载的区块立即并入活动区块，而不是等到下一帧 update。 */
    private void activateBlockingChunk (Chunk chunk) {
        for (int i = this._loadChunks.size() - 1; i >= 0; i--) {
            if (this._loadChunks.get(i) == chunk) this._loadChunks.remove(i);
        }
        if (!this.activeChunks.contains(chunk)) this.activeChunks.add(chunk);
    }

    /**
     * 获取方块
     * @param position 世界坐标
     */
    public Block getBlock (Vector2 position) {
        return this.getBlock(position.x, position.y);
    }
    /**
     * 获取世界坐标上对应的方块
     * @param wx 世界x坐标
     * @param wy 世界y坐标
     * @return 方块
     */
    public Block getBlock (float wx, float wy) {
        Vector2 round = Util.fastRound(wx, wy);
        ChunkPosition chunkPosition = this.getChunkPosition(round);

        Chunk chunk = this.getChunk(chunkPosition);
        if (chunk == null) {
            return Blocks.ARI;
        }

        Block block = chunk.seekBlock(round.x, round.y);
        return block;
    }

    /**
     * 获取墙体
     * @param position 世界坐标
     * @return 有墙体就返回对应的实例，没有就返回null
     * */
    public Wall<?> getWall (Vector2 position) {
        return this.getWall(position.x, position.y);
    }
    public Wall<?> getWall (float wx, float wy) {
        Vector2 round = Util.fastRound(wx, wy);
        Chunk chunk = this.getChunk(this.getChunkPosition(round));
        if (chunk == null) return null;

        return chunk.seekWall(round.x, round.y);
    }

    /**
     * 获取附着物
     * @param position 世界坐标
     * */
    public Attachment getAttachment (Vector2 position) {
        return this.getAttachment(position.x, position.y);
    }
    /**
     * 获取附着物
     * @param wx 世界x坐标
     * @param wy 世界y坐标
     * @return 附着物
     * */
    public Attachment getAttachment (float wx, float wy) {
        Vector2 round = Util.fastRound(wx, wy);
        Chunk chunk = this.getChunk(this.getChunkPosition(round));
        if (chunk == null) return null;

        return chunk.seekAttachment(round.x, round.y);
    }

    /**
     * 获取区块
     * @param position 世界坐标
     */
    public Chunk getChunk (Vector2 position) {
        return this.getChunk(position.x, position.y);
    }
    public Chunk getChunk (float wx, float wy) {
        return this.getChunk(this.getChunkPos(wx, wy));
    }
    public Chunk getChunk(int chunkX, int chunkY) {
        return this.getChunk(new ChunkPosition(chunkX, chunkY));
    }
    public Chunk getChunk(ChunkPosition chunkPosition) {
        for (Chunk chunk : this.activeChunks) {
            if (chunk.getChunkPosition().equals(chunkPosition)) {
                // 如果正在活跃的区块里有这个区块则返回对应的区块
                return chunk;
            }
        }
        // 该位置有加载/卸载任务在途，返回 null，避免：
        // 1. 主线程同步生成区块导致卡顿（碰撞检测等高频调用）
        // 2. 生成出与异步加载任务重复的"幽灵区块"
        // 区块会由异步加载流程（calculateNeedLoadedChunk）补充加载
        return null;
    }

    /**
     * 核心算法：
     * 获取玩家所在的区块编号
     */
    private ChunkPosition getPlayerChunkPosition(Player player) {
        //玩家所在区块按中心点取样（取样点约定见 Entity.getCenterPos()）
        Vector2 playerCenter = player.getCenterPos();
        return this.getChunkPos(playerCenter.x, playerCenter.y);
    }

    /**
     * 获取世界坐标所对应的区块编号
     * @param position 世界坐标
     * */
    public ChunkPosition getChunkPos (Vector2 position) {
        return this.getChunkPos(position.x, position.y);
    }
    /**
     * 获取世界坐标所对应的区块编号
     * @param wx
     * @param wy
     * @return
     */
    public ChunkPosition getChunkPos (float wx, float wy) {
        return this.getChunkPosition(Util.fastRound(wx, wy));
    }

    /**
     * 获取世界坐标所对应的区块编号
     * @param roundPosition 已经四舍五入过的世界坐标
     */
    public ChunkPosition getChunkPosition (Vector2 roundPosition) {
        ///这里就该这么写，最好别动
        Vector2 chunkPos = Util.fastFloor(roundPosition.x / Chunk.ChunkWidth, roundPosition.y / Chunk.ChunkHeight);
        return new ChunkPosition((int) chunkPos.x, (int) chunkPos.y);
    }

    /**
     * 对外开放的方法：获取玩家目前所在区块的编号（区块坐标）
     * @return
     */
    public ChunkPosition getPlayerChunkPosition() {
        return this.getPlayerChunkPosition(this.player);
    }

    /**
     * 检测所在坐标是否为区块的边缘区域
     * */
    public boolean isChunkEdge (ChunkPosition chunkPosition, float wx, float wy) {
        return !this.isChunkCenter(chunkPosition, wx, wy);
    }

    /**
     * 检测所在坐标是否为区块的中心区域
     * */
    public boolean isChunkCenter (ChunkPosition chunkPosition, float wx, float wy) {
        //区块编号换算成世界坐标（区块左下角），再取中心区域
        float chunkWorldX = chunkPosition.getX() * Chunk.ChunkWidth;
        float chunkWorldY = chunkPosition.getY() * Chunk.ChunkHeight;
        Rectangle chunkCenterZone = new Rectangle(
            chunkWorldX + 5f,
            chunkWorldY + 5f,
            6f, 6f);
        return chunkCenterZone.contains(wx, wy);
    }

    // 移动阈值
    private float moveValue = 1.2f;
    /**
     * 如果玩家一段时间内移动距离大于这个阈值就返回true，否则为false
     */
    private boolean playerMoved() {
        com.badlogic.gdx.math.Vector2 lastVector2 = this.playerLastPosition;
        float distance = Util.getDistance(this.player, lastVector2.x, lastVector2.y);
        return distance >= moveValue;
    }

    /**
     * 关闭线程池
     */
    private void shutdownChunkLoadPool() {
        this.executor.shutdown();
        try {
            if (!this.executor.awaitTermination(5, TimeUnit.SECONDS)) {
                this.executor.shutdownNow();
                Log.print(TAG, "区块任务线程池关闭");
            }
        } catch (InterruptedException e) {
            this.executor.shutdownNow();
            throw new RuntimeException(e);
        }
    }

    public WorldMapNoise getWorldNoise () {
        return this.worldNoise;
    }

    /* ==================== 群系相关（委托 BiomeSampler） ==================== */

    public BiomeSampler getBiomeSampler () {
        return this.biomeSampler;
    }

    /**
     * 获取海洋群系（OCEAN）
     */
    public Biome getOceanBiome () {
        return Biomes.OCEAN;
    }

    /**
     * 某世界坐标是否海洋：内部用该坐标所在区块的 3×3 平滑高度与海平面(179)比较
     */
    public boolean isOcean (float wx, float wy) {
        return this.biomeSampler.isOcean(wx, wy);
    }

    /**
     * 逐格地形高度 [0,256]（纯噪声，与海陆解耦）
     */
    public int sampleHeight (float wx, float wy) {
        return this.biomeSampler.sampleHeight(wx, wy);
    }

    /**
     * 区块级 3×3 平滑高度（该区块与其 8 邻区块中心高度平均），用于判定区块海陆归属
     */
    public int smoothedChunkHeight (int chunkX, int chunkY) {
        return this.biomeSampler.smoothedChunkHeight(chunkX, chunkY);
    }

    public double sampleTemp (float wx, float wy) {
        return this.biomeSampler.sampleTemp(wx, wy);
    }

    public double sampleHumidity (float wx, float wy) {
        return this.biomeSampler.sampleHumidity(wx, wy);
    }

    /**
     * 陆地群系查表（高度分段 + 温度 + 湿度）
     */
    public Biome lookupLandBiome (double temp, double humid, int chunkHeight) {
        return this.biomeSampler.lookupLandBiome(temp, humid, chunkHeight);
    }

    public boolean isRiverCell (float wx, float wy) {
        return this.biomeSampler.isRiverCell(wx, wy);
    }

    public boolean isLakeCell (float wx, float wy) {
        return this.biomeSampler.isLakeCell(wx, wy);
    }

    /**
     * 湿地水塘判定（湿地专属，比普通湖泊更密）
     */
    public boolean isWetlandPondCell (float wx, float wy) {
        return this.biomeSampler.isWetlandPondCell(wx, wy);
    }

    /**
     * 连续湿地强度 [0,1]（基于该坐标所在区块的平滑高度 + 湿度），用于控制湿地水塘密度渐变
     */
    public double wetlandStrength (float wx, float wy) {
        ChunkPosition cp = this.getChunkPosition(new Vector2(wx, wy));
        int smoothed = this.smoothedChunkHeight(cp.getX(), cp.getY());
        double humid = this.sampleHumidity(wx, wy);
        return this.biomeSampler.wetlandStrength(smoothed, humid);
    }

    /**
     * 获取某世界坐标的群系（供刷怪/渲染/信息面板等使用）
     * <p>
     * 优先取该坐标所在已加载区块的群系实例（与存档一致）。
     * 区块未加载或无群系时，按该区块中心的高度/温度/湿度重新判定兜底（与生成一致）。
     */
    public Biome getBiomeAt (float wx, float wy) {
        Chunk chunk = this.getChunk(wx, wy);
        if (chunk != null && chunk.getBiome() != null) return chunk.getBiome();

        //取该坐标所在区块，用其 3×3 平滑高度判定海陆，再查陆地群系（与区块生成一致）
        ChunkPosition cp = this.getChunkPosition(new Vector2(wx, wy));
        float centerX = cp.getX() * Chunk.ChunkWidth + Chunk.ChunkWidth / 2f;
        float centerY = cp.getY() * Chunk.ChunkHeight + Chunk.ChunkHeight / 2f;
        int smoothed = this.smoothedChunkHeight(cp.getX(), cp.getY());

        if (smoothed < Chunk.SEA_LEVEL) return this.getOceanBiome();
        double temp  = this.sampleTemp(centerX, centerY);
        double humid = this.sampleHumidity(centerX, centerY);
        return this.lookupLandBiome(temp, humid, smoothed);
    }

    /**
     * 采样某世界坐标的地形高度 [0, 256]（纯噪声，与区块生成的逐格高度一致）
     */
    public int landHeight (float wx, float wy) {
        return this.biomeSampler.sampleHeight(wx, wy);
    }

    /**
     * 获取区块加载器实例
     * */
    public synchronized ChunkGenerator getChunkGenerator() {
        return new MainWorldChunkGenerator(this);
    }

    public ConcurrentHashMap<String, Block> getBlockInstancesMap () {
        return this.blockInstances;
    }

    /**
     * 获取当前活跃的区块（区块渲染系统用）
     * */
    public ArrayList<Chunk> getActiveChunks () {
        return this.activeChunks;
    }

    public ConcurrentHashMap<BlockWithEntity, BlockEntity> getBlockEntities () {
        return this.blockEntities;
    }

    /**
     * 获取方块键（或者叫做方块实例键）
     * <p>
     * 对于一个方块对应一个实例的方块来说，方快类型不同，键的类型就不同。普通方块全世界一个共享的实例，就直接用方快id当键
     * <p>
     * 附着物分两种：每格独享的（植物等，与带方块实体的方块一样用 id@hashCode 当键）与全世界共享的（火把等，与普通方块一样用id当键）
     * <p>
     * TODO 多种类型的方快的方快键的判断
     * */
    private String getBlockKey (Block block) {
        if (block instanceof BlockWithEntity blockWithEntity) {
            return blockWithEntity.getID() + "@" + blockWithEntity.hashCode();
        }
        //每格独享的附着物必须先于共享型判断，否则它会与共享型的附着物混用同一个键
        if (block instanceof Attachment attachment && this.isInstanceAttachment(attachment)) {
            return attachment.getID() + "@" + attachment.hashCode();
        }
        return block.getID();
    }

    /**
     * 这个附着物是不是每格独享实例
     * <p>
     * {@link Attachment#createInstance()} 产生新实例的（植物等）就是每格独享，返回自身的（火把等）就是全世界共享
     * */
    private boolean isInstanceAttachment (Attachment attachment) {
        return attachment.createInstance() != attachment;
    }
}
