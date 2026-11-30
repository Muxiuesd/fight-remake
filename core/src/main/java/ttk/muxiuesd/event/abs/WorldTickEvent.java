package ttk.muxiuesd.event.abs;

import ttk.muxiuesd.event.Event;
import ttk.muxiuesd.world.World;

public abstract class WorldTickEvent implements Event{
    /**
     * 逻辑帧更新
     * @param delta 逻辑帧的标称步长（恒为 1 / TPS），不是真实帧间隔
     * */
    public abstract void tick (World world, float delta);
}
