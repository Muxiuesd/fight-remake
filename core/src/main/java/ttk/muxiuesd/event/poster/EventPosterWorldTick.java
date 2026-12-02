package ttk.muxiuesd.event.poster;

import ttk.muxiuesd.event.EventPoster;
import ttk.muxiuesd.world.World;

public class EventPosterWorldTick extends EventPoster {
    public final World world;
    /// 这一帧的真实时间（秒），由 TimeSystem.update 每帧派发一次
    public final float delta;

    public EventPosterWorldTick(World world, float delta) {
        this.world = world;
        this.delta = delta;
    }
}
