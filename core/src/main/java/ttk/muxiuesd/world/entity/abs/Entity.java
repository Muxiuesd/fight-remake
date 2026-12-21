package ttk.muxiuesd.world.entity.abs;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Disposable;
import game.muxiuesd.bedrockcore.app.interfaces.Updateable;
import game.muxiuesd.bedrockcore.app.interfaces.audio.SpatialAudio;
import game.muxiuesd.bedrockcore.math.Vec2;
import game.muxiuesd.bedrockcore.serialization.Codec;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.FightCore;
import ttk.muxiuesd.audio.AudioHolder;
import ttk.muxiuesd.data.JsonPropertiesMap;
import ttk.muxiuesd.data.abs.PropertiesDataMap;
import ttk.muxiuesd.id.Identifier;
import ttk.muxiuesd.interfaces.ICatData;
import ttk.muxiuesd.interfaces.ID;
import ttk.muxiuesd.interfaces.Tickable;
import ttk.muxiuesd.interfaces.world.entity.EntityProvider;
import ttk.muxiuesd.property.PropertyType;
import ttk.muxiuesd.registry.PropertyTypes;
import ttk.muxiuesd.registry.RenderLayers;
import ttk.muxiuesd.render.RenderLayer;
import ttk.muxiuesd.serialization.codecs.builders.EntityCodecBuilder;
import ttk.muxiuesd.system.EntitySystem;
import ttk.muxiuesd.system.SoundSystem;
import ttk.muxiuesd.util.Direction;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.cat.CatFloat;
import ttk.muxiuesd.world.cat.CatsHolder;
import ttk.muxiuesd.world.entity.EntitySounder;
import ttk.muxiuesd.world.entity.EntityType;
import ttk.muxiuesd.world.hitbox.Hitbox;
import ttk.muxiuesd.world.hitbox.HitboxHolder;
import ttk.muxiuesd.world.hitbox.RectHitbox;

/**
 * 游戏的基础实体
 * <p>
 * 拥有游戏内的坐标、运动参数；贴图资源由对应的实体渲染器持有
 */
