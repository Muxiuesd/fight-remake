package ttk.muxiuesd.world.entity.abs;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import game.muxiuesd.bedrockcore.util.TaskTimer;
import ttk.muxiuesd.registry.Pools;
import ttk.muxiuesd.system.PathfindingSystem;
import ttk.muxiuesd.util.Direction;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.EntityType;
import ttk.muxiuesd.world.entity.pathfinding.PathWay;

/**
 * 有寻路能力的活物实体
 * <p>
 * 敌人实体、生物实体等需要用到寻路逻辑的实体都继承此类。
 * 寻路基于流场（Flow Field）：大量实体共享一个以玩家为目标的流场，
 * 每帧 O(1) 查询移动方向，性能远高于逐实体 A*。
 * <p>
 * 寻路实体有不同的本能行为：
 * <ul>
 *   <li>本能靠近目标：{@link #chaseTarget}（如史莱姆追玩家，受击不会逃跑）</li>
 *   <li>本能与目标保持距离：{@link #keepDistance}（如远程攻击实体、部分生物）</li>
 *   <li>被动型实体：受击后远离攻击者（需调用 {@link #setFleeWhenHurt} 开启）</li>
 * </ul>
 */
public abstract class PathFindingEntity<T extends PathFindingEntity<T>> extends LivingEntity<T> {
    /// 受击后本能逃跑的持续时间（秒）
    public static final float FLEE_DURATION = 1f;
    /// 卡住判定：多久没有实际位移视为卡住（秒）
    public static final float STUCK_TIME_THRESHOLD = 0.5f;
    /// 脱困持续时间（秒）
    public static final float UNSTUCK_DURATION = 0.3f;
    /// 脱困时方向偏移的角度（度），交替 ± 该角度试探
    public static final float UNSTUCK_ANGLE = 45f;
    /// 位移采样间隔（秒）
    public static final float MOVE_SAMPLE_SPAN = 0.1f;
    /// 采样窗口内位移小于该值视为"没有移动"（世界单位）
    public static final float MOVE_EPSILON = 0.05f;

    private Entity<?> fleeTarget;       //受击后要远离的目标（攻击者）
    private final TaskTimer fleeTimer;  //逃跑计时器
    private boolean fleeWhenHurt;       //是否开启"受击逃跑"本能（默认关闭，被动型实体需要时显式开启）

    /// 卡住检测
    private final Vector2 lastSamplePos = new Vector2();   //上次位移采样的位置
    private float sampleTimer;          //位移采样计时
    private float stuckTime;            //累计卡住时间
    private float unstuckTimer;         //脱困进行时间
    private boolean unstucking;         //是否正在脱困

    /// A* 路径跟随（navigateTo 用）
    private PathWay currentPathWay;  //当前路径（null = 无）
    private float pathTargetX, pathTargetY;   //路径的目标坐标（判断路径是否过期）
    private int pathIndex;                    //当前推进到的路径点索引
    private long pathWallVersion = -1;        //路径计算时的墙体版本号（墙体变更后路径失效）
    private float pathRetryTimer;             //寻路失败后的重试冷却计时（避免每帧浪费 A* 预算）

    public PathFindingEntity (World world, EntityType<?> entityType) {
        super(world, entityType);
        this.fleeTimer = Pools.TASK_TIMER.obtain()
            .setMaxSpan(FLEE_DURATION)
            .setCurSpan(FLEE_DURATION);
    }
    public PathFindingEntity (World world, EntityType<?> entityType, float maxHealth, float curHealth) {
        super(world, entityType, maxHealth, curHealth);
        this.fleeTimer = Pools.TASK_TIMER.obtain()
            .setMaxSpan(FLEE_DURATION)
            .setCurSpan(FLEE_DURATION);
    }
    public PathFindingEntity (World world, EntityType<?> entityType, float maxHealth, float curHealth, int backpackSize) {
        super(world, entityType, maxHealth, curHealth, backpackSize);
        this.fleeTimer = Pools.TASK_TIMER.obtain()
            .setMaxSpan(FLEE_DURATION)
            .setCurSpan(FLEE_DURATION);
    }

    @Override
    public void update (float delta) {
        super.update(delta);

        //击退中不接管速度：逃跑（fleeFrom）与脱困（updateStuck）都会直接 setVelocity，
        //会盖掉刚写进去的击退速度，并且白白冻结状态机
        if (this.isKnockback()) return;

        //受击逃跑本能：逃跑期间持续远离攻击者
        if (this.fleeTarget != null) {
            this.fleeTimer.update(delta);
            if (this.fleeTimer.isReady()) {
                //逃跑结束
                this.fleeTarget = null;
            } else {
                this.fleeFrom(this.fleeTarget);
            }
        }

        //卡住检测与脱困：速度非零但长时间没有实际位移（撞墙/被挤/偏离路径）时试探偏移方向
        this.updateStuck(delta);
    }

