package ttk.muxiuesd.system;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import ttk.muxiuesd.interfaces.Tickable;
import ttk.muxiuesd.system.abs.WorldSystem;
import ttk.muxiuesd.util.ChunkPosition;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.chunk.Chunk;
import ttk.muxiuesd.world.entity.abs.Entity;
import ttk.muxiuesd.world.entity.abs.LivingEntity;
import ttk.muxiuesd.world.hitbox.Hitbox;
import ttk.muxiuesd.world.hitbox.RectHitbox;
import ttk.muxiuesd.world.wall.Wall;

/**
 * 地面的实体的碰撞系统
 * <p>
 * 处理所有地面实体与墙体的碰撞
 * */
public class GroundEntityCollisionSystem extends WorldSystem implements Tickable {
    public final String TAG = this.getClass().getName();

    // 精度控制
    private static final float EPS = 0.0001f;
    // 最大碰撞修正次数
    private static final int MAX_FIXES = 5;
    // 连续碰撞检测的最大步长（越小越精确但性能消耗略高）
    private static final float MAX_STEP = 0.5f;

    /// 实体间软碰撞参数
    //两个轴的重叠量都小于该值时不施加推开力（允许轻微贴脸重叠，如近战贴身）
    private static final float MIN_PUSH_OVERLAP = 0.1f;
    //推开加速度系数：重叠每多 1 格，推开加速度增加该值（格/秒²）
    //0.1 格重叠时推力 8，0.25 格达到上限
    private static final float PUSH_ACCELERATION = 80f;
    //推开加速度上限（格/秒²），低于玩家(60)/敌人(30)/鸡(20)的移动加速度，保证实体能顶着推挤靠近
    private static final float MAX_PUSH_ACCELERATION = 20f;

    private final EntitySystem es;
    private final ChunkSystem cs;
    /// 实体间推挤的参与者复用数组（避免每帧分配）
    private final Array<Entity<?>> pushParticipants = new Array<>();

    public GroundEntityCollisionSystem(World world) {
        super(world);
        this.es = getWorld().getSystem(EntitySystem.class);
        this.cs = getWorld().getSystem(ChunkSystem.class);
    }

    @Override
    public void initialize () {
        //推挤加速度写入逻辑帧：本系统在 MainWorld 中注册晚于 EntitySystem，tick 也在其结算之后，
        //推开加速度在下一 tick 结算时生效
        getWorld().getSystem(TimeSystem.class).add(this);
    }

    @Override
    public void tick (World world, float delta) {
        // 实体间软碰撞：重叠时向最小分离轴方向写入推开加速度
        this.applyPushForces();

        // 统一墙体碰撞与位移：所有活跃且持有碰撞箱的实体都进入流程，不按实体类型分类
        for (Entity<?> entity : es.getUpdatableEntity()) {
            if (!entity.hasHitbox()) continue;
            this.checkEntityWithWallCollisions(entity, delta);
        }

        // 走路音效按碰撞修正后的实际位移累计：本系统 tick 晚于 EntitySystem，
        // prev 位置已在 EntitySystem.tick 开头同步，此时位置差即本 tick 的真实移动
        for (Entity<?> entity : es.getUpdatableEntity()) {
            if (entity instanceof LivingEntity<?> livingEntity) {
                livingEntity.updateWalkSound(delta);
            }
        }
    }

    /**
     * 实体间软碰撞：hitbox 允许重叠，但重叠时会产生加速度沿最小分离轴方向推开双方
     * <p>
     * 参与推挤的实体：活跃、持有碰撞箱且允许被推挤的实体（物品/子弹/鱼钩不参与推挤）。
     * 推开加速度累加进实体唯一的加速度字段，大小与重叠量成正比，上限为
     * {@link #MAX_PUSH_ACCELERATION}；在 EntitySystem 结算之后写入，所以下一 tick 结算时生效
     */
    private void applyPushForces () {
        Array<Entity<?>> participants = this.pushParticipants;
        participants.clear();
        for (Entity<?> entity : es.getUpdatableEntity()) {
            if (entity.hasHitbox() && entity.canBePushed()) {
                participants.add(entity);
            }
        }

        for (int i = 0; i < participants.size; i++) {
            Entity<?> a = participants.get(i);
            for (int j = i + 1; j < participants.size; j++) {
                Entity<?> b = participants.get(j);
                this.applyPushBetween(a, b);
            }
        }
    }

