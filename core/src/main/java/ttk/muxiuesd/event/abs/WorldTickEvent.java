package ttk.muxiuesd.event.abs;

import ttk.muxiuesd.event.Event;
import ttk.muxiuesd.world.World;

public abstract class WorldTickEvent implements Event{
    /**
     * 世界逻辑 tick 事件
     * <p>
     * 由 {@code TimeSystem.tick} 每个逻辑步派发一次（与 mod 的 {@code callWorldTickEvent} 语义一致），
     * 一帧连跑多步时会派发多次
     * @param delta 这一步的固定步长（秒，等于 tickSpan）
     * */
    public abstract void tick (World world, float delta);
}