    /**
     * 卡住检测与脱困
     * <p>
     * 周期性采样实体位置，若速度非零但位移几乎为零且持续超过阈值，则判定卡住；
     * 卡住期间沿流场方向偏移 ±{@link #UNSTUCK_ANGLE} 试探移动，直到恢复位移。
     */
    private void updateStuck (float delta) {
        //只有正在移动的实体才需要检测卡住
        if (this.getCurSpeed() <= 0.01f) {
            this.stuckTime = 0;
            this.unstuckTimer = 0;
            this.unstucking = false;
            return;
        }

        Vector2 pos = this.getPosition();
        this.sampleTimer += delta;
        if (this.sampleTimer >= MOVE_SAMPLE_SPAN) {
            this.sampleTimer = 0;
            float moved = Vector2.dst(pos.x, pos.y, this.lastSamplePos.x, this.lastSamplePos.y);
            if (moved < MOVE_EPSILON) {
                this.stuckTime += MOVE_SAMPLE_SPAN;
            } else {
                this.stuckTime = 0;
                this.unstuckTimer = 0;
                this.unstucking = false;
            }
            this.lastSamplePos.set(pos);
        }

        //卡住：丢掉当前路径（下次 navigateTo 会重新算一条，可能绕开挡路的墙），开始脱困
        if (!this.unstucking && this.stuckTime >= STUCK_TIME_THRESHOLD) {
            this.stopNavigation();
            this.unstucking = true;
        }

        if (this.unstucking) {
            this.unstuckTimer += delta;
            //脱困结束：重置卡住计时，重新采样（若仍卡住会再次触发脱困）
            if (this.unstuckTimer >= UNSTUCK_DURATION) {
                this.unstuckTimer = 0;
                this.stuckTime = 0;
                this.unstucking = false;
                this.lastSamplePos.set(pos);
                return;
            }

            //脱困方向：优先保持当前运动方向偏移 ±45°（不依赖玩家流场，避免生物被引导向玩家）；
            //速度矢量为零时才用流场方向
            Direction baseDir = null;
            if (Math.abs(this.getVelX()) > 0.01f || Math.abs(this.getVelY()) > 0.01f) {
                baseDir = new Direction(this.getVelX(), this.getVelY());
            } else {
                baseDir = this.getFlowDirection();
            }
            if (baseDir == null) {
                //都没有可用方向（零速度且流场不可用），保持静止由后续帧重新采样
                return;
            }
            float sign = ((int) (this.unstuckTimer / (UNSTUCK_DURATION / 2f))) % 2 == 0 ? 1f : -1f;
            float rad = sign * UNSTUCK_ANGLE * MathUtils.degreesToRadians;
            float cos = MathUtils.cos(rad);
            float sin = MathUtils.sin(rad);
            float x = baseDir.getX() * cos - baseDir.getY() * sin;
            float y = baseDir.getX() * sin + baseDir.getY() * cos;
            this.setVelocity(x, y);
            this.setCurSpeed(this.getSpeed());
        }
    }

    /**
     * 获取实体的碰撞箱半径（世界单位，宽高最大值的一半）
     * <p>
     * 用于流场的障碍膨胀：路径会保证实体中心距离障碍 >= 该半径，碰撞箱不碰墙
     */
    public float getPathfindingRadius () {
        return Math.max(this.getWidth(), this.getHeight()) / 2f;
    }

    /**
     * 获取寻路系统
     */
    protected PathfindingSystem getPathfindingSystem () {
        if (this.getEntitySystem() == null) return null;
        return this.getEntitySystem().getWorld().getSystem(PathfindingSystem.class);
    }

    /**
     * 获取流场给出的移动方向
     * @return 可寻路返回方向；不可达（被墙围死/场外/流场未生成）返回 null
     */
    public Direction getFlowDirection () {
        PathfindingSystem pathfindingSystem = this.getPathfindingSystem();
        if (pathfindingSystem == null) return null;

        Vector2 pos = this.getCenterPos();
        return pathfindingSystem.getFlowDirection(pos.x, pos.y);
    }

    /**
     * 实体是否可游泳（水生实体覆写为 true）
     * <p>
     * 可游泳的实体寻路时水方块视为可走（如河豚）；不可游泳的实体水视为障碍
     */
    public boolean canSwim () {
        return false;
    }

