package ttk.muxiuesd.world.entity.common;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import game.muxiuesd.bedrockcore.util.TaskTimer;
import game.muxiuesd.bedrockcore.util.Timer;
import ttk.muxiuesd.registry.ParticleEmitters;
import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.system.ParticleSystem;
import ttk.muxiuesd.util.Direction;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.block.instance.BlockWater;
import ttk.muxiuesd.world.entity.EntityType;
import ttk.muxiuesd.world.entity.abs.Entity;
import ttk.muxiuesd.world.entity.abs.LivingEntity;
import ttk.muxiuesd.world.item.ItemStack;
import ttk.muxiuesd.world.item.common.ItemFishPole;

/**
 * 鱼钩实体
 * */
public class EntityFishingHook extends Entity<EntityFishingHook> {
    private LivingEntity<?> owner;
    private ItemStack poleStack;
    private Direction throwDirection;
    private ChunkSystem cs;
    private ParticleSystem pts;
    private Timer<?> moveTimer;
    private Timer<?> bubbleEmitTimer;
    private Vector2 positionOffset;
    private float cycle;
    private boolean isReturning;

    /// 抛射/回收速度（世界单位/秒）
    private static final float THROW_SPEED = 6f;
    /// 收回到达判定的距离容差
    private static final float RETURN_EPS = 0.0001f;


    public EntityFishingHook(World world, EntityType<?> entityType) {
        super(world, entityType);
        //抛射速度：throwMovement/returningMovement 用 setVelocity(方向, getSpeed()) 设置速度
        //（之前为 0 导致鱼钩抛射速度被 getSpeed() 归零，鱼钩原地不动）
        setSpeed(THROW_SPEED);
        setSize(0.7f, 0.7f);
        fastAddBodyHitBox();
        this.moveTimer = new TaskTimer(0.7f, () -> this.moveTimer = null); //用完就丢的计时器
        this.bubbleEmitTimer = new TaskTimer(0.6f, 0.3f, () -> {
            if (this.getParticleSystem() == null) return;
            this.pts.emitParticle(ParticleEmitters.ENTITY_SWIMMING,
                MathUtils.random(2, 5),
                getCenterPos().add(0, - getHeight() / 2),
                new Vector2(MathUtils.random(0.5f, 1.2f), 0),
                getOrigin(),
                getSize().scl(0.3f), getSize().scl(0.06f),
                getScale(), MathUtils.random(0, 360), 1.5f);
        });

        this.positionOffset = new Vector2(0, 0);
        this.isReturning = false;
    }

    @Override
    public void update (float delta) {
        //表现层：水中漂浮与气泡（逻辑位置在tick里推进）
        if (this.moveTimer == null || this.moveTimer.isReady()) {
            if (this.cs != null && this.cs.getBlock(getX(), getY()) instanceof BlockWater) {
                this.cycle += delta / 2;
                if (this.cycle > 1f) this.cycle -= 1f;
                this.positionOffset.set(0, MathUtils.sin(MathUtils.PI2 * this.cycle) * 0.15f);
                this.bubbleEmitTimer.update(delta);
                this.bubbleEmitTimer.isReady();
            }
        }
        super.update(delta);
    }

    @Override
    public void tick (World world, float delta) {
        super.tick(world, delta);

        if (this.isReturning) {
            this.returningMovement(delta);
            return;
        }

        //持有者失效（死亡/为空）时鱼钩直接结束并清理鱼竿状态
        if (this.owner == null || this.owner.isDeath()) {
            this.finishHook();
            return;
        }

        if (this.moveTimer != null && !this.moveTimer.isReady()) {
            //抛钩移动：只设置速度，位移与撞墙由 GroundEntityCollisionSystem 统一处理
            this.throwMovement();
            //撞墙时 onWallCollision 会置空 moveTimer，需要重新检查再更新计时器
            if (this.moveTimer != null) {
                this.moveTimer.update(delta);
            }
        }else {
            //抛钩计时结束：停在原地等待收杆，清零速度避免被统一碰撞系统继续移动
            setOnGround(true);
            setVelocity(0f, 0f);
            clearAcceleration();
        }
    }

