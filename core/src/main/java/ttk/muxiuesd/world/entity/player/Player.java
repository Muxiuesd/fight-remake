package ttk.muxiuesd.world.entity.player;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector4;
import game.muxiuesd.bedrockcore.util.CameraUtil;
import game.muxiuesd.bedrockcore.serialization.Codec;
import game.muxiuesd.bedrockcore.util.Log;
import game.muxiuesd.bedrockcore.util.TaskTimer;
import ttk.muxiuesd.key.InputBinding;
import ttk.muxiuesd.registry.Pools;
import ttk.muxiuesd.render.camera.PlayerCamera;
import ttk.muxiuesd.serialization.codecs.builders.EntityCodecBuilder;
import ttk.muxiuesd.serialization.codecs.builders.LivingEntityCodecBuilder;
import ttk.muxiuesd.util.Direction;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.EntityType;
import ttk.muxiuesd.world.entity.ItemEntity;
import ttk.muxiuesd.world.entity.abs.LivingEntity;
import ttk.muxiuesd.world.item.ItemStack;

/**
 * 玩家
 */
public class Player extends LivingEntity<Player> {
    public static final int BACKPACK_SIZE = 36;
    public static final float MOVE_SPEED = 5.5f;
    //碰撞箱起点（前两个值）和终点（后两个值）的偏移
    public static final Vector4 HITBOX_OFFSET = new Vector4(0.1f, 0.1f, -0.1f, -0.1f);

    /**
     * 玩家的现代化编解码器
     * <p>
     * 在活物实体的字段之上额外序列化游戏模式；
     * 旧存档没有 gameMode 字段时按生存模式处理
     */
    public static final Codec<Player> CODEC = LivingEntityCodecBuilder.<Player>create()
        .optionalField("gameMode", Player::getGameMode, Player::setGameMode,
            GameMode.CODEC, () -> GameMode.SURVIVAL)
        .factory(EntityCodecBuilder::createEntity);


    public TaskTimer defendCDTimer; //防御状态冷却计时器
    public TaskTimer defendDurationTimer; //防御状态持续计时器
    public boolean isDefend = false;
    private float defenseRadius = 1.23f; //防御半径
    private boolean isUsingItem = false;
    private GameMode gameMode = GameMode.SURVIVAL; //游戏模式

    public Player (World world, EntityType<? super Player> entityType) {
        this(world, entityType, 20, 20);
    }
    public Player(World world, EntityType<? super Player> entityType, float maxHealth, float curHealth) {
        super(world, entityType, maxHealth, curHealth, BACKPACK_SIZE);
        renderHandItem = true;
        setSpeed(MOVE_SPEED);
        setMoveAcceleration(60f);

        this.defendCDTimer = Pools.TASK_TIMER.obtain()
            .setMaxSpan(2f)
            .setCurSpan(0f)
            .setTask(() -> this.isDefend = true);
        this.defendDurationTimer = Pools.TASK_TIMER.obtain()
            .setMaxSpan(0.3f)
            .setCurSpan(0f)
            .setTask(() ->  {
                //到时间了就取消防御状态
                this.isDefend = false;
            });
        fastAddBodyHitBox();

        Log.print(this.getClass().getName(),"Player 初始化完成");
    }

    @Override
    public void update(float delta) {
        //仅保留表现层更新，逻辑在tick里完成
        super.update(delta);
    }

    @Override
    public void tick (World world, float delta) {
        super.tick(world, delta);
        if (!this.isDefend) {
            //不在防御状态就计时
            this.defendCDTimer.update(delta);
        } else {
            //防御状态下
            if (this.defendDurationTimer.isReady()) {
            }else {
                //没到时间就继续计时
                this.defendDurationTimer.update(delta);
            }
        }
    }


    @Override
    public ItemEntity dropItem (int index, int amount) {
        ItemEntity itemEntity = super.dropItem(index, amount);
        if (itemEntity != null) {
            Vector2 mwp = Util.getMouseWorldPosition();
            float distance = Util.getDistance(getX(), getY(), mwp.x, mwp.y);
            float v = Math.min(distance, 4f);
            itemEntity.setVelocity(getDirection(), v);
        }

        return itemEntity;
    }

    /**
     * 指定丢弃的物品堆叠
     * @return 返回生成的物品实体（已自动添加进世界）
     * */
    public ItemEntity dropItem (ItemStack stack) {
        Vector2 mwp = Util.getMouseWorldPosition();
        float distance = Util.getDistance(getX(), getY(), mwp.x, mwp.y);
        float v = Math.min(distance, 4f);

        return spawnItemEntity(stack).setVelocity(getDirection(), v);
    }

    /**
     * 玩家的快速添加身体碰撞箱方法
     * */
    @Override
    public Player fastAddBodyHitBox () {
        float halfWidth = this.getWidth() / 2f;
        float halfHeight = this.getHeight() / 2f;
        //加上偏移量
        this.addRectHitBox(
            HITBOX_BODY,
            - halfWidth + HITBOX_OFFSET.x,
            - halfHeight + HITBOX_OFFSET.y,
            halfWidth + HITBOX_OFFSET.z,
            halfHeight + HITBOX_OFFSET.w
        );

        return this;
    }

    /**
     * 玩家实体的方向是玩家鼠标指向的方向
     * */
    @Override
    public Direction getDirection () {
        if (!InputBinding.isTicking()) {
            //渲染/表现阶段：以插值后的渲染位置为起点，用当前帧相机下的鼠标世界坐标瞄准。
            //不能用帧首采样的鼠标坐标与旧相机，否则相机移动时方向会逐帧偏移而抖动
            Vector2 renderCenter = new Vector2(getRenderX(), getRenderY());
            Vector2 mouseWorld = CameraUtil.getMousePosForCamera(PlayerCamera.INSTANCE.getCamera());
            return new Direction(renderCenter, mouseWorld);
        }
        //tick 逻辑阶段：以逻辑位置为起点瞄准本 tick 采样到的鼠标世界坐标
        return Util.getDirection(getCenterPos());
    }

    public boolean isUsingItem () {
        return this.isUsingItem;
    }

    public Player setUsingItem (boolean usingItem) {
        this.isUsingItem = usingItem;
        return this;
    }

    public GameMode getGameMode () {
        return this.gameMode;
    }

    public Player setGameMode (GameMode gameMode) {
        this.gameMode = gameMode == null ? GameMode.SURVIVAL : gameMode;
        return this;
    }

    public boolean isCreative () {
        return this.gameMode == GameMode.CREATIVE;
    }

    /**
     * 创造模式玩家不受任何外部伤害
     */
    @Override
    public boolean canBeDamaged () {
        return !this.isCreative();
    }

    @Override
    public void dispose () {
        super.dispose();
        //回收防御相关计时器
        Pools.TASK_TIMER.free(this.defendCDTimer);
        Pools.TASK_TIMER.free(this.defendDurationTimer);
    }
}
