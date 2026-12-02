package ttk.muxiuesd.util;

/**
 * 固定节拍时钟
 * <p>
 * 逻辑帧（tick）频率的唯一出处：TPS、调度用的标称间隔、这一帧该跑几步、
 * 以及每一步该传给 tick 多少真实时间，都在这里。
 * <p>
 * 调度与步长是两件事：累加器按 {@link #getTickSpan()}（标称间隔，恒为 1/TPS）决定跑几步，
 * 而每一步传给 tick 的 delta 由 {@link #getStepDelta()} 给出——它是真实时间，
 * 即"上一次 tick 到这一次 tick 之间真实过去了多久"，单步最多 {@link #MAX_TICK_DELTA} 秒。
 * 这样按秒积分的量（摩擦、阻力、状态效果、世界时间）不会因为 tick 数变少而失真，
 * 而 tick 的节奏仍由 TPS 决定。
 * */
public class FixedTickClock {
    /// 默认逻辑帧频率：1 秒多少次 tick
    public static final int DEFAULT_TICKS_PER_SECOND = 20;
    /// 默认每 tick 的标称间隔（秒），只用于调度，不再直接当作 tick 的 delta
    public static final float DEFAULT_TICK_SPAN = 1f / DEFAULT_TICKS_PER_SECOND;

    /// 单个逻辑步最多代表多少现实时间（秒）：再长就截断，防隧穿与 AI 一次跳太远
    public static final float MAX_TICK_DELTA = 0.1f;
    /// 单帧最多补多少个逻辑步：补不完的时间进 {@link #getDroppedRealTime()}，不会累积成补帧债务
    public static final int MAX_STEPS_PER_FRAME = 5;
    /// 单帧最多认多少现实时间（秒）：一个逻辑步的上限乘以单帧步数上限
    public static final float MAX_FRAME_DELTA = MAX_TICK_DELTA * MAX_STEPS_PER_FRAME;

    private int ticksPerSecond;
    private float tickSpan;
    private final float maxFrameDelta;
    private final int maxStepsPerFrame;

    /// 调度累加器：只决定这一帧跑几步，余数留到下一帧
    private float accumulator;
    /// 已经发生、但还没有分配给任何 tick 的现实时间
    private float pendingRealTime;
    /// 本次批量里每一步应当使用的 delta
    private float stepDelta;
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
     * 帧耗时先按 {@link #MAX_FRAME_DELTA} 截断（超出的部分记进丢弃时间），
     * 再累加、按 {@link #MAX_STEPS_PER_FRAME} 截断：这样一帧最多跑固定步数，
     * 不会因为一次卡顿就补上百步。
     * <p>
     * 截断之后仍跑不完的时间不会凭空消失——它被 {@link #MAX_TICK_DELTA} 限制在
     * 每一步里，多出来的部分累加进 {@link #getDroppedRealTime()}。
     * 也就是说：只要不超过单步上限，这一帧发生的现实时间会被完整地分摊到
     * {@link #getStepDelta()} 上，{@code steps × stepDelta} 就是这一帧被逻辑帧消费掉的真实时间。
     * */
    public int advance (float frameDelta) {
        float clampedFrame = Math.min(frameDelta, this.maxFrameDelta);
        this.droppedRealTime += frameDelta - clampedFrame;

        this.accumulator += clampedFrame;
        float maxAccumulator = this.maxStepsPerFrame * this.tickSpan;
        if (this.accumulator > maxAccumulator) {
            this.accumulator = maxAccumulator;
        }

        int steps = (int) (this.accumulator / this.tickSpan);
        this.accumulator -= steps * this.tickSpan;

        this.pendingRealTime = Math.min(this.pendingRealTime + clampedFrame, this.maxStepsPerFrame * this.maxFrameDelta);
        if (steps <= 0) {
            this.stepDelta = 0f;
            return 0;
        }

        float maxStepDelta = Math.max(this.tickSpan, MAX_TICK_DELTA);
        float consumed = Math.min(this.pendingRealTime, steps * maxStepDelta);
        this.droppedRealTime += this.pendingRealTime - consumed;
        this.pendingRealTime = 0f;

        this.stepDelta = consumed / steps;
        return steps;
    }

    /**
     * 清空累加的时间（切场景、读档完成后调用，避免把暂停期间的时间带进新场景）
     * */
    public void reset () {
        this.accumulator = 0f;
        this.pendingRealTime = 0f;
        this.stepDelta = 0f;
        this.droppedRealTime = 0f;
    }

    public int getTicksPerSecond () {
        return this.ticksPerSecond;
    }

    /**
     * 调度用的标称间隔（秒）：恒为 1 / TPS，只决定"一秒大概跑几步"
     * <p>
     * 它**不是**要传给 tick 的 delta——tick 的 delta 用 {@link #getStepDelta()}，
     * 那是真实时间，会随帧耗时浮动
     * */
    public float getTickSpan () {
        return this.tickSpan;
    }

    /**
     * 本次批量里每一步传给 tick 的 delta（秒）
     * <p>
     * 它是"上一次 tick 到这一次 tick 之间真实过去的时间"，被 {@link #MAX_TICK_DELTA} 截断；
     * 同一帧内连跑多步时每步相同。一步都没跑时返回 0
     * */
    public float getStepDelta () {
        return this.stepDelta;
    }

    /**
     * 累计被丢弃的现实时间（秒）：帧耗时超过上限、或单步超过 {@link #MAX_TICK_DELTA} 时产生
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