    /**
     * 对两个实体的实际碰撞箱做重叠检测，重叠时沿最小分离轴施加推开加速度
     * */
    private void applyPushBetween (Entity<?> a, Entity<?> b) {
        for (Hitbox boxA : a.getHitboxHolder().getBoxes().values()) {
            if (!(boxA instanceof RectHitbox rectA)) continue;
            Rectangle rectABox = rectA.getRectangle();
            for (Hitbox boxB : b.getHitboxHolder().getBoxes().values()) {
                if (!(boxB instanceof RectHitbox rectB)) continue;
                Rectangle rectBBox = rectB.getRectangle();
                if (!rectABox.overlaps(rectBBox)) continue;

                //按碰撞箱中心计算重叠量
                float centerAX = rectABox.x + rectABox.width / 2f;
                float centerAY = rectABox.y + rectABox.height / 2f;
                float centerBX = rectBBox.x + rectBBox.width / 2f;
                float centerBY = rectBBox.y + rectBBox.height / 2f;
                float dx = centerAX - centerBX;
                float dy = centerAY - centerBY;
                float halfSumX = (rectABox.width + rectBBox.width) / 2f;
                float halfSumY = (rectABox.height + rectBBox.height) / 2f;
                float overlapX = halfSumX - Math.abs(dx);
                float overlapY = halfSumY - Math.abs(dy);
                //轻微贴脸重叠不推（两轴重叠量都很小时允许贴身）
                if (overlapX < MIN_PUSH_OVERLAP && overlapY < MIN_PUSH_OVERLAP) {
                    return;
                }

                if (overlapX < overlapY) {
                    //沿 X 轴推开，加速度与重叠量成正比且封顶
                    float push = Math.min(overlapX * PUSH_ACCELERATION, MAX_PUSH_ACCELERATION);
                    float sign = dx > 0 ? 1f : -1f;
                    a.addAcceleration(sign * push, 0);
                    b.addAcceleration(-sign * push, 0);
                } else {
                    //沿 Y 轴推开
                    float push = Math.min(overlapY * PUSH_ACCELERATION, MAX_PUSH_ACCELERATION);
                    float sign = dy > 0 ? 1f : -1f;
                    a.addAcceleration(0, sign * push);
                    b.addAcceleration(0, -sign * push);
                }
                //一对实体只按第一对发生重叠的碰撞箱施加一次推力
                return;
            }
        }
    }

    /**
     * 核心算法：对某个实体的碰撞箱与墙体做连续碰撞检测 (CCD)
     * */
    public void checkEntityWithWallCollisions (Entity<?> entity, float delta) {
        //失活实体不参与碰撞与位移，保持冻结
        if (es.getIncationEntity().contains(entity, true)) return;
        //holder 为空不参与任何碰撞检测
        if (!entity.hasHitbox()) return;

        Vector2 vel = entity.getVelocity();

        // 计算总移动距离
        float totalMoveX = vel.x * delta;
        float totalMoveY = vel.y * delta;

        // 计算需要分解的步数（解决高速移动隧穿问题）；零速度也至少走一步做重叠修正
        float totalDistance = (float) Math.sqrt(totalMoveX * totalMoveX + totalMoveY * totalMoveY);
        int steps = (int) Math.ceil(totalDistance / MAX_STEP);
        if (steps == 0) steps = 1;

        // 每步的移动量
        float stepX = totalMoveX / steps;
        float stepY = totalMoveY / steps;

        // 分步移动并检测碰撞
        for (int i = 0; i < steps; i++) {
            // X/Y 轴一起分步移动，再统一做最小侵入轴修正
            if (Math.abs(stepX) > EPS) {
                entity.setX(entity.getX() + stepX);
            }
            if (Math.abs(stepY) > EPS) {
                entity.setY(entity.getY() + stepY);
            }

            // 返回被分离的轴（位标记：1=X，2=Y）
            int separatedAxis = this.fixCollisions(entity);
            //撞墙的轴同时清掉速度和加速度：墙面抵消法向速度与法向加速度，
            //避免结算后才写入的加速度（如推挤）残留在被阻挡的轴上，下一 tick 又变成朝墙的速度
            if ((separatedAxis & 1) != 0) {
                stepX = 0;
                entity.setVelX(0);
                entity.setAccelerationX(0);
            }
            if ((separatedAxis & 2) != 0) {
                stepY = 0;
                entity.setVelY(0);
                entity.setAccelerationY(0);
            }

            //撞墙响应：类型只决定响应，检测流程统一
            if (separatedAxis != 0) {
                if (!entity.onWallCollision()) {
                    break;
                }
            }

            // 如果X和Y轴都发生碰撞，提前退出循环
            if (Math.abs(stepX) < EPS && Math.abs(stepY) < EPS) {
                break;
            }
        }
    }

