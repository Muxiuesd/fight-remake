package ttk.muxiuesd.world.entity.state.instance;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import ttk.muxiuesd.registry.Blocks;
import ttk.muxiuesd.registry.Pools;
import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.abs.Enemy;
import ttk.muxiuesd.world.entity.enemy.Slime;
import ttk.muxiuesd.world.entity.state.abs.StateEnemy;

/**
 * slime随机游走状态
 * */
public class SlimeRandomWalkState extends StateEnemy<Slime> {
    private final Vector2 walkTarget = new Vector2();
    private boolean pathStarted;

    @Override
    public void start (World world, Slime entity) {
        this.pathStarted = false;
        this.randomWalkPath(world, entity);
        //计时长短跟着目标距离走：走得到就按距离给时间，被墙堵住也有个上限
        float distance = entity.getCenterPos().dst(this.walkTarget);
        setTimer(Pools.TASK_TIMER.obtain().setMaxSpan(distance / Math.max(0.1f, entity.getSpeed()) + 1f));
    }

    @Override
    public void tick (World world, Slime entity, float delta) {
        //决策：游走途中发现目标就立刻进入攻击状态
        if (entity.checkTarget()) {
            entity.setState(Slime.STATE_ATTACK_TARGET);
            return;
        }
        //计时器与走位意图每逻辑帧推进一次
        updateAndCheckTimer(delta,
            ()->{
                //随机游走结束
                entity.stopNavigation();
                entity.setState(Slime.STATE_REST);
            },
            ()->{
                //还在游走：交给 A* 走到目标点（内部有目标容差与重试冷却，不会每帧都重算）
                entity.navigateTo(this.walkTarget.x, this.walkTarget.y, delta);
                if (entity.isNavigating()) {
                    this.pathStarted = true;
                } else if (this.pathStarted) {
                    //路径走完，到达目标点
                    entity.setState(Slime.STATE_REST);
                }
            }
        );
    }

    @Override
    public void handle (World world, Slime entity, float delta) {
        //走位与计时器由 tick 维护
    }

    /**
     * 在 3~8 格范围内随机挑一个目标点（避开水面）
     * */
    public void randomWalkPath (World world, Slime entity) {
        ChunkSystem cs = world.getSystem(ChunkSystem.class);
        Vector2 position = entity.getCenterPos();

        //随机挑目标点；落点是水面就重试
        for (int count = 0; count < Enemy.MAX_RANDOM_COUNT; count++) {
            double radian = Util.randomRadian();
            float distance = MathUtils.random(3f, 8f);
            float targetX = position.x + distance * MathUtils.cos((float) radian);
            float targetY = position.y + distance * MathUtils.sin((float) radian);
            if (cs.getBlock(targetX, targetY) != Blocks.WATER) {
                this.walkTarget.set(targetX, targetY);
                return;
            }
        }

        //一个能站的落点都没挑到：原地不动，由计时器到点结束
        this.walkTarget.set(position);
    }
}
