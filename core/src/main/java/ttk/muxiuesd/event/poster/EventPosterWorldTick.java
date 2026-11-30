package ttk.muxiuesd.event.poster;

import ttk.muxiuesd.event.EventPoster;
import ttk.muxiuesd.world.World;

public class EventPosterWorldTick extends EventPoster {
    public final World world;
    /// 逻辑帧的标称步长（恒为 1 / TPS），不是真实帧间隔
    public final float delta;

    public EventPosterWorldTick(World world, float delta) {
        this.world = world;
        this.delta = delta;
    }
}