    /**
     * 修正碰撞并返回被分离的轴（位标记：1=X，2=Y，0=无）
     * <p>
     * 对每个重叠墙取最小侵入轴分离（分离方向由侵入来源决定，把碰撞箱推出墙）：
     * 贴墙（侧向轻微侵入）时沿侧向分离，沿墙方向的移动不受影响；
     * 之前按"移动轴"计算重叠量，会把贴墙时"相邻包含"误判为移动轴侵入，
     * 导致玩家贴墙沿墙移动时每帧被垂直拉走（"贴墙滑行"）
     */
    private int fixCollisions (Entity<?> entity) {
        int fixes = 0;
        int separatedAxis = 0;

        while (fixes < MAX_FIXES) {
            boolean fixed = false;
            for (Hitbox box : entity.getHitboxHolder().getBoxes().values()) {
                if (!(box instanceof RectHitbox rect)) continue;
                Rectangle hitbox = rect.getRectangle();
                Array<Wall<?>> collidingWalls = this.getCollidingWalls(hitbox);
                for (Wall<?> wall : collidingWalls) {
                    Rectangle wallBox = wall.getHitboxRectangle();
                    if (!hitbox.overlaps(wallBox)) continue;

                    //两轴侵入量（碰撞箱进入墙的量）
                    float overlapX = Math.min(
                        hitbox.x + hitbox.width - wallBox.x,
                        wallBox.x + wallBox.width - hitbox.x
                    );
                    float overlapY = Math.min(
                        hitbox.y + hitbox.height - wallBox.y,
                        wallBox.y + wallBox.height - hitbox.y
                    );
                    if (overlapX <= EPS && overlapY <= EPS) continue;

                    if (overlapX < overlapY) {
                        //沿 X 轴分离：侵入来自右边缘（rect 在墙左侧）则向左推，反之向右推
                        boolean enterFromLeft = (hitbox.x + hitbox.width - wallBox.x)
                            <= (wallBox.x + wallBox.width - hitbox.x);
                        float dx = enterFromLeft ? -overlapX - EPS : overlapX + EPS;
                        entity.setX(entity.getX() + dx);
                        separatedAxis |= 1;
                    } else {
                        //沿 Y 轴分离：侵入来自顶边缘（rect 在墙下方）则向下推，反之向上推
                        boolean enterFromBottom = (hitbox.y + hitbox.height - wallBox.y)
                            <= (wallBox.y + wallBox.height - hitbox.y);
                        float dy = enterFromBottom ? -overlapY - EPS : overlapY + EPS;
                        entity.setY(entity.getY() + dy);
                        separatedAxis |= 2;
                    }
                    fixed = true;
                    //位置已修正，重新取当前实体的全部碰撞箱再检测
                    break;
                }
                if (fixed) break;
            }
            if (!fixed) break;
            fixes++;
        }

        return separatedAxis;
    }

    /**
     * 优化墙体检测范围，只检测碰撞箱所在的区块
     */
    private Array<Wall<?>> getCollidingWalls (Rectangle hitbox) {
        Array<Wall<?>> result = new Array<>();

        int[] xChecks = {
            (int) Math.floor(hitbox.x),
            (int) Math.floor(hitbox.x + hitbox.width)
        };
        int[] yChecks = {
            (int) Math.floor(hitbox.y),
            (int) Math.floor(hitbox.y + hitbox.height)
        };

        Array<ChunkPosition> positions = new Array<>();
        for (int x : xChecks) {
            for (int y : yChecks) {
                ChunkPosition pos = cs.getChunkPos(x, y);
                if (!positions.contains(pos, false)) {
                    positions.add(pos);
                }
            }
        }

        for (ChunkPosition pos : positions) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    Chunk chunk = cs.getChunk(pos.getX() + dx, pos.getY() + dy);
                    if (chunk == null) continue;

                    chunk.traversal((x, y) -> {
                        Wall<?> wall = chunk.getWall(x, y);
                        if (wall != null && wall.getHitboxRectangle() != null &&
                            hitbox.overlaps(wall.getHitboxRectangle())) {
                            result.add(wall);
                        }
                    });
                }
            }
        }

        return result;
    }
}
