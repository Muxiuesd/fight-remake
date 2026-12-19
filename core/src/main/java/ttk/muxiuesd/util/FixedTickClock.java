package ttk.muxiuesd.util;

/**
 * 固定节拍时钟
 * <p>
 * 逻辑帧（tick）频率的唯一出处：TPS、每 tick 的固定间隔、这一帧该跑几步，
 * 以及渲染插值用的余数比例，都在这里。
 * <p>
 * 累加器按 {@link #getTickSpan()}（1/TPS）的固定步长推进；每运行一步，tick 收到的
 * delta 就是 {@link #getTickSpan()}，与现实帧耗时无关。超过单帧补步上限或帧耗时上限的
 * 现实时间记入 {@link #getDroppedRealTime()}，不累积成补帧债务，因此不会出现
 * "掉帧后一步跑很久"导致穿墙或 AI 一次跳太远的问题。
 * */
public class FixedTickClock {
    /// 默认逻辑帧频率：1 秒多少次 tick
    public static final int DEFAULT_TICKS_PER_SECOND = 20;
    /// 默认每 tick 的固定间隔（秒），也是传给 tick 的 delta
    public static final float DEFAULT_TICK_SPAN = 1f / DEFAULT_TICKS_PER_SECOND;

    /// 单帧最多补多少个逻辑步：补不完的时间进 {@link #getDroppedRealTime()}
    public static final int MAX_STEPS_PER_FRAME = 5;
    /// 单帧最多认多少现实时间（秒），超出的部分直接丢弃
    public static final float MAX_FRAME_DELTA = 0.5f;

    private int ticksPerSecond;
    private float tickSpan;
    private final float maxFrameDelta;
    private final int maxStepsPerFrame;

    /// 调度累加器：只决定这一帧跑几步，余数留到下一帧
    private float accumulator;
    /// 累计被丢弃的现实时间（秒），用于观测"世界比现实慢了多少"
    private float droppedRealTime;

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
     * 只影响后续的调度：旧跨度留下的余数会被截到新跨度以内，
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
     * 帧耗时先按 {@link #MAX_FRAME_DELTA} 截断，再累加、按 {@link #MAX_STEPS_PER_FRAME}
     * 截断：一帧最多跑固定步数，不会因为一次卡顿就补上百步。截断掉的时间记入
     * {@link #getDroppedRealTime()}。
     * */
    public int advance (float frameDelta) {
        float clampedFrame = Math.min(frameDelta, this.maxFrameDelta);
        this.droppedRealTime += frameDelta - clampedFrame;

        this.accumulator += clampedFrame;
        float maxAccumulator = this.maxStepsPerFrame * this.tickSpan;
        if (this.accumulator > maxAccumulator) {
            this.droppedRealTime += this.accumulator - maxAccumulator;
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
        this.droppedRealTime = 0f;
    }

    public int getTicksPerSecond () {
        return this.ticksPerSecond;
    }

    /**
     * 每 tick 的固定间隔（秒），恒为 1 / TPS，也是传给 tick 的 delta
     * */
    public float getTickSpan () {
        return this.tickSpan;
    }

    /**
     * 渲染插值比例：已经积累但还没凑成下一个 tick 的余数占 tickSpan 的比例，范围 [0,1)
     * */
    public float getAlpha () {
        return this.accumulator / this.tickSpan;
    }

    /**
     * 累计被丢弃的现实时间（秒）：帧耗时超过上限、或单帧补步超过上限时产生
     * <p>
     * 它大于 0 就意味着世界时间比现实慢，是判断"该降 TPS 还是该减负"的依据
     * */
    public float getDroppedRealTime () {
        return this.droppedRealTime;
    }

    public float getAccumulator () {
        return this.accumulator;
    }
}
