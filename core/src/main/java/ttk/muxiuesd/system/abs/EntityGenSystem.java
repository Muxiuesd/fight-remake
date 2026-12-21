package ttk.muxiuesd.system.abs;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import game.muxiuesd.bedrockcore.util.Log;
import ttk.muxiuesd.id.Identifier;
import ttk.muxiuesd.interfaces.Tickable;
import ttk.muxiuesd.interfaces.world.entity.LivingEntityGenFactory;
import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.system.EntitySystem;
import ttk.muxiuesd.system.PlayerSystem;
import ttk.muxiuesd.system.TimeSystem;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.chunk.Chunk;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.entity.abs.Entity;
import ttk.muxiuesd.world.entity.abs.LivingEntity;
import ttk.muxiuesd.world.hitbox.RectHitbox;
import ttk.muxiuesd.world.wall.Wall;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 生成实体的系统
 * <p>
 * 统一负责：时段判定与计时、按工厂分别计时的到点触发、
 * 以玩家为中心的环带取点、通用碰撞检测与就近落位、批次添加与数量上限
 */
public abstract class EntityGenSystem<T extends LivingEntityGenFactory<?>> extends WorldSystem implements Tickable {
    /** 落位搜索步长（格） */
    public static final float PLACE_SEARCH_STEP = 0.5f;
    /** 落位搜索最大半径（格） */
    public static final float PLACE_SEARCH_RADIUS = 3f;
    /** 以原候选点为圆心的搜索偏移，按距离由近到远排序，同距离保持固定顺序 */
    private static final Vector2[] PLACE_SEARCH_OFFSETS = buildPlaceSearchOffsets();

    private TimeSystem timeSystem;
    private PlayerSystem playerSystem;
    private EntitySystem entitySystem;
    private ChunkSystem chunkSystem;

    private final ConcurrentHashMap<String, T> genFactories;    //所有的生成工厂
    private final ConcurrentHashMap<String, Float> genTimers = new ConcurrentHashMap<>();    //每个工厂已累计的时长（现实秒）
    private boolean activePhase;    //当前是否处于本系统的生成时段

    private float minGenRange;    //小于这个范围不生怪
    private float maxGenRange;    //大于这个范围不生怪

    public EntityGenSystem (World world, ConcurrentHashMap<String, T> genFactories,
                            float minGenRange, float maxGenRange) {
        super(world);
        this.genFactories = genFactories;
        this.minGenRange = minGenRange;
        this.maxGenRange = maxGenRange;
    }

    @Override
    public void initialize () {
        this.timeSystem = getManager().getSystem(TimeSystem.class);
        this.playerSystem = getManager().getSystem(PlayerSystem.class);
        this.entitySystem = getManager().getSystem(EntitySystem.class);
        this.chunkSystem = getManager().getSystem(ChunkSystem.class);
        this.registerFactories();
        getTimeSystem().add(this);
    }

    /** 子类注册自己的工厂 */
    protected abstract void registerFactories ();

    /** 当前是否处于本系统的生成时段（夜间/白天） */
    protected abstract boolean isSpawnPhase (TimeSystem timeSystem);

    /** 统计玩家附近该类别本系统的实体数量 */
    protected abstract int countNearbyEntities (Player player);

    /** 单次生成数量上限 */
    protected abstract int getMaxCount ();

    @Override
    public void tick (World world, float delta) {
        if (!isSpawnPhase(getTimeSystem())) {
            if (this.activePhase) {
                this.resetGenTimers();
                this.activePhase = false;
            }
            return;
        }

        //进入对应时段的第一个 tick：所有工厂从 0 开始计时
        if (!this.activePhase) {
            this.resetGenTimers();
            this.activePhase = true;
        }

        Player player = getPlayerSystem().getPlayer();
        for (Map.Entry<String, T> entry : this.genFactories.entrySet()) {
            String id = entry.getKey();
            T factory = entry.getValue();
            float interval = factory.getGenInterval();
            float elapsed = this.genTimers.getOrDefault(id, 0f) + delta;
            if (elapsed >= interval) {
                elapsed = 0f;
                if (player != null) {
                    this.tryGenerate(factory, player);
                }
            }
            this.genTimers.put(id, elapsed);
        }
    }

