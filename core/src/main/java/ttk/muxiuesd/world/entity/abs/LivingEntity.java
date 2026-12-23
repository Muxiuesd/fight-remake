package ttk.muxiuesd.world.entity.abs;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import game.muxiuesd.bedrockcore.serialization.Codec;
import game.muxiuesd.bedrockcore.util.TaskTimer;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.audio.SoundGroup;
import ttk.muxiuesd.interfaces.world.entity.state.LivingEntityState;
import ttk.muxiuesd.registry.Pools;
import ttk.muxiuesd.registry.PropertyTypes;
import ttk.muxiuesd.registry.Sounds;
import ttk.muxiuesd.serialization.codecs.builders.EntityCodecBuilder;
import ttk.muxiuesd.serialization.codecs.builders.LivingEntityCodecBuilder;
import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.system.EntitySystem;
import ttk.muxiuesd.util.Direction;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.block.abs.Block;
import ttk.muxiuesd.world.block.instance.BlockAir;
import ttk.muxiuesd.world.block.instance.BlockWater;
import ttk.muxiuesd.world.cat.CatInt;
import ttk.muxiuesd.world.cat.CatsHolder;
import ttk.muxiuesd.world.entity.Backpack;
import ttk.muxiuesd.world.entity.EntityType;
import ttk.muxiuesd.world.entity.ItemEntity;
import ttk.muxiuesd.world.entity.genfactory.ItemEntityGetter;
import ttk.muxiuesd.world.item.ItemPickUpState;
import ttk.muxiuesd.world.item.ItemStack;

import java.util.LinkedHashMap;

/**
 * 活物实体
 * <p>
 * 有生命值、能持有、使用物品、有状态效果，有各种行为
 * */
public abstract class LivingEntity<T extends LivingEntity<T>> extends Entity<T> {
    public static final Vector2 DEFAULT_SIZE = new Vector2(1f, 1f);
    public static final float ATTACK_SPAN = 0.03f;   //受攻击状态维持时间
    public static final float SWING_HAND_TIME = 0.2f; //挥手一次所用的时间
    public static final float KNOCKBACK_DURATION = 0.4f;  //击退持续时间
    private static final float WALK_STEP_DISTANCE = 2f;   //每走约多少格播放一次脚步音
    private static final float MIN_WALK_SPEED = 0.03f;    //低于该实际速度视为没有行走（按 delta 折算为每 tick 位移）

    /**
     * 装备背包的容量（装备容器有几个格）
     * <p>
     * 与"注册了多少种装备类型"无关，两者没有强关联：
     * 容量是装备容器自身的尺寸，装备类型是物品种类。
     * 它也与装备槽位的数量无关——槽位由写 UI 的人在装备面板里决定。
     * */
    public static final int DEFAULT_EQUIPMENT_BACKPACK_SIZE = 4;

    /**
     * 活物实体的现代化编解码器
     * <p>
     * 解码时通过实体注册表创建实例（会创建出正确的实体类），
     * 编码时编码基础实体与活物实体的全部字段
     */
    public static final Codec<LivingEntity<?>> CODEC = LivingEntityCodecBuilder.<LivingEntity<?>>create()
        .factory(EntityCodecBuilder::createEntity);

    private LinkedHashMap<String, LivingEntityState<T>> states; //状态机
    private LivingEntityState<T> curState;                      //当前状态
    private LinkedHashMap<StatusEffect, StatusEffect.Data> effects;    //实体的状态效果
    private TaskTimer effectPreSecondTimer;

    private boolean attacked;               //是否收到攻击的状态
    private TaskTimer attackedTimer;        //被攻击状态持续的计时器
    public Backpack backpack;               //储存物品的背包容器
    private Backpack equipmentBackpack;     //持有装备的背包容器
    public boolean renderHandItem = false;  //是否渲染手部持有的物品（有的实体没有手，持有物品不用渲染出来）
    private int handIndex;                  //手部物品索引
    private TaskTimer swingHandTimer;       //挥手计时器
    private float maxSwingHandDegree;       //最大挥手角度
    private TaskTimer knockbackTimer;       //击退持续时间计时器
    private boolean knockbackActive;        //是否处于击退中（与计时器状态解耦，isReady 的归零副作用不影响击退判定）
    private float walkSoundProgress = 1f;    //距下一次脚步音的累计进度，达到 1 播放后归零，1 表示可立即播放

