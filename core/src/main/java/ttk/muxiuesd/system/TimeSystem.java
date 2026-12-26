package ttk.muxiuesd.system;

import com.badlogic.gdx.utils.Array;
import ttk.muxiuesd.event.EventBus;
import ttk.muxiuesd.event.EventTypes;
import ttk.muxiuesd.event.poster.EventPosterWorldTick;
import ttk.muxiuesd.interfaces.Tickable;
import ttk.muxiuesd.registry.WorldInfoTypes;
import ttk.muxiuesd.system.abs.WorldSystem;
import ttk.muxiuesd.util.FixedTickClock;
import ttk.muxiuesd.util.Info;
import ttk.muxiuesd.world.World;

/**
 * 时间系统
 * <p>
 * tick 由 FightCore 以固定节拍驱动（FightCore#tickScreen -> World#tick -> 本类 tick），
 * 频率由 {@link FixedTickClock} 决定，每一步的 delta 恒为 {@link FixedTickClock#getTickSpan()}。
 * 本类负责刷新 tick 名单、推进游戏内时间、派发世界 tick 事件，并把 tick 分发给名单里的 Tickable。
 * <p>
 * 时间推进与 {@code WorldTickEvent} 都在 tick 内完成：每个逻辑步恰好一次，固定步长。
 * */
public class TimeSystem extends WorldSystem implements Tickable {
    public static final Info<Float> GAME_TIME = Info.create("game_time", 0f);

    public static final float REAL_SECOND_TO_GAME_MINUTE = 1.2f; // 游戏时间参数（1秒现实=1.2分钟游戏时间，现实20分钟=游戏内一天）

    // 一天四时段的分界（游戏小时，左闭右开）：白天 8 分钟、黄昏 2 分钟、夜晚 8 分钟、清晨 2 分钟
    public static final float DAY_END = 9.6f;     // 00:00 起 8 现实分钟
    public static final float DUSK_END = 12f;     // 黄昏 2 现实分钟
    public static final float NIGHT_END = 21.6f;  // 夜晚 8 现实分钟，之后 2 现实分钟为清晨，末尾回绕到 0 点

    /**
     * 一天中的时段，按时间先后顺序：白天 → 黄昏 → 夜晚 → 清晨（之后回绕到白天）
     * */
    public enum DayPhase {
        DAY,
        DUSK,
        NIGHT,
        DAWN
    }

    private float gameTime = 0f;    //游戏内的时间

    private final Array<Tickable> tickUpdates;
    private final Array<Tickable> _delayAdd;
    private final Array<Tickable> _delayRemove;

    public TimeSystem (World world) {
        super(world);
        this.tickUpdates = new Array<>();
        this._delayAdd = new Array<>();
        this._delayRemove = new Array<>();
        WorldInfoTypes.FLOAT.putIfNull(GAME_TIME);

        this.gameTime = WorldInfoTypes.FLOAT.get(GAME_TIME);
    }

    @Override
    public void update (float delta) {
    }

    /**
     * 派发一次逻辑帧
     * <p>
     * 由 FightCore 的固定节拍驱动，delta 恒为固定 tickSpan（1 / TPS），
     * 与实际帧耗时无关。先刷新 tick 名单与游戏内时间，再派发 WORLD_TICK，
     * 最后让名单里的 Tickable（实体 AI、方块实体、作物、系统）按固定步长演化。
     * <p>
     * 按秒积分的逻辑应写成 {@code 变化量 × delta}；按 tick 计数的逻辑
     * （比如熔炉进度、作物生长概率）以每 tick 一次的语义运行。
     * */
    @Override
    public void tick (World world, float delta) {
        if (!this._delayAdd.isEmpty()) {
            this.tickUpdates.addAll(this._delayAdd);
            this._delayAdd.clear();
        }
        if (!this._delayRemove.isEmpty()) {
            this.tickUpdates.removeAll(this._delayRemove, true);
            this._delayRemove.clear();
        }

        // 累计游戏时间（delta 为固定逻辑步长）
        this.gameTime += delta * REAL_SECOND_TO_GAME_MINUTE / 60f;
        // 24小时循环
        while (this.gameTime >= 24f) {
            this.gameTime -= 24f;
        }

        //世界 tick 事件每个逻辑步一次
        EventBus.post(EventTypes.WORLD_TICK, new EventPosterWorldTick(world, delta));

        //更新所有的tick
        this.tickUpdates.forEach(t -> t.tick(world, delta));
    }

    @Override
    public void dispose () {
        WorldInfoTypes.FLOAT.put(GAME_TIME.getKey(), this.getGameTime());
    }

    /**
     * 添加tick更新
     * */
    public void add (Tickable tickable) {
        //防止重复添加
        if (this._delayAdd.contains(tickable, true)
            || this.tickUpdates.contains(tickable, true)) return;

        this._delayAdd.add(tickable);
    }

    /**
     * 移除tick更新
     * */
    public void remove (Tickable tickable) {
        this._delayRemove.add(tickable);
    }

    /**
     * 获取当前游戏内的时间
     * */
    public float getGameTime () {
        return this.gameTime;
    }

    /**
     * 设置当前游戏内的时间（游戏小时），将数值规范化到 [0, 24) 内。
     */
    public void setGameTime (float time) {
        if (!Float.isFinite(time)) {
            throw new IllegalArgumentException("gameTime must be finite");
        }
        float normalized = time % 24f;
        if (normalized < 0f) normalized += 24f;
        if (normalized >= 24f || normalized == -0f) normalized = 0f;
        this.gameTime = normalized;
    }

    /**
     * 获取当前时段，区间均为左闭右开（gameTime 已保证在 [0, 24) 内）
     * */
    public DayPhase getPhase () {
        if (this.gameTime < DAY_END) return DayPhase.DAY;
        if (this.gameTime < DUSK_END) return DayPhase.DUSK;
        if (this.gameTime < NIGHT_END) return DayPhase.NIGHT;
        return DayPhase.DAWN;
    }

    /**
     * 当前时段内的进度，范围 [0, 1)
     * */
    public float getPhaseProgress () {
        switch (this.getPhase()) {
            case DAY:
                return this.gameTime / DAY_END;
            case DUSK:
                return (this.gameTime - DAY_END) / (DUSK_END - DAY_END);
            case NIGHT:
                return (this.gameTime - DUSK_END) / (NIGHT_END - DUSK_END);
            case DAWN:
                return (this.gameTime - NIGHT_END) / (24f - NIGHT_END);
            default:
                return 0f;
        }
    }

    public boolean isDay () {
        return this.getPhase() == DayPhase.DAY;
    }

    public boolean isDusk () {
        return this.getPhase() == DayPhase.DUSK;
    }

    public boolean isNight () {
        return this.getPhase() == DayPhase.NIGHT;
    }

    public boolean isDawn () {
        return this.getPhase() == DayPhase.DAWN;
    }
}