    /**
     * 抛钩移动：只设置抛出方向与速度，实际位移和墙体碰撞由统一碰撞流程处理
     * */
    private void throwMovement () {
        if (this.throwDirection != null) {
            setVelocity(this.throwDirection, getSpeed());
        }
    }

    /**
     * 返回移动：不清除碰撞箱已由 {@link #startReturning()} 移除，这里不受墙体与其他实体阻挡，
     * 每 tick 朝持有者当前位置追踪，并用“距离 <= 本 tick 步长”判定回到持有者
     * */
    private void returningMovement (float delta) {
        if (this.owner == null || this.owner.isDeath()) {
            this.finishHook();
            return;
        }
        Vector2 center = this.getCenterPos();
        Vector2 ownerCenter = this.owner.getCenterPos();
        float distance = center.dst(ownerCenter);
        float step = this.getSpeed() * delta;
        if (distance <= step + RETURN_EPS) {
            this.finishHook();
            return;
        }
        Direction dir = new Direction(center, ownerCenter);
        setVelocity(dir, getSpeed());
        positionChange(delta);
    }

    /**
     * 开始收回：立即移除全部碰撞箱，之后不再参与任何碰撞检测
     * */
    public void startReturning () {
        this.isReturning = true;
        this.moveTimer = null;
        this.setOnGround(false);
        this.getHitboxHolder().clearBoxes();
    }

    public boolean isReturning () {
        return this.isReturning;
    }

    @Override
    public boolean onWallCollision () {
        //抛出中撞墙：停在墙表面（分离已由碰撞系统完成），结束抛出等待收杆
        this.moveTimer = null;
        this.setVelocity(0f, 0f);
        this.clearAcceleration();
        return false;
    }

    @Override
    public boolean canBePushed () {
        //鱼钩参与碰撞检测，但不参与实体间推挤
        return false;
    }

    /**
     * 结束鱼钩并清理鱼竿上的本鱼钩状态
     * */
    public void finishHook () {
        this.isReturning = false;
        this.moveTimer = null;
        this.setVelocity(0f, 0f);
        this.clearAcceleration();
        this.removeSelf();
        if (this.poleStack != null && this.poleStack.getItem() instanceof ItemFishPole fishPole) {
            fishPole.onHookFinished(this.poleStack, this);
        }
    }

    public LivingEntity<?> getOwner () {
        return owner;
    }

    public EntityFishingHook setOwner (LivingEntity<?> owner) {
        this.owner = owner;
        return this;
    }

    public ItemStack getPole () {
        return this.poleStack;
    }

    public EntityFishingHook setPole (ItemStack poleStack) {
        this.poleStack = poleStack;
        return this;
    }

    public Direction getThrowDirection () {
        return throwDirection;
    }

    public EntityFishingHook setThrowDirection (Direction throwDirection) {
        this.throwDirection = throwDirection;
        return this;
    }

    public ChunkSystem getChunkSystem () {
        return cs;
    }

    public EntityFishingHook setChunkSystem (ChunkSystem cs) {
        this.cs = cs;
        return this;
    }

    public ParticleSystem getParticleSystem () {
        return pts;
    }

    public EntityFishingHook setParticleSystem (ParticleSystem pts) {
        this.pts = pts;
        return this;
    }

    public Vector2 getPositionOffset () {
        return positionOffset;
    }

    public EntityFishingHook setPositionOffset (Vector2 positionOffset) {
        this.positionOffset = positionOffset;
        return this;
    }

    /**
     * 还在抛竿途中
     * */
    public boolean onCasting () {
        return this.moveTimer != null;
    }

    /**
     * 需要移除自己的时候
     * */
    public void removeSelf () {
        if (getEntitySystem() == null) return;
        getEntitySystem().remove(this);
    }
}