    public LivingEntity (World world, EntityType<?> entityType) {
        this(world, entityType, 10, 10);
    }
    public LivingEntity(World world, EntityType<?> entityType, float maxHealth, float curHealth) {
        this(world, entityType, maxHealth, curHealth, 16);
    }
    public LivingEntity(World world, EntityType<?> entityType, float maxHealth, float curHealth, int backpackSize) {
        super(world, entityType);
        setSize(DEFAULT_SIZE);
        this.states = new LinkedHashMap<>();
        this.effects = new LinkedHashMap<>();
        this.effectPreSecondTimer = Pools.TASK_TIMER.obtain()
            .setMaxSpan(1f)
            .setCurSpan(0)
            .setTask(() -> {
                    this.getEffects().forEach((statusEffect, data) -> {
                        statusEffect.applyEffectPreSecond(this, data.getLevel());
                    });
                }
            );

        this.setMaxHealth(maxHealth);
        this.setCurHealth(curHealth);
        this.attacked = false;
        this.attackedTimer = Pools.TASK_TIMER.obtain()
            .setMaxSpan(ATTACK_SPAN)
            .setCurSpan(0)
            .setTask(() -> this.attacked = false);
        this.backpack = new Backpack(backpackSize);
        //装备背包容量是独立的容器尺寸，不由注册的装备类型数量决定
        this.equipmentBackpack = new Backpack(DEFAULT_EQUIPMENT_BACKPACK_SIZE);
        this.maxSwingHandDegree = 60f;
        this.knockbackTimer = Pools.TASK_TIMER.obtain().setMaxSpan(KNOCKBACK_DURATION).setCurSpan(0);
        this.knockbackActive = false;
    }

    @Override
    public void readCatData (CatsHolder holder) {
        super.readCatData(holder);
        this.setHandIndex(holder.getInt("handIndex", 0));
    }

    @Override
    public void writeCatData (CatsHolder holder) {
        super.writeCatData(holder);
        holder.put("handIndex", new CatInt(this.handIndex));
    }

    /**
     * 活物实体的更新方法，涉及计时器、状态等的更新，不涉及坐标更新
     * */
    @Override
    public void update (float delta) {
        super.update(delta);

        if (this.swingHandTimer != null) {
            this.swingHandTimer.update(delta);
            this.swingHandTimer.isReady();
        }
    }

    /**
     * 逻辑帧更新：状态机的决策部分
     * <p>
     * {@link #update} 负责表现、计时器、攻击判定这些每帧的事；
     * 这里只把"选目标、换状态"放到固定节拍上，帧率再高也不会多决策几次
     * */
    @Override
    public void tick (World world, float delta) {
        super.tick(world, delta);

        //击退计时（放在状态机之前：击退结束时本 tick 立即恢复状态机）
        //速度衰减不在这里做，交给 EntitySystem.settleEntitySpeed 按无意图/摩擦规则统一处理
        this.updateKnockbackTimer(delta);

        //状态效果持续时间按逻辑帧结算
        this.updateStatusEffect(delta);

        //物品使用计时、状态效果每秒触发、受击状态都按逻辑帧推进
        this.getBackpack().update(delta);
        this.attackedTimer.update(delta);
        this.attackedTimer.isReady();
        this.effectPreSecondTimer.update(delta);
        this.effectPreSecondTimer.isReady();

        //状态效果按逻辑帧结算：tick 跑几次就结算几次，与帧率无关（毒、治疗都靠它）
        this.effects.forEach((statusEffect, data) -> statusEffect.applyEffectTick(this, data.getLevel()));

        //处理当前状态（击退中暂停状态机，避免 AI 意图覆盖击退速度）
        if (!this.isKnockback() && this.getCurState() != null) {
            this.getCurState().handle(world, (T) this, delta);
            this.getCurState().tick(world, (T) this, delta);
        }
    }

