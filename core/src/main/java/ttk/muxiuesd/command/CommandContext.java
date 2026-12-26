package ttk.muxiuesd.command;

import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.system.PlayerSystem;
import ttk.muxiuesd.system.TimeSystem;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.player.Player;

/** 一次命令执行可访问的当前世界及其系统。 */
public final class CommandContext {
    private final World world;

    public CommandContext (World world) {
        if (world == null) throw new IllegalArgumentException("world must not be null");
        this.world = world;
    }

    public World getWorld () {
        return this.world;
    }

    public PlayerSystem getPlayerSystem () {
        return this.world.getSystem(PlayerSystem.class);
    }

    /** @return 当前玩家；尚未创建玩家时返回 null */
    public Player getPlayer () {
        PlayerSystem system = this.getPlayerSystem();
        return system == null ? null : system.getPlayer();
    }

    public TimeSystem getTimeSystem () {
        return this.world.getSystem(TimeSystem.class);
    }

    public ChunkSystem getChunkSystem () {
        return this.world.getSystem(ChunkSystem.class);
    }
}