    private void resetGenTimers () {
        this.genTimers.replaceAll((id, elapsed) -> 0f);
    }

    /**
     * 某个工厂到点后尝试生成一次
     */
    protected void tryGenerate (T factory, Player player) {
        int entityCount = this.countNearbyEntities(player);
        if (entityCount >= this.getMaxCount()) return;

        //以玩家中心为圆心的环带内随机取基准点
        Vector2 playerCenter = player.getCenterPos();
        float randomRange = MathUtils.random(this.getMinGenRange(), this.getMaxGenRange());
        double randomRadian = Util.randomRadian();
        float genX = (float) (playerCenter.x + randomRange * Math.cos(randomRadian));
        float genY = (float) (playerCenter.y + randomRange * Math.sin(randomRadian));

        LivingEntity<?>[] entities = factory.create(this.getWorld(), genX, genY);
        if (entities == null) return;

        int remaining = this.getMaxCount() - entityCount;
        Array<Rectangle> batchBoxes = new Array<>();
        Array<LivingEntity<?>> placed = new Array<>();
        for (LivingEntity<?> entity : entities) {
            if (remaining <= 0) break;
            if (entity == null) continue;

            if (!(entity.getBodyHitbox() instanceof RectHitbox body)) continue;
            Vector2 candidate = entity.getCenterPos();
            Vector2 placePos = this.findPlacement(factory, body, candidate.x, candidate.y, batchBoxes);
            if (placePos == null) continue;

            entity.setPosition(placePos.x, placePos.y);
            batchBoxes.add(bodyRectAt(body, placePos.x, placePos.y));
            placed.add(entity);
            remaining--;
        }

        EntitySystem es = this.getEntitySystem();
        for (LivingEntity<?> entity : placed) {
            es.add(entity);
        }
    }

    /**
     * 为单个实体找落位：原候选点合法就原地落位，否则在候选点周围 3 格内按 0.5 格步长由近到远搜索
     */
    private Vector2 findPlacement (T factory, RectHitbox body, float candidateX, float candidateY,
                                   Array<Rectangle> batchBoxes) {
        if (this.canPlaceAt(factory, body, candidateX, candidateY, batchBoxes)) {
            return new Vector2(candidateX, candidateY);
        }
        for (Vector2 offset : PLACE_SEARCH_OFFSETS) {
            float x = candidateX + offset.x;
            float y = candidateY + offset.y;
            if (this.canPlaceAt(factory, body, x, y, batchBoxes)) {
                return new Vector2(x, y);
            }
        }
        return null;
    }

    private boolean canPlaceAt (T factory, RectHitbox body, float centerX, float centerY,
                                Array<Rectangle> batchBoxes) {
        if (!factory.isValidGenPos(this.getWorld(), centerX, centerY)) return false;

        Rectangle rect = bodyRectAt(body, centerX, centerY);
        if (!this.isAreaFreeOfWalls(rect)) return false;

        EntitySystem es = this.getEntitySystem();
        if (this.overlapsAny(es.getEntities(), rect)) return false;
        if (this.overlapsAny(es.getPendingAddEntities(), rect)) return false;
        for (Rectangle placed : batchBoxes) {
            if (rect.overlaps(placed)) return false;
        }
        return true;
    }