    /**
     * 推进击退计时器
     * <p>
     * 击退的速度衰减不在这里做：击退中的实体在 EntitySystem.settleEntitySpeed
     * 里按"无意图"规则衰减并吃脚下方块摩擦，所以击退距离由地面材质决定。
     * 这里只负责在时长走完、或者速度已经被摩擦削到静止时解除击退，
     * 把速度控制权还给状态机/玩家输入
     */
    private void updateKnockbackTimer (float delta) {
        if (!this.knockbackActive) return;
        this.knockbackTimer.update(delta);
        //速度已经归零：提前解除，避免高摩擦地面上"人已经停住、操作还被锁着"
        if (this.knockbackTimer.isReady() || this.getCurSpeed() < EntitySystem.MIN_SPEED) {
            //isReady 到时间会自动归零，供下次击退重新计时
            this.knockbackActive = false;
        }
    }

    /**
     * 活物默认无驱动减速系数：每 1/20 秒速度保留一半（旧存档无该属性时也回退到此值）
     * */
    @Override
    protected float getDefaultMoveDeceleration () {
        return 0.5f;
    }

    /**
     * 受到击退：方向从攻击者指向被攻击者，力度由冲击力决定
     * <p>
     * 只在这里设置一次速度（冲量），衰减交给摩擦系统；
     * 击退期间自身意图（状态机/玩家输入）暂停，击退结束后恢复
     */
    public T knockback (Entity<?> source, float force) {
        if (force <= 0f || this.isDeath()) return (T) this;
        Direction direction = new Direction(this.getX() - source.getX(), this.getY() - source.getY());
        float speed = force;
        //击退距离取决于脚下方块摩擦：贴地时初速度先乘 (1 - 中心处方块摩擦)，
        //之后与普通速度走同一套无驱动衰减与速度上限
        if (this.isOnGround()) {
            ChunkSystem cs = this.getEntitySystem().getWorld().getSystem(ChunkSystem.class);
            Vector2 center = this.getCenterPos();
            Block block = cs.getBlock(center.x, center.y);
            if (block != null) speed *= Math.max(0f, 1f - block.getProperty().getFriction());
        }
        this.setVelocity(direction, speed);
        this.knockbackTimer.setCurSpan(0f);
        this.knockbackActive = true;
        return (T) this;
    }

    /**
     * 实体是否处于击退中
     * <p>
     * 击退中暂停自身意图（状态机/玩家输入），速度由击退物理与摩擦系统控制
     */
    @Override
    public boolean isKnockback () {
        return this.knockbackActive;
    }

    /**
     * 更新行走音效
     * <p>
     * 由 {@link ttk.muxiuesd.system.GroundEntityCollisionSystem} 在完成本 tick 的位移与碰撞修正后调用：
     * 以相对上一逻辑帧的实际位移作为移动判定（贴墙时净位移为零不会累积），
     * 按实际位移累计进度，累计满一次步距后播放并归零。
     * 依赖 EntitySystem 在 tick 开头同步上一帧位置，且活物实体的行走位移经由碰撞系统完成
     * */
    public void updateWalkSound (float delta) {
        if (this.isDeath() || this.isKnockback()) {
            this.stopWalkSound();
            return;
        }
        float movedX = this.getX() - this.getPrevX();
        float movedY = this.getY() - this.getPrevY();
        float movedDistance = (float) Math.sqrt(movedX * movedX + movedY * movedY);
        if (movedDistance <= MIN_WALK_SPEED * delta) {
            this.stopWalkSound();
            return;
        }
        if (this.walkSoundProgress < 1f) {
            this.walkSoundProgress = Math.min(1f, this.walkSoundProgress + movedDistance / WALK_STEP_DISTANCE);
        }
        if (this.walkSoundProgress < 1f) return;
        SoundGroup walkGroup = this.getWalkSoundGroup();
        if (walkGroup == null) return;
        this.playSound(walkGroup.random());
        this.walkSoundProgress = 0f;
    }