    /**
     * 追踪目标实体
     * <p>
     * 目标就是当前流场的目标（玩家）时走共享流场：一次构建全员共享，O(1) 查询，不占 A* 预算；
     * 目标不是流场目标（另一个实体）时改走 A* 独立路径。
     * @param target 要追踪的目标实体
     * @param delta  本帧真实耗时（秒），A* 重试冷却按它递减
     */
    public void chaseTarget (Entity<?> target, float delta) {
        //无目标或目标死亡时不做任何移动
        if (target == null || (target instanceof LivingEntity<?> livingEntity && livingEntity.isDeath())) {
            this.stopNavigation();
            this.setVelocity(0, 0);
            return;
        }

        PathfindingSystem pathfindingSystem = this.getPathfindingSystem();
        if (pathfindingSystem != null && pathfindingSystem.isFlowFieldTarget(target)) {
            //共享目标：丢掉 A* 路径，改走流场
            this.stopNavigation();
            Direction flowDir = this.getFlowDirection();
            if (flowDir != null) {
                setVelocity(flowDir.getX(), flowDir.getY());
                setCurSpeed(getSpeed());
                return;
            }
            //回退：流场不可达（被墙围死/未生成）时保持原来的直线走向目标
            Direction direction = new Direction(target.getX() - getX(), target.getY() - getY());
            setVelocity(direction.getX(), direction.getY());
            setCurSpeed(getSpeed());
            return;
        }

        //个体目标：走 A*，到目标位置
        Vector2 targetPos = target.getCenterPos();
        this.navigateTo(targetPos.x, targetPos.y, delta);
    }

    /**
     * 去往一个特定目标点（A* 独立寻路，如随机游走点、逃跑点、指定方块）
     * <p>
     * 每个实体自己的一条路径，路径缓存复用；目标移动或墙体变更后自动重算。
     * 与 {@link #chaseTarget} 的分工：追同一个目标（玩家）走共享流场，
     * 去任意点走本方法
     * @param targetX 目标世界坐标
     * @param targetY 目标世界坐标
     * @param delta 本帧真实耗时（秒），冷却计时按它递减
     */
    public void navigateTo (float targetX, float targetY, float delta) {
        //到达目标（距离足够近）
        if (Math.abs(getX() - targetX) < 0.3f && Math.abs(getY() - targetY) < 0.3f) {
            this.setVelocity(0, 0);
            this.currentPathWay = null;
            return;
        }

        PathfindingSystem ps = this.getPathfindingSystem();
        if (ps == null) {
            //无寻路系统，回退直线
            Direction direction = new Direction(targetX - getX(), targetY - getY());
            setVelocity(direction.getX(), direction.getY());
            setCurSpeed(getSpeed());
            return;
        }

        //墙体变更后路径失效（可能穿过新墙）
        if (this.pathWallVersion != ps.getWallVersion()) {
            this.currentPathWay = null;
            this.pathWallVersion = ps.getWallVersion();
        }

        //当前路径是否仍然有效：目标没变且路径还没走完
        boolean pathValid = this.currentPathWay != null
            && this.pathIndex < this.currentPathWay.getLength()
            && Math.abs(this.pathTargetX - targetX) < 1f
            && Math.abs(this.pathTargetY - targetY) < 1f;

        if (pathValid) {
            this.followPath();
            return;
        }

        //寻路失败冷却：A* 失败（不可达/预算耗尽）后短暂等待再重试，避免每帧浪费预算
        if (this.pathRetryTimer > 0) {
            this.pathRetryTimer -= delta;   //按真实帧间隔递减，冷却时长与帧率无关
            this.followPath();              //冷却期间继续走旧路径（若有），无路径则回退直线
            if (this.currentPathWay == null) {
                Direction direction = new Direction(targetX - getX(), targetY - getY());
                setVelocity(direction.getX(), direction.getY());
                setCurSpeed(getSpeed());
            }
            return;
        }

        //路径过期或没有路径：请求新路径
        PathWay newPathWay = ps.findPath(
            this.getX(), this.getY(),
            targetX, targetY,
            this.getPathfindingRadius(), this.canSwim()
        );
        if (newPathWay != null) {
            this.currentPathWay = newPathWay;
            this.pathTargetX = targetX;
            this.pathTargetY = targetY;
            this.pathIndex = 0;
            this.pathWallVersion = ps.getWallVersion();
            this.pathRetryTimer = 0;
            this.followPath();
            return;
        }

        //寻路失败（不可达/超范围/预算耗尽）：启动冷却，回退直线走向目标
        this.pathRetryTimer = 0.3f;
        Direction direction = new Direction(targetX - getX(), targetY - getY());
        setVelocity(direction.getX(), direction.getY());
        setCurSpeed(getSpeed());
    }

    /**
     * 放弃当前 A* 路径（到达、换状态、改走流场时调用）
     */
    public void stopNavigation () {
        this.currentPathWay = null;
        this.pathIndex = 0;
        this.pathRetryTimer = 0;
    }

    /**
     * 当前是否正在跟随一条 A* 路径
     */
    public boolean isNavigating () {
        return this.currentPathWay != null;
    }

