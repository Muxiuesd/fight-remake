package ttk.muxiuesd.interfaces.world.entity.state;

import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.abs.LivingEntity;

public interface LivingEntityState<T extends LivingEntity<?>> extends EntityState<T> {
    /**
     * 开始这个状态，在结束上一个状态后，换到此状态立马调用
     * */
    void start (World world, T entity);

    /**
     * 状态执行中
     * */
    @Override
    void handle (World world, T entity, float delta);

    /**
     * 状态的决策部分，每个逻辑帧（tick）调用一次
     * <p>
     * 只做"目标还在不在、要不要换状态"这类决策；走位、攻击、动画这些表现与一次性动作留在 {@link #handle}。
     * 决策放这里的理由：逻辑帧频率固定（默认 20Hz），帧率再高也不会多决策几次，怪物的行为不随帧率变化。
     * 默认空实现，不需要决策的状态不必覆写
     * */
    default void tick (World world, T entity, float delta) {
    }

    /**
     * 结束这个状态，在换到下一个状态前调用
     * */
    void end (World world, T entity);
}