    /**
     * 重置脚步音进度，使实体下次移动时可以立即出声
     * */
    public void stopWalkSound () {
        this.walkSoundProgress = 1f;
    }

    /**
     * 取实体中心所在方块（脚下地表）的走路音效组
     * */
    private SoundGroup getWalkSoundGroup () {
        if (this.getEntitySystem() == null) return null;
        Vector2 center = this.getCenterPos();
        Block block = this.getEntitySystem().getWorld().getSystem(ChunkSystem.class)
            .getBlock(center.x, center.y);
        if (block == null || block instanceof BlockAir || block instanceof BlockWater) return null;
        return block.getProperty().getSounds().getWalkGroup();
    }

    /**
     * 更新状态效果
     * */
    private void updateStatusEffect (float delta) {
        //需要被移除的状态效果
        Array<StatusEffect> remove = new Array<>();
        LinkedHashMap<StatusEffect, StatusEffect.Data> effectMap = this.getEffects();

        for (StatusEffect effect : effectMap.keySet()) {
            StatusEffect.Data data = effectMap.get(effect);
            data.decreaseDuration(delta);
            //检查时间是否归零
            if (data.getDuration() <= 0f) remove.add(effect);
        }

        if (!remove.isEmpty()) {
            //移除
            for (StatusEffect effect : remove) {
                //移除并且执行状态效果的结束应用
                StatusEffect.Data data = effectMap.remove(effect);
                effect.endApplyEffect(this, data.getLevel());
            }
        }
    }

    /**
     * 实体使用手上的物品
     * @return 物品使用成功返回true，使用失败或者手上没有物品可供使用则返回false
     * */
    public boolean useItem (World world) {
        ItemStack itemStack = this.getHandItemStack();
        if (!itemStack.isVoid()) {
            return itemStack.use(world, this);
        }
        return false;
    }

    /**
     * 实体拿着手上的物品对着世界里的某个目标使用（右键交互）
     * @param targetPos 目标位置（通常是鼠标指向的世界坐标）
     * @return 使用成功返回true，使用失败或者手上没有物品可供使用则返回false
     * */
    public boolean useOn (World world, Vector2 targetPos) {
        ItemStack itemStack = this.getHandItemStack();
        if (!itemStack.isVoid()) {
            return itemStack.useOn(world, this, targetPos);
        }
        return false;
    }

    /**
     * 丢弃物品
     * @return 丢弃成功返回丢出来的物品实体，丢弃失败返回null
     * */
    public ItemEntity dropItem (int index, int amount) {
        ItemStack itemStack = this.getBackpack().dropItem(index, amount);
        if (itemStack.isVoid()) return null;

        itemStack.getItem().beDropped(itemStack, getEntitySystem().getWorld(), this);

        playSound(Sounds.ITEM_POP);
        return this.spawnItemEntity(itemStack);
    }

    /**
     * 以实体为基准生成一个物品实体
     * */
    public ItemEntity spawnItemEntity (ItemStack stack) {
        //简单的生成一个物品实体而已
        ItemEntity itemEntity = ItemEntityGetter.get(getEntitySystem(), getCenterPos(), stack);
        //使得物品中心与实体中心对齐
        return itemEntity
            .setOnGround(false)
            .setOnAirTimer(Pools.TASK_TIMER.obtain().setMaxSpan(0.5f).setCurSpan(0)
            .setTask(() -> {
                Pools.TASK_TIMER.free(itemEntity.getOnAirTimer());
                itemEntity.setOnAirTimer(null);
            }));
    }