public abstract class Entity<T extends Entity<T>>
    implements ID<T>, ICatData, Disposable, Updateable, Tickable {

    public static final Color DEBUG_BOX_MOVING_FAST = new Color(1f, 0.419608f, 0.290196f, 1f);
    public static final Color DEBUG_BOX_MOVING_SLOW   = new Color(0.180392f, 0.768627f, 0.713725f, 1f);
    public static final Color DEBUG_BOX_STATIC = new Color(0.356863f, 0.490196f, 0.694118f, 1f);

    /**
     * 基础实体的现代化编解码器
     * <p>
     * 解码时通过实体注册表创建实例，编码时仅编码基础实体自身的字段
     */
    public static final Codec<Entity<?>> CODEC = EntityCodecBuilder.<Entity<?>>create()
        .factory(EntityCodecBuilder::createEntity);

    /// 实体的默认碰撞箱ID（默认就一个身体碰撞箱）
    public static final String HITBOX_BODY = Fight.ID("entity_body");

    /// 以下都是实体的基础数据（物理参数、渲染参数等）
    private float x, y;                     //实体的世界坐标
    private float prevX, prevY;             //上一个逻辑tick结束时的世界坐标（渲染插值用）
    private float velX, velY;               //实体的运动速度矢量
    private float accelX, accelY;           //实体的加速度（本帧，结算后清零）
    private float width, height;            //实体的宽高（世界渲染）
    private float originX = 0f, originY = 0f;
    private float scaleX = 1f, scaleY = 1f;
    private float rotation;                 //实体的旋转角度（世界渲染）

    private boolean onGround = true;        //实体是否接触地面，接触地面的话会受地面摩擦影响，没有的接触的话只有空气阻力

    private EntitySystem es;                        //此实体所属的实体系统
    private EntityType<?> type;                     //实体的类型
    private Property property;                      //实体的属性
    private HitboxHolder<Entity<T>> hitboxHolder;   //实体的碰撞箱持有者
    private EntitySounder sounder;                  //实体的音频发声者
    private EntityProvider<?> provider;             //实体的提供者（持有实体的注册信息与 Identifier）

    public Entity (World world, EntityType<?> type) {
        this.setType(type);
        this.property       = new Property();
        this.hitboxHolder   = new HitboxHolder<>(this);
        this.sounder        = new EntitySounder(this);
    }

    /**
     * 读取自定义属性标签数据
     * <p>
     * 基础字段（坐标/速度/尺寸/渲染参数）由 codec 顶层字段恢复；
     * 这里只读派生值 curSpeed（必须等 velX/velY 恢复后设置，setCurSpeed 缩放已有速度矢量）
     */
    @Override
    public void readCatData (CatsHolder holder) {
        this.setCurSpeed(holder.getFloat("curSpeed", this.getCurSpeed()));
    }

    /**
     * 写入自定义属性标签数据
     * <p>
     * 基础字段（坐标/速度/尺寸/渲染参数）由 codec 顶层字段序列化；
     * 这里只写派生值 curSpeed（顶层无此字段，用于按速度矢量缩放恢复）
     */
    @Override
    public void writeCatData (CatsHolder holder) {
        holder
            .put("curSpeed", new CatFloat(this.getCurSpeed()));
    }

    /**
     * 延迟初始化，在实体添加到实体系统后才会执行
     * */
    public void lazyInitialize () {}

    /**
     * 这里面调用每帧需要更新的东西，对性能影响较大，不涉及实体坐标的更新
     * */
    @Override
    public void update(float delta) {
        //更新持有的hitbox的中心点坐标
        this.updateHitboxCenterPos(this.x, this.y);
    }

    /**
     * 更新碰撞箱中心坐标，默认是跟实体坐标（默认也是中心坐标）重合的
     * */
    public void updateHitboxCenterPos (float x, float y) {
        this.getHitboxHolder().getBoxes().forEach((id, box) -> {
            box.setCenterPos(x, y);
        });
    }

    /**
     * 实体每tick调用方法
     * */
    @Override
    public void tick (World world, float delta) {
    }

    /**
     * 实体被销毁的时候调用
     * */
    @Override
    public void dispose() {
    }

    /**
     * 快速添加一个实体身体的碰撞箱，起点和终点相对于中心的偏移值都是实体的宽高的一半
     * */
    public T fastAddBodyHitBox () {
        float halfWidth = this.getWidth() / 2f;
        float halfHeight = this.getHeight() / 2f;
        Hitbox bodyHitbox = this.getBodyHitbox();
        if (bodyHitbox == HitboxHolder.VOID_HITBOX) {
            this.addRectHitBox(HITBOX_BODY, - halfWidth, - halfHeight, halfWidth, halfHeight);
        }else if (bodyHitbox instanceof RectHitbox rectBodyHitbox) {
            rectBodyHitbox.setStartPos(- halfWidth, - halfHeight).setEndPos(halfWidth, halfHeight);
        }
        return (T) this;
    }
    /**
     * 根据起点和终点相对于中心点的偏移来添加一个矩形碰撞箱
     * */
    public T addRectHitBox (String id, float startX, float startY, float endX, float endY) {
        this.getHitboxHolder().addBox(
            id,
            new RectHitbox().setStartPos(startX, startY).setEndPos(endX, endY).setCenterPos(this.x, this.y)
        );
        return (T) this;
    }

    /**
     * 是否持有至少一个碰撞箱
     * <p>
     * 这是实体是否参与碰撞检测的唯一入口条件：holder 为空时不参与任何碰撞检测，
     * 非空（无论有没有身体碰撞箱）都必须进入碰撞检测流程
     * */
    public boolean hasHitbox () {
        return !this.getHitboxHolder().getBoxes().isEmpty();
    }

    /**
     * 撞墙响应回调
     * <p>
     * 默认行为：停在墙表面（分离轴的速度、加速度已由碰撞系统清零），可继续沿墙滑动。
     * 子类可覆写以改变撞墙后的行为；返回 false 表示终止本 tick 剩余分步移动
     * */
    public boolean onWallCollision () {
        return true;
    }

    /**
     * 是否参与实体间软碰撞（推挤）
     * <p>
     * 碰撞检测本身按 {@link #hasHitbox()} 决定是否参与；这里只控制检测到重叠后是否施加推挤响应
     * */
    public boolean canBePushed () {
        return true;
    }

    /**
     * 让这个实体发出某个音效
     * */
    public SpatialAudio playSound (AudioHolder sound) {
        return this.getEntitySystem()
            .getWorld()
            .getSystem(SoundSystem.class)
            .playSpatialSound(sound, this);
    }


    public T setPosition (Vector2 vector2) {
        this.setPosition(vector2.x, vector2.y);
        return (T) this;
    }
    public T setPosition (float x, float y) {
        this.x = x;
        this.y = y;
        this.updateHitboxCenterPos(x, y);
        return (T) this;
    }

    /**
     * 同步上一个tick的位置（在每个逻辑tick开始模拟前调用）
     * <p>
     * 渲染时用 prev -> 当前坐标按剩余tick时间插值，消除固定tick与渲染帧率不一致造成的抖动
     * */
    public void syncPrevPosition () {
        this.prevX = this.x;
        this.prevY = this.y;
    }

    /**
     * 用于渲染的插值X坐标
     * */
    public float getRenderX () {
        return MathUtils.lerp(this.prevX, this.x, FightCore.getInstance().getTickClock().getAlpha());
    }

    /**
     * 用于渲染的插值Y坐标
     * */
    public float getRenderY () {
        return MathUtils.lerp(this.prevY, this.y, FightCore.getInstance().getTickClock().getAlpha());
    }

    public T setSize (Vector2 size) {
        this.setSize(size.x, size.y);
        return (T) this;
    }
    public T setSize (float width, float height) {
        this.width = width;
        this.height = height;
        return (T) this;
    }

    public T setBounds (float x, float y, float width, float height) {
        this.setPosition(x, y);
        this.setSize(width, height);
        return (T) this;
    }

    /**
     * 获取实体坐标
     * */
    public Vector2 getPosition () {
        return new Vector2(this.x, this.y);
    }

    /**
     * 在当前的坐标基础上做出改变
     * */
    public T positionChange (Vector2 deltaPos) {
        this.setPosition(this.x + deltaPos.x, this.y + deltaPos.y);
        return (T) this;
    }

    /**
     * 坐标根据时间间隔与速度矢量发生变化
     * @param delta 更新间隔时间
     * */
    public T positionChange (float delta) {
        this.setPosition(this.x + this.velX * delta, this.y + this.velY * delta);
        return (T) this;
    }

    /**
     * 获取实体的移动速度（当前值，可能被状态效果改写）
     * */
    public float getSpeed () {
        return this.getAttributesModifier().getOrDefault(PropertyTypes.ENTITY_MOVE_SPEED, 0f);
    }

    /**
     * 获取实体的原始移动速度（固定值，不受状态效果影响）
     * */
    public float getBaseSpeed () {
        return this.getAttributesModifier().getBase(PropertyTypes.ENTITY_MOVE_SPEED, 0f);
    }

    /**
     * 设置速度（基础值）
     * <p>
     * 语义为主动移动的速度上限：实体本 tick 有加速度驱动且 {@code getSpeed() > 0} 时速度结算会按它
     * 封顶（贴地时再乘 (1 - 方块摩擦)），0 表示不限速；被动移动（击退、抛射等无加速度冲量）不封顶
     * */
    public T setSpeed (float speed) {
        //守卫检查新值（原来检查旧值，负速度可被写入且无法改回）
        if (speed >= 0) {
            //写的是原始速度，状态效果改的是当前值
            this.getAttributesModifier().setBase(PropertyTypes.ENTITY_MOVE_SPEED, speed);
        }
        return (T) this;
    }

    /**
     * 获取实体的移动加速度（当前值，可能被状态效果改写）
     * <p>
     * 驱动方（玩家输入、状态机）按此值写入加速：{@code addAcceleration(方向 × 加速度)}
     * */
    public float getMoveAcceleration () {
        return this.getAttributesModifier().getOrDefault(PropertyTypes.ENTITY_MOVE_ACCELERATION, 60f);
    }

    /**
     * 设置移动加速度（基础值）
     * */
    public T setMoveAcceleration (float accel) {
        this.getAttributesModifier().setBase(PropertyTypes.ENTITY_MOVE_ACCELERATION, accel);
        return (T) this;
    }

    /**
     * 获取移动减速系数（无驱动时速度每 1/20 秒保留 (1 - d)）
     * <p>
     * 没有写入过该属性的实体（旧存档）回退到 {@link #getDefaultMoveDeceleration()}
     * */
    public float getMoveDeceleration () {
        return this.getAttributesModifier()
            .getOrDefault(PropertyTypes.ENTITY_MOVE_DECELERATION, this.getDefaultMoveDeceleration());
    }

    /**
     * 默认移动减速系数：基础实体不衰减，活物覆写为 0.5
     * */
    protected float getDefaultMoveDeceleration () {
        return 0f;
    }

    /**
     * 设置移动减速系数（基础值）
     * */
    public T setMoveDeceleration (float deceleration) {
        this.getAttributesModifier().setBase(PropertyTypes.ENTITY_MOVE_DECELERATION, deceleration);
        return (T) this;
    }

    /**
     * 获取当前速率（由实体目前的具体速度矢量计算得到）
     */
    public float getCurSpeed () {
        return Vec2.len(this.getVelX(), this.getVelY());
    }

    /**
     * 实体是否处于击退中
     * <p>
     * 击退中的实体暂停自身意图（状态机/玩家输入），
     * 速度由击退物理与摩擦系统控制（地面受摩擦、空中受空气阻力）。
     * 默认未击退，由活物实体（{@link LivingEntity}）覆写
     * */
    public boolean isKnockback () {
        return false;
    }

    /**
     * 设置当前速率（缩放已有速度矢量到指定长度）
     * <p>
     * 注意：必须先设置速度矢量（{@link #setVelocity(float, float)}）再调用本方法；
     * 速度矢量为零时无法确定方向，保持为零
     * */
    public T setCurSpeed (float curSpeed) {
        curSpeed = Math.abs(curSpeed);
        float len = Vec2.len(this.getVelX(), this.getVelY());
        if (len < EntitySystem.MIN_SPEED) {
            //当前速度为零（没有方向可缩放），保持速度为零
            this.setVelocity(0, 0);
            return (T) this;
        }
        this.setVelocity((this.getVelX() / len) * curSpeed, (this.getVelY() / len) * curSpeed);
        return (T) this;
    }

    public float getX () {
        return this.x;
    }

    /**
     * 上一个逻辑 tick 结束时的 X 坐标
     * */
    public float getPrevX () {
        return this.prevX;
    }

    /**
     * 上一个逻辑 tick 结束时的 Y 坐标
     * */
    public float getPrevY () {
        return this.prevY;
    }

    public T setX (float x) {
        this.x = x;
        //及时更新碰撞箱中心坐标
        this.updateHitboxCenterPos(this.x, this.y);
        return (T) this;
    }

    public float getY () {
        return this.y;
    }

    public T setY (float y) {
        this.y = y;
        //及时更新碰撞箱中心坐标
        this.updateHitboxCenterPos(this.x, this.y);
        return (T) this;
    }

    /**
     * 获取速度矢量
     * */
    public Vector2 getVelocity () {
        return new Vector2(this.getVelX(), this.getVelY());
    }

    /**
     * 设置速度矢量
     * */
    public T setVelocity(Vector2 velocity) {
        this.setVelocity(velocity.x, velocity.y);
        return (T) this;
    }

    /**
     * 按方向与速率一次性设置速度矢量（一次性冲量 / 发射时的便捷写法）
     * <p>
     * 注意：速度上限仍由 {@link #getSpeed()} 决定；本方法只写速度，不触碰加速度
     * */
    public T setVelocity(Direction direction, float speed) {
        return this.setVelocity(direction.getX() * speed, direction.getY() * speed);
    }

    /**
     * 按方向矢量与速率一次性设置速度矢量，方向矢量会被单位化
     * */
    public T setVelocity(Vector2 direction, float speed) {
        Vector2 nor = new Vector2(direction).nor();
        return this.setVelocity(nor.x * speed, nor.y * speed);
    }

    public T setVelocity(float xVel, float yVel) {
        this.setVelX(xVel);
        this.setVelY(yVel);
        return (T) this;
    }

    public float getVelX () {
        return this.velX;
    }

    public T setVelX (float velX) {
        this.velX = velX;
        return (T) this;
    }

    public float getVelY () {
        return this.velY;
    }

    public T setVelY (float velY) {
        this.velY = velY;
        return (T) this;
    }

    public float getAccelerationX () {
        return this.accelX;
    }

    public T setAccelerationX (float accelX) {
        this.accelX = accelX;
        return (T) this;
    }

    public float getAccelerationY () {
        return this.accelY;
    }

    public T setAccelerationY (float accelY) {
        this.accelY = accelY;
        return (T) this;
    }

    /**
     * 累加加速度：同一帧可能有多个来源（玩家输入、AI 驱动、实体间推挤）
     * */
    public T addAcceleration (float accelX, float accelY) {
        this.accelX += accelX;
        this.accelY += accelY;
        return (T) this;
    }

    /**
     * 清零加速度（速度结算完成后调用）
     * */
    public T clearAcceleration () {
        this.accelX = 0f;
        this.accelY = 0f;
        return (T) this;
    }

    public Vector2 getSize () {
        return new Vector2(this.width, this.height);
    }

    /**
     * 设置实体宽度（世界渲染）
     * */
    public float getWidth() {
        return this.width;
    }

    /**
     * 设置实体高度（世界渲染）
     * */
    public float getHeight() {
        return this.height;
    }

    /**
     * 设置旋转中心，这个中心是相对于贴图渲染起点的（贴图的左下角）
     * */
    public T setOrigin(float originX, float originY) {
        this.originX = originX;
        this.originY = originY;
        return (T) this;
    }

    public Vector2 getOrigin() {
        return new Vector2(this.originX, this.originY);
    }

    public Vector2 getScale () {
        return new Vector2(this.scaleX, this.scaleY);
    }

    /**
     * 获取旋转角度（世界渲染）
     * */
    public float getRotation () {
        return this.rotation;
    }

    /**
     * 设置旋转角度（世界渲染）
     * */
    public T setRotation (float rotation) {
        this.rotation = rotation;
        return (T) this;
    }

    /**
     * 获取实体的中心点坐标（世界坐标）
     * <p>
     * 实体坐标 (x, y) 就是碰撞箱的中心：身体碰撞箱的起终点相对中心偏移宽高的一半，
     * 见 {@link #fastAddBodyHitBox()}；脚底 = {@code y - getHeight() / 2f}。
     * <p>
     * <b>约定：需要把实体换算成"所在的那一格方块/区块"时，一律用这个中心点取样。</b>
     * 全项目的判定取样点如下——
     * <ul>
     *     <li>移动摩擦与击退摩擦：实体中心（{@code ttk.muxiuesd.system.EntitySystem} 速度摩擦处、
     *         {@code ttk.muxiuesd.world.entity.abs.LivingEntity} 击退物理处）</li>
     *     <li>脚步粒子判定：实体中心（{@code ttk.muxiuesd.system.PlayerSystem#emitFootstepParticle}）</li>
     *     <li>游泳判定：实体中心（{@code ttk.muxiuesd.system.PlayerSystem} 玩家游泳处）</li>
     *     <li>实体归属的区块（区块加载与卸载、实体存档分组）：实体中心
     *         （{@code ttk.muxiuesd.system.ChunkSystem#getPlayerChunkPosition}、
     *         {@code ttk.muxiuesd.system.EntitySystem} 实体卸载与保存处）</li>
     *     <li><b>例外：粒子发射位置与"从脚下找可站立格"用脚底</b>——粒子从脚下扬起才是想要的表现，
     *         重生落地要以脚为准，所以这两类不做中心取样</li>
     * </ul>
     * 注：每次调用返回的是<b>新的</b> Vector2 副本，改它不会影响实体坐标。
     * */
    public Vector2 getCenterPos () {
        return new Vector2(this.x, this.y);
    }

    /**
     * 获取实体的身体碰撞箱
     * */
    public Hitbox getBodyHitbox () {
        return this.getHitboxHolder().getBox(HITBOX_BODY);
    }

    /**
     * 获取实体的碰撞箱持有类
     * */
    public HitboxHolder<Entity<T>> getHitboxHolder () {
        return this.hitboxHolder;
    }

    /**
     * 设置实体碰撞箱持有类
     * */
    public T setHitboxHolder (HitboxHolder<Entity<T>> hitboxHolder) {
        if (hitboxHolder != null) this.hitboxHolder = hitboxHolder;
        return (T) this;
    }

    /**
     * 获取这个实体的发声源
     * */
    public EntitySounder getSounder () {
        return this.sounder;
    }

    public Entity<T> setSounder (EntitySounder sounder) {
        this.sounder = sounder;
        return this;
    }

    public T setEntitySystem(EntitySystem es) {
        this.es = es;
        return (T) this;
    }

    public EntitySystem getEntitySystem() {
        return this.es;
    }

    /**
     * 获取实体类型
     * */
    public EntityType<?> getType () {
        return this.type;
    }

    public T setType (EntityType<?> type) {
        this.type = type;
        return (T) this;
    }

    public Property getProperty () {
        return this.property;
    }

    public T setProperty (Property property) {
        this.property = property;
        return (T) this;
    }

    /**
     * 获取实体的属性修饰表（原始值 / 当前值）
     * */
    public AttributesModifier getAttributesModifier () {
        return this.getProperty().getAttributesModifier();
    }


    /**
     * 检查当前的状态是否是贴地的，是则有方块摩擦力，不是则无摩擦
     * */
    public boolean isOnGround () {
        return this.onGround;
    }

    /**
     * 设置当前的状态是否贴地
     * */
    public T setOnGround (boolean onGround) {
        this.onGround = onGround;
        return (T) this;
    }

    /**
     * 获取这个实体的渲染层级，默认为地面实体
     * */
    public RenderLayer getRenderLayer () {
        return RenderLayers.ENTITY_GROUND;
    }

    @Override
    public String getID () {
        return this.getIdentifier() == null ? null : this.getIdentifier().getID();
    }

    /**
     * 获取实体的标识符（由 {@link #getProvider()} 间接持有，实体自身不持有 Identifier）
     * */
    public Identifier getIdentifier () {
        return this.provider == null ? null : this.provider.getIdentifier();
    }

    /**
     * 获取实体的提供者（注册信息与 Identifier 的单一持有者）
     * */
    public EntityProvider<?> getProvider () {
        return this.provider;
    }

    /**
     * 设置实体的提供者（注册阶段由 {@link EntityProvider#create} 给定，注册过后不允许修改）
     * */
    public T setProvider (EntityProvider<?> provider) {
        if (this.provider != null && this.provider != provider) {
            throw new IllegalStateException("EntityProvider 已设置，禁止修改！实体：" + this.getID());
        }
        this.provider = provider;
        return (T) this;
    }

    /**
     * 实体的 Identifier 只能通过 {@link #setProvider} 间接设置，禁止直接设置
     * */
    @Override
    public T setIdentifier (Identifier identifier) {
        throw new IllegalStateException("实体的 Identifier 不能直接设置，应通过 EntityProvider 间接持有！实体：" + this.getID());
    }

    /**
     * 设置实体的宽度（世界渲染）
     * */
    public T setWidth (float width) {
        this.width = width;
        return (T) this;
    }

    /**
     * 设置实体的高度（世界渲染）
     * */
    public T setHeight (float height) {
        this.height = height;
        return (T) this;
    }

    /**
     * 获取旋转中心的x坐标，这个中心是相对于贴图渲染起点的（贴图的左下角）
     * */
    public float getOriginX () {
        return this.originX;
    }

    /**
     * 获取旋转中心的y坐标，这个中心是相对于贴图渲染起点的（贴图的左下角）
     * */
    public float getOriginY () {
        return this.originY;
    }

    /**
     * 设置旋转中心的x坐标，这个中心是相对于贴图渲染起点的（贴图的左下角）
     * */
    public T setOriginX (float originX) {
        this.originX = originX;
        return (T) this;
    }

    /**
     * 设置旋转中心的y坐标，这个中心是相对于贴图渲染起点的（贴图的左下角）
     * */
    public T setOriginY (float originY) {
        this.originY = originY;
        return (T) this;
    }

    /**
     * 获取x轴缩放比例
     * */
    public float getScaleX () {
        return this.scaleX;
    }

    /**
     * 获取y轴缩放比例
     * */
    public float getScaleY () {
        return this.scaleY;
    }

    /**
     * 设置x轴缩放比例
     * */
    public T setScaleX (float scaleX) {
        this.scaleX = scaleX;
        return (T) this;
    }

    /**
     * 设置y轴缩放比例
     * */
    public T setScaleY (float scaleY) {
        this.scaleY = scaleY;
        return (T) this;
    }

    /**
     * 实体的属性类
     * */
    public static class Property {
        //属性映射
        private PropertiesDataMap<?, ?, ?> propertiesMap;
        //实体的属性修饰表：原始值 + 当前值
        private AttributesModifier attributesModifier = new AttributesModifier();

        public Property () {
            setPropertiesMap(
                new JsonPropertiesMap()
                    .add(PropertyTypes.CATS, new CatsHolder())
            );
        }

        public <T> T get (PropertyType<T> propertyType) {
            return this.getPropertiesMap().get(propertyType);
        }

        public <T> Entity.Property add (PropertyType<T> propertyType, T value) {
            this.getPropertiesMap().add(propertyType, value);
            return this;
        }

        public CatsHolder getCatsHolder () {
            return this.get(PropertyTypes.CATS);
        }

        public Entity.Property setCatsHolder (CatsHolder catsHolder) {
            this.add(PropertyTypes.CATS, catsHolder);
            return this;
        }

        public PropertiesDataMap<?, ?, ?> getPropertiesMap () {
            return this.propertiesMap;
        }

        public Entity.Property setPropertiesMap (PropertiesDataMap<?, ?, ?> propertiesMap) {
            this.propertiesMap = propertiesMap;
            return this;
        }

        public AttributesModifier getAttributesModifier () {
            return this.attributesModifier;
        }

        public Entity.Property setAttributesModifier (AttributesModifier attributesModifier) {
            this.attributesModifier = attributesModifier;
            return this;
        }
    }
}
