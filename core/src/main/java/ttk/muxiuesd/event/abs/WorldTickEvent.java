package ttk.muxiuesd.event.abs;

import ttk.muxiuesd.event.Event;
import ttk.muxiuesd.world.World;

public abstract class WorldTickEvent implements Event{
    /**
     * 世界每帧更新事件
     * <p>
     * 由 {@code TimeSystem.update} 每帧派发一次，<b>不是</b>每个逻辑帧一次——
     * 逻辑帧一帧可能连跑好几步，跟着逻辑帧发会把订阅者连调好几次
     * @param delta 这一帧的真实时间（秒）
     * */
    public abstract void tick (World world, float delta);
}