    /**
     * 捡起物品
     * @param itemStack 被捡起来的物品堆叠
     * @return 若物品被全部捡起返回WHOLE；若数量有变化则是被部分捡起为PARTIAL，反之则为FAILURE
     * */
    public ItemPickUpState pickUpItem (ItemStack itemStack) {
        int oldAmount = itemStack.getAmount();
        ItemStack pickedUpItem = this.getBackpack().pickUpItem(itemStack);
        if (pickedUpItem.isVoid()) {
            return ItemPickUpState.WHOLE;
        }
        if (pickedUpItem.getAmount() != oldAmount) {
            return ItemPickUpState.PARTIAL;
        }
        return ItemPickUpState.FAILURE;
    }

    /**
     * 应用伤害
     * */
    public <S> void applyDamage (DamageType<S, LivingEntity<?>> damageType, S source) {
        //免伤判定（例如创造模式玩家）放在最前面，连受击状态与击退都不触发
        if (!this.canBeDamaged()) return;
        //TODO 各种判定
        damageType.apply(source, this);
        this.setAttacked(true);
        //击退：冲击力越大的伤害源击退越远（0 = 不击退）
        float knockback = damageType.computeKnockback(source);
        if (knockback > 0f && !this.isDeath() && source instanceof Entity<?> sourceEntity) {
            this.knockback(sourceEntity, knockback);
        }
    }

    /**
     * 当前是否可以受到伤害
     * <p>
     * 默认可以；具体实体（如创造模式玩家）可覆写为不免伤
     */
    public boolean canBeDamaged () {
        return true;
    }

    public boolean isDeath () {
        return this.getCurHealth() <= 0;
    }

    /**
     * 活物实体死亡执行
     * */
    public void onDeath (World world) {
        //死亡默认掉落所有物品
        Backpack bp = this.getBackpack();
        for (int i = 0; i < bp.getSize(); i++) {
            ItemStack itemStack = bp.getItemStack(i);
            if (itemStack.isVoid()) continue;

            //赋予随机方向的速度
            float radian = MathUtils.random() * MathUtils.PI2;
            float speed = MathUtils.random(1.3f, 2f);
            float velX = MathUtils.cos(radian);
            float velY = MathUtils.sin(radian);

            ItemEntity itemEntity = this.dropItem(i, itemStack.getAmount());
            if (itemEntity != null) {

                itemEntity
                    //实体死亡掉落的物品堆叠可以被立即捡起
                    .setLivingTime(Fight.ITEM_ENTITY_PICKUP_SPAN.getValue())
                    .setVelocity(new Vector2(velX, velY), speed);
            }
        }
    }

    /**
     * 判断是否手上持有物品
     * */
    public boolean handIsEmpty () {
        ItemStack handItemStack = this.getHandItemStack();
        return handItemStack.isVoid() || handItemStack.getAmount() == 0;
    }

    public ItemStack getHandItemStack () {
        return this.getBackpack().getItemStack(this.handIndex);
    }

    public T setHandItemStack (ItemStack itemStack) {
        this.getBackpack().setItemStack(this.getHandIndex(), itemStack);
        return (T) this;
    }

    public int getHandIndex () {
        return this.handIndex;
    }

    public void setHandIndex (int handIndex) {
        if (handIndex >= 0 && handIndex < this.getBackpack().getSize()) {
            if (this.handIndex != handIndex) {
                //正在使用中的物品不可切换（静默拦截）：
                //当前手持物品若在使用（ITEM_ON_USING 为 true，或 useTimer 冷却未结束）则不允许切换
                ItemStack curHand = this.getHandItemStack();
                if (!curHand.isVoid() && curHand.isUsing()) return;

                //放下先前的物品堆叠
                ItemStack handItemStack = this.getHandItemStack();
                //实体系统为空说明实体还未加入世界（例如解码读取数据时），不需要放下物品
                if (!handItemStack.isVoid() && this.getEntitySystem() != null) {
                    handItemStack.putDown(this.getEntitySystem().getWorld(), this);
                }
                this.handIndex = handIndex;
            }
        }
    }

    public T swingHand () {
        return this.swingHand(SWING_HAND_TIME);
    }