    /**
     * 身体碰撞箱覆盖到的每个网格都必须已加载，且不与其中的墙体碰撞箱重叠
     */
    private boolean isAreaFreeOfWalls (Rectangle rect) {
        ChunkSystem cs = this.getChunkSystem();
        int minCellX = MathUtils.floor(rect.x);
        int minCellY = MathUtils.floor(rect.y);
        int maxCellX = MathUtils.floor(rect.x + rect.width);
        int maxCellY = MathUtils.floor(rect.y + rect.height);
        for (int cellX = minCellX; cellX <= maxCellX; cellX++) {
            for (int cellY = minCellY; cellY <= maxCellY; cellY++) {
                float wx = cellX;
                float wy = cellY;
                Chunk chunk = cs.getChunk(wx, wy);
                if (chunk == null) return false;
                Wall<?> wall = cs.getWall(wx, wy);
                if (wall != null && wall.getHitboxRectangle() != null
                    && rect.overlaps(wall.getHitboxRectangle())) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean overlapsAny (Array<Entity<?>> entities, Rectangle rect) {
        for (Entity<?> entity : entities) {
            if (entity.getBodyHitbox() instanceof RectHitbox other
                && rect.overlaps(other.getRectangle())) {
                return true;
            }
        }
        return false;
    }

    private static Rectangle bodyRectAt (RectHitbox body, float centerX, float centerY) {
        return new Rectangle(
            centerX + body.getStartX(),
            centerY + body.getStartY(),
            Math.abs(body.getEndX() - body.getStartX()),
            Math.abs(body.getEndY() - body.getStartY())
        );
    }

    private static Vector2[] buildPlaceSearchOffsets () {
        int steps = Math.round(PLACE_SEARCH_RADIUS / PLACE_SEARCH_STEP);
        Array<Vector2> offsets = new Array<>();
        for (int x = -steps; x <= steps; x++) {
            for (int y = -steps; y <= steps; y++) {
                if (x == 0 && y == 0) continue;
                float dx = x * PLACE_SEARCH_STEP;
                float dy = y * PLACE_SEARCH_STEP;
                if (dx * dx + dy * dy > PLACE_SEARCH_RADIUS * PLACE_SEARCH_RADIUS) continue;
                offsets.add(new Vector2(dx, dy));
            }
        }
        offsets.sort((a, b) -> Float.compare(a.len2(), b.len2()));
        return offsets.toArray(Vector2.class);
    }

    /**
     * 添加一种生成规则
     */
    public void addGenFactory (String id, T factory) {
        if (!Identifier.check(id)) {
            throw new IllegalArgumentException("输入的id：" + id + " 不合法！！！");
        }
        if (!(factory.getGenInterval() > 0f)) {
            throw new IllegalArgumentException("生成工厂的生成间隔必须大于0：" + id);
        }
        this.genFactories.put(id, factory);
        this.genTimers.put(id, 0f);
    }

    /**
     * 移除一种生成规则
     */
    public T removeGenFactory (String id) {
        if (this.genFactories.containsKey(id)) {
            this.genTimers.remove(id);
            return this.genFactories.remove(id);
        }
        Log.error(TAG(), "输入的工厂id：" + id + " 不存在！");
        return null;
    }

    public ConcurrentHashMap<String, T> getGenFactories () {
        return this.genFactories;
    }

    public TimeSystem getTimeSystem () {
        return this.timeSystem;
    }

    public void setTimeSystem (TimeSystem timeSystem) {
        this.timeSystem = timeSystem;
    }

    public ChunkSystem getChunkSystem () {
        return this.chunkSystem;
    }

    public void setChunkSystem (ChunkSystem chunkSystem) {
        this.chunkSystem = chunkSystem;
    }

    public EntitySystem getEntitySystem () {
        return this.entitySystem;
    }

    public void setEntitySystem (EntitySystem entitySystem) {
        this.entitySystem = entitySystem;
    }

    public PlayerSystem getPlayerSystem () {
        return this.playerSystem;
    }

    public void setPlayerSystem (PlayerSystem playerSystem) {
        this.playerSystem = playerSystem;
    }

    public float getMinGenRange () {
        return this.minGenRange;
    }

    public void setMinGenRange (float minGenRange) {
        this.minGenRange = minGenRange;
    }

    public float getMaxGenRange () {
        return this.maxGenRange;
    }

    public void setMaxGenRange (float maxGenRange) {
        this.maxGenRange = maxGenRange;
    }
}
