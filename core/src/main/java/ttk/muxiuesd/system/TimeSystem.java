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
 * delta 恒为 {@link FixedTickClock#getTickSpan()}。TPS 与每 tick 的间隔都由固定节拍时钟持有，
 * 本类只负责推进游戏内时间、维护 tick 名单并派发，并把最近一次的真实间隔记下来给需要对齐逻辑帧的地方用
 * */
public class TimeSystem extends WorldSystem implements Tickable {
    public static final Info<Float> GAME_TIME = Info.create("game_time", 0f);

    public static final float REAL_SECOND_TO_GAME_MINUTE = 10f; // 游戏时间参数（1秒现实=10分钟游戏时间）

    private float gameTime = 0f;    //游戏内的时间
    /// 最近一次逻辑帧的固定步长（秒，恒为 1 / TPS）：不是真实帧间隔，给需要与逻辑帧对齐的计时器用
    private float lastTickSpan = FixedTickClock.DEFAULT_TICK_SPAN;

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
        if (!this._delayAdd.isEmpty()) {
            this.tickUpdates.addAll(this._delayAdd);
            this._delayAdd.clear();
        }
        if (!this._delayRemove.isEmpty()) {
            this.tickUpdates.removeAll(this._delayRemove, true);
            this._delayRemove.clear();
        }

        // 累计游戏时间（delta为现实时间秒）
        this.gameTime += delta * REAL_SECOND_TO_GAME_MINUTE / 60f;
        // 24小时循环
        if(this.gameTime >= 24f) {
            this.gameTime -= 24f;
        }
    }

    /**
     * 派发一次逻辑帧
     * <p>
     * 由 FightCore 的固定节拍驱动，delta 恒为 {@link FixedTickClock#getTickSpan()}；
     * 名单里的 Tickable（实体 AI、方块实体、作物）都在这个固定步长下演化。
     * <p>
     * 注意 delta 是**标称步长**，不是"两次 tick 之间的真实间隔"：真实帧耗时只决定一帧跑几步，
     * 不改变每步的步长；同一帧内连跑多步时，每步拿到的都是同一个值
     * */
    @Override
    public void tick (World world, float delta) {
        //记录下来：需要与逻辑帧对齐的计时器（比如状态效果的结算间隔）会来取
        this.lastTickSpan = delta;
        //更新所有的tick
        this.tickUpdates.forEach(t -> t.tick(world, delta));

        EventBus.post(EventTypes.WORLD_TICK, new EventPosterWorldTick(getWorld(), delta));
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
     * 最近一次 tick 的真实间隔（秒）
     * */
    public float getLastTickSpan () {
        return this.lastTickSpan;
    }

    public boolean isDay () {
        return this.gameTime > 0 && this.gameTime <= 9.6;
    }

    public boolean isDusk () {
        return this.gameTime > 9.6 && this.gameTime <= 14.4;
    }

    public boolean isNight () {
        return this.gameTime > 14.4 && this.gameTime <= 24;
    }
}