    /**
     * 挥手
     **/
    public T swingHand (float swingTime) {
        if (this.swingHandTimer == null) {
            //this.swingHandTimer = new TaskTimer(swingTime, 0, () -> this.swingHandTimer = null);
            this.swingHandTimer = Pools.TASK_TIMER.obtain()
                .setMaxSpan(swingTime)
                .setCurSpan(0)
                .setTask(() -> {
                    Pools.TASK_TIMER.free(this.swingHandTimer);
                    this.swingHandTimer = null;
                });
        }
        return (T) this;
    }

    /**
     * 如果在挥手状态，获取挥手角度
     * */
    public float getSwingHandDegreeOffset () {
        if (this.swingHandTimer == null) return 0f;

        float v = MathUtils.PI2 / this.swingHandTimer.getMaxSpan() * this.swingHandTimer.getCurSpan();
        return this.getMaxSwingHandDegree() * MathUtils.sin(v);
    }

    /**
     * 获取当前实体的朝向，没有特殊修改那就是以实体的速度方向为朝向。
     * */
    public Direction getDirection () {
        return new Direction(getVelX(), getVelY());
    }

    /**
     * 减少一定的血量
     * */
    public T decreaseHealth (float value) {
        this.setCurHealth(Math.max(this.getCurHealth() - value, 0f));
        return (T) this;
    }

    /**
     * 增加一定的血量
     * */
    public T increaseHealth (float value) {
        float after = this.getCurHealth() + value;
        this.setCurHealth(Math.min(after, this.getMaxHealth()));
        return (T) this;
    }

    /**
     * 获取最大血量（属性表里的原始值）
     * */
    public float getMaxHealth () {
        return this.getAttributesModifier().getBase(PropertyTypes.ENTITY_HEALTH, 10f);
    }

    public T setMaxHealth (float maxHealth) {
        //原始值就是最大血量；写原始值会把当前值一并重置成它，所以先把当前血量记下来
        float curHealth = this.getCurHealth();
        this.getAttributesModifier().setBase(PropertyTypes.ENTITY_HEALTH, maxHealth);
        //上限被调低时当前血量压到新上限，调高时保持原血量
        this.setCurHealth(Math.min(curHealth, maxHealth));
        return (T) this;
    }

    /**
     * 获取当前血量（属性表里的当前值，受伤/治疗改的就是它）
     * */
    public float getCurHealth () {
        //当前值没登记过就按满血算
        return this.getAttributesModifier().getOrDefault(PropertyTypes.ENTITY_HEALTH, this.getMaxHealth());
    }

    public T setCurHealth (float curHealth) {
        //只改当前值，绝不动原始值，否则受伤会把最大血量一起改掉
        this.getAttributesModifier().set(PropertyTypes.ENTITY_HEALTH, MathUtils.clamp(curHealth, 0f, this.getMaxHealth()));
        return (T) this;
    }

    /**
     * 查询是否在受攻击状态
     * */
    public boolean isAttacked () {
        return this.attacked;
    }

    /**
     * 设置是否在受攻击状态
     * */
    public T setAttacked (boolean attacked) {
        if (attacked) {
            this.attackedTimer.setCurSpan(0f);
        }else {
            this.attackedTimer.setCurSpan(ATTACK_SPAN);
        }
        this.attacked = attacked;
        return (T) this;
    }


    public float getMaxSwingHandDegree () {
        return this.maxSwingHandDegree;
    }

    /**
     * 添加一堆物品进实体的背包
     * <p>
     * 不保证能把所有传入的物品堆叠都添加进去
     * @param stacks 要添加的物品堆叠
     * */
    public T addItemsToBackpack (ItemStack... stacks) {
        Backpack bp = this.getBackpack();
        for (ItemStack stack : stacks) {
            if (bp.isFull(stack)) continue;
            bp.addItem(stack);
        }
        return (T) this;
    }

    /**
     * 获取物品背包容器
     * */
    public Backpack getBackpack () {
        return this.backpack;
    }