    /**
     * 沿当前路径移动（走向下一个路径点）
     */
    private void followPath () {
        if (this.currentPathWay == null || this.pathIndex >= this.currentPathWay.getLength()) {
            this.setVelocity(0, 0);
            this.currentPathWay = null;
            return;
        }

        float wayX = this.currentPathWay.getWaypointX(this.pathIndex);
        float wayY = this.currentPathWay.getWaypointY(this.pathIndex);
        //到达当前路径点则推进到下一个
        if (Math.abs(getX() - wayX) < 0.2f && Math.abs(getY() - wayY) < 0.2f) {
            this.pathIndex++;
            if (this.pathIndex >= this.currentPathWay.getLength()) {
                this.setVelocity(0, 0);
                this.currentPathWay = null;
                return;
            }
            wayX = this.currentPathWay.getWaypointX(this.pathIndex);
            wayY = this.currentPathWay.getWaypointY(this.pathIndex);
        }

        Direction direction = new Direction(wayX - getX(), wayY - getY());
        setVelocity(direction.getX(), direction.getY());
        setCurSpeed(getSpeed());
    }

    /**
     * 本能远离目标（如远程实体拉开距离、受击逃跑）
     * <p>
     * 优先走流场的远离方向（沿流场平滑绕墙），流场不可用时回退直线远离
     * @param target 要远离的目标实体
     */
    public void fleeFrom (Entity<?> target) {
        //无目标或目标死亡时不做任何移动
        if (target == null || (target instanceof LivingEntity<?> livingEntity && livingEntity.isDeath())) {
            this.setVelocity(0, 0);
            return;
        }

        //优先使用流场的远离方向（指向代价最大的可达邻居，即远离流场目标）
        Direction awayDir = this.getFlowAwayDirection();
        if (awayDir != null) {
            setVelocity(awayDir.getX(), awayDir.getY());
            setCurSpeed(getSpeed());
            return;
        }

        //回退：直线远离目标
        Direction direction = new Direction(getX() - target.getX(), getY() - target.getY());
        setVelocity(direction.getX(), direction.getY());
        setCurSpeed(getSpeed());
    }

    /**
     * 本能与目标保持一定距离（如远程攻击实体）
     * <p>
     * 太近就远离，太远就靠近，在目标距离范围内则原地不动
     * @param target  目标实体
     * @param minDist 与目标保持的最小距离
     * @param maxDist 与目标保持的最大距离
     * @param delta   本帧真实耗时（秒），走 A* 时作为重试冷却的递减量
     */
    public void keepDistance (Entity<?> target, float minDist, float maxDist, float delta) {
        //无目标或目标死亡时不做任何移动
        if (target == null || (target instanceof LivingEntity<?> livingEntity && livingEntity.isDeath())) {
            this.setVelocity(0, 0);
            return;
        }

        float distance = Util.getDistance(this, target);
        if (distance < minDist) {
            //太近，远离
            this.fleeFrom(target);
        } else if (distance > maxDist) {
            //太远，靠近
            this.chaseTarget(target, delta);
        } else {
            //距离合适，原地不动
            this.setVelocity(0, 0);
        }
    }

    /**
     * 获取流场给出的远离方向
     * @return 可远离返回方向；不可远离返回 null
     */
    public Direction getFlowAwayDirection () {
        PathfindingSystem pathfindingSystem = this.getPathfindingSystem();
        if (pathfindingSystem == null) return null;

        Vector2 pos = this.getCenterPos();
        return pathfindingSystem.getFlowAwayDirection(pos.x, pos.y);
    }

    /**
     * 当前是否正处于受击逃跑状态
     */
    public boolean isFleeing () {
        return this.fleeTarget != null;
    }

    /**
     * 是否开启"受击逃跑"本能
     * <p>
     * 默认关闭：敌人等攻击型实体受击后应继续战斗，不逃跑；
     * 被动型实体（受击后本能远离攻击者）需要显式开启
     */
    public boolean isFleeWhenHurt () {
        return this.fleeWhenHurt;
    }

    public T setFleeWhenHurt (boolean fleeWhenHurt) {
        this.fleeWhenHurt = fleeWhenHurt;
        return (T) this;
    }

    @Override
    public <S> void applyDamage (DamageType<S, LivingEntity<?>> damageType, S source) {
        super.applyDamage(damageType, source);
        //受击逃跑本能：仅开启了该本能的实体（被动型）受击后远离攻击者
        if (this.fleeWhenHurt && source instanceof Entity<?> attacker && !this.isDeath()) {
            this.fleeTarget = attacker;
            this.fleeTimer.setCurSpan(0);
        }
    }

    @Override
    public void dispose () {
        super.dispose();
        Pools.TASK_TIMER.free(this.fleeTimer);
    }
}
