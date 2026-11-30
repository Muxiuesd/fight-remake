package ttk.muxiuesd.util;

/**
 * 固定节拍时钟
 * <p>
 * 逻辑帧（tick）频率的唯一出处：TPS、每 tick 的固定间隔、以及"这一帧该跑几步"都在这里。
 * 调用方在 {@link #advance(float)} 之后用 {@link #getTickSpan()} 取当前间隔传给 tick，
 * 所以运行中改 TPS 会立刻对后续的逻辑帧生效。
 * */
public class FixedTickClock {
    /// 默认逻辑帧频率：1 秒多少次 tick
    public static final int DEFAULT_TICKS_PER_SECOND = 20;
    /// 默认每 tick 的固定间隔（秒）
    public static final float DEFAULT_TICK_SPAN = 1f / DEFAULT_TICKS_PER_SECOND;

    /// 单帧最多补多少现实时间（秒）：切窗口、断点、加载卡顿回来后不会一次补上百步
    private static final float MAX_FRAME_DELTA = 0.25f;
    /// 单帧最多补多少个逻辑步：补不完的时间直接丢弃，宁可世界慢一点也不要卡死
    private static final int MAX_STEPS_PER_FRAME = 5;

    private int ticksPerSecond;
    private float tickSpan;
    private final float maxFrameDelta;
    private final int maxStepsPerFrame;

    private float accumulator;

    public FixedTickClock () {
        this(DEFAULT_TICKS_PER_SECOND);
    }

    public FixedTickClock (int ticksPerSecond) {
        this(ticksPerSecond, MAX_FRAME_DELTA, MAX_STEPS_PER_FRAME);
    }

    public FixedTickClock (int ticksPerSecond, float maxFrameDelta, int maxStepsPerFrame) {
        this.maxFrameDelta = maxFrameDelta;
        this.maxStepsPerFrame = maxStepsPerFrame;
        this.setTicksPerSecond(ticksPerSecond);
    }

    /**
     * 修改逻辑帧频率
     * <p>
     * 只影响后续的步长；旧跨度留下的余数会被截到新跨度以内，
     * 避免频率变高时把旧余数一次补成好几步
     * */
    public void setTicksPerSecond (int ticksPerSecond) {
        if (ticksPerSecond <= 0) {
            throw new IllegalArgumentException("逻辑帧频率必须大于 0，实际传入：" + ticksPerSecond);
        }
        this.ticksPerSecond = ticksPerSecond;
        this.tickSpan = 1f / ticksPerSecond;
        this.accumulator = Math.min(this.accumulator, this.tickSpan);
    }

    /**
     * 传入上一帧的真实耗时，返回这一帧要跑的逻辑步数
     * <p>
     * 帧间隔先 clamp 到 maxFrameDelta，累加后再 clamp 到 maxStepsPerFrame × tickSpan：
     * 两步 clamp 之后仍跑不完的那部分时间会被丢弃，不会累积成"越来越快"的补帧债务。
     * <p>
     * {@code steps × tickSpan} 才是这一帧被逻辑帧消费掉的时间，不足一步的余数留在
     * {@link #accumulator} 里带到下一帧；所以真实耗时只影响"跑几步"，不影响每步的步长
     * */
    public int advance (float frameDelta) {
        this.accumulator += Math.min(frameDelta, this.maxFrameDelta);

        float maxAccumulator = this.maxStepsPerFrame * this.tickSpan;
        if (this.accumulator > maxAccumulator) {
            this.accumulator = maxAccumulator;
        }

        int steps = (int) (this.accumulator / this.tickSpan);
        this.accumulator -= steps * this.tickSpan;
        return steps;
    }

    /**
     * 清空累加的时间（切场景、读档完成后调用，避免把暂停期间的时间带进新场景）
     * */
    public void reset () {
        this.accumulator = 0f;
    }

    public int getTicksPerSecond () {
        return this.ticksPerSecond;
    }

    /**
     * 当前每 tick 的固定间隔（秒）：这就是要传给 tick 的 delta
     * <p>
     * 它是**标称步长**（恒为 1 / TPS），**不是"两次 tick 之间的真实间隔"**：
     * 真实帧耗时只决定一帧跑几步（见 {@link #advance(float)}），不会改变这个值；
     * 同一帧内连跑多步时，每步传入的都是同一个值
     * */
    public float getTickSpan () {
        return this.tickSpan;
    }

    public float getAccumulator () {
        return this.accumulator;
    }
}