    /**
     * 设置背包容器
     * */
    public T setBackpack (Backpack backpack) {
        if (backpack != null) this.backpack = backpack;
        return (T) this;
    }

    /**
     * 获取装备背包容器
     * */
    public Backpack getEquipmentBackpack () {
        return this.equipmentBackpack;
    }

    public T setEquipmentBackpack (Backpack equipmentBackpack) {
        if (equipmentBackpack != null) this.equipmentBackpack = equipmentBackpack;
        return (T) this;
    }

    /**
     * 根据id来切换状态
     * */
    public void setState (String id) {
        LinkedHashMap<String, LivingEntityState<T>> states = this.getStates();
        LivingEntityState<T> state = states.get(id);
        //未注册的状态不切换，防止 curState 为 null 时 start() NPE
        if (state == null) {
            game.muxiuesd.bedrockcore.util.Log.error(this.getClass().getName(),
                "实体：" + this.getID() + " 不存在id为：" + id + " 的状态！！！");
            return;
        }
        this.setCurState(state);
    }

    public T addState (String id, LivingEntityState<T> state) {
        getStates().put(id, state);
        return (T) this;
    }

    /**
     * 获取所有状态
     * */
    public LinkedHashMap<String, LivingEntityState<T>> getStates () {
        return this.states;
    }

    /**
     * 获取当前的状态
     * */
    public LivingEntityState<T> getCurState () {
        return this.curState;
    }

    public LivingEntity<T> setCurState (LivingEntityState<T> curState) {
        //确保不会空
        if (getEntitySystem() != null && curState != null) {
            World world = getEntitySystem().getWorld();
            if (this.getCurState() != null) this.curState.end(world, (T) this);
            this.curState = curState;
            this.curState.start(world, (T) this);
        }
        return this;
    }

    /**
     * 设置一种状态效果
     * */
    public T setEffect (StatusEffect effect, float duration, int level) {
        LinkedHashMap<StatusEffect, StatusEffect.Data> effectsMap = this.getEffects();
        //已经存在效果
        if (effectsMap.containsKey(effect)) {
            //覆盖（刻意设计：不比较等级和时长，后来的直接覆盖前面的）
            effectsMap.get(effect)
                .setDuration(duration)
                .setLevel(level);
            //开始应用效果
            effect.beginApplyEffect(this, level);
        }else {
            //没这个效果就直接添加
            this.addEffect(effect, duration, level);
        }

        return (T) this;
    }

    /**
     * 获取实体当前所有的状态效果
     * */
    public LinkedHashMap<StatusEffect, StatusEffect.Data> getEffects () {
        return this.effects;
    }

    public T setEffects (LinkedHashMap<StatusEffect, StatusEffect.Data> effectsMap) {
        this.effects = effectsMap;
        //读档恢复：存档里只有效果的时长与等级，属性上被改写过的值要按它们重新应用一次
        effectsMap.forEach((effect, data) -> effect.beginApplyEffect(this, data.getLevel()));
        //效果可能抬高了生命上限，当前血量不该超过上限
        if (this.getCurHealth() > this.getMaxHealth()) this.setCurHealth(this.getMaxHealth());
        return (T) this;
    }

    /**
     * 添加这个状态效果
     * */
    private void addEffect (StatusEffect effect, float duration, int level) {
        this.getEffects().put(effect, new StatusEffect.Data(duration, level));
        //开始应用效果
        effect.beginApplyEffect(this, level);
    }

    @Override
    public void dispose () {
        super.dispose();
        //回收计时器
        Pools.TASK_TIMER.free(this.attackedTimer);
        Pools.TASK_TIMER.free(this.effectPreSecondTimer);
        Pools.TASK_TIMER.free(this.knockbackTimer);

        this.attackedTimer = null;
        this.effectPreSecondTimer = null;
        this.knockbackTimer = null;

        if (this.swingHandTimer != null) {
            Pools.TASK_TIMER.free(this.swingHandTimer);
            this.swingHandTimer = null;
        }
    }
}
