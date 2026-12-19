package ttk.muxiuesd.event.poster;

import ttk.muxiuesd.event.EventPoster;
import ttk.muxiuesd.world.World;

public class EventPosterWorldTick extends EventPoster {
    public final World world;
    /// 这一步逻辑 tick 代表的固定步长（秒），由 TimeSystem.tick 每逻辑步派发一次
    public final float delta;

    public EventPosterWorldTick(World world, float delta) {
        this.world = world;
        this.delta = delta;
    }
}
