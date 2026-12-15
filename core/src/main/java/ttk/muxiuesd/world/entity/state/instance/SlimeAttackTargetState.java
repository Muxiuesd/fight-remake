package ttk.muxiuesd.world.entity.state.instance;

import com.badlogic.gdx.math.MathUtils;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.enemy.Slime;
import ttk.muxiuesd.world.entity.state.abs.StateEnemy;

/**
 * 史莱姆攻击状态
 * */
public class SlimeAttackTargetState extends StateEnemy<Slime> {
    @Override
    public void start (World world, Slime entity) {

    }

    @Override
    public void tick (World world, Slime entity, float delta) {
        //决策：目标没了就休息一下或者随机游走
        if (!entity.checkTarget()) {
            if (MathUtils.random(0, 1f) <= 0.7f) entity.setState(Slime.STATE_REST);
            else entity.setState(Slime.STATE_RANDOM_WALK);
            return;
        }
        //走位意图每逻辑帧写入一次
        entity.chaseTarget(entity.getCurTarget(), delta);
    }

    @Override
    public void handle (World world, Slime entity, float delta) {
        //目标与走位由 tick 维护，这里只负责每帧的远程攻击
        if (entity.hasTarget()) {
            entity.remoteAttack(delta);
        }
    }
}
