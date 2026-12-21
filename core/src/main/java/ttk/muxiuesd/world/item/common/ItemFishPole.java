package ttk.muxiuesd.world.item.common;

import com.badlogic.gdx.math.Vector2;
import ttk.muxiuesd.interfaces.world.item.IItemStackBehaviour;
import ttk.muxiuesd.registry.Entities;
import ttk.muxiuesd.registry.FishingLootTables;
import ttk.muxiuesd.registry.ItemStackBehaviours;
import ttk.muxiuesd.registry.PropertyTypes;
import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.system.EntitySystem;
import ttk.muxiuesd.system.ParticleSystem;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.block.abs.Block;
import ttk.muxiuesd.world.block.instance.BlockWater;
import ttk.muxiuesd.world.entity.abs.LivingEntity;
import ttk.muxiuesd.world.entity.common.EntityFishingHook;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.item.ItemStack;
import ttk.muxiuesd.world.item.abs.Item;

/**
 * 钓鱼竿
 * <p>
 * 能抛出的钓鱼钩
 * */
public class ItemFishPole extends Item {
    public float castSpeed = 10f;
    public float pullSpeed = castSpeed * 2;

    public ItemFishPole () {
        super(new Property().setMaxCount(1)
                .add(PropertyTypes.ITEM_WITH_ENTITY, null)
                .add(PropertyTypes.FISHING_POLE_USING, false)
                //鱼竿是功能型物品：手持时左键不破坏世界（左键是"抛竿/收杆"）
                .add(PropertyTypes.ITEM_FUNCTIONAL, true));
    }

    @Override
    public boolean use (ItemStack itemStack, World world, LivingEntity<?> user) {
        EntityFishingHook hook = this.getHook(itemStack);

        if (hook == null) {
            //清理可能残留的标志（没有鱼钩时不应还在“使用中”）
            if (this.onUsing(itemStack) || itemStack.onUsing()) {
                this.clearHookState(itemStack, null);
            }
            //抛出鱼钩
            EntityFishingHook fishingHook = Entities.FISHING_HOOK.create(world);
            fishingHook.setPosition(user.getPosition());
            fishingHook.setOnGround(false);
            fishingHook.setOwner(user)
                .setPole(itemStack)
                .setThrowDirection(Util.getDirection(user.getCenterPos()))  //以玩家位置为起点瞄准鼠标
                .setChunkSystem(world.getSystem(ChunkSystem.class))
                .setParticleSystem(world.getSystem(ParticleSystem.class));
            EntitySystem es = world.getSystem(EntitySystem.class);
            es.add(fishingHook);
            fishingHook.setEntitySystem(es);
            this.throwHook(itemStack, world, fishingHook);
            //抛出鱼钩，播放音效并报告成功（物品默认的 use 不播音效也不报成功）
            this.playUseSound(world, user);
            return true;
        }

        //鱼钩实体失效（持有者死亡/实体已被移除等）：清理状态
        if (!this.isHookValid(hook)) {
            this.removeHook(itemStack);
            return false;
        }

        //还在抛竿或者收杆途中，使用失败
        if (hook.isReturning() || hook.onCasting()) return false;

        //等待收杆：鱼钩静止，可以收起
        Vector2 hookPos = hook.getCenterPos();
        ChunkSystem cs = world.getSystem(ChunkSystem.class);
        Block block = cs.getBlock(hookPos.x, hookPos.y);
        if (block instanceof BlockWater) {
            //需要鱼钩在水中才能钓到鱼
            //生成钓鱼战利品：查注册的钓鱼表，掉落物从鱼钩位置朝使用者飞
            FishingLootTables.generate(
                world, user, itemStack,
                hookPos, hook.getOwner().getCenterPos(), this.pullSpeed, 100
            );
        }

        this.pullHook(itemStack);
        //收杆，播放音效并报告成功
        this.playUseSound(world, user);
        return true;
    }

    @Override
    public void putDown (ItemStack itemStack, World world, LivingEntity<?> holder) {
        //放下钓鱼竿也马上让鱼钩消失，并清理鱼竿状态
        this.removeHook(itemStack);
    }

    @Override
    public void beDropped (ItemStack itemStack, World world, LivingEntity<?> dropper) {
        //钓鱼的时候被丢出来，则直接让鱼钩消失，并清理鱼竿状态
        this.removeHook(itemStack);
    }

    @Override
    public void update (float delta, ItemStack itemStack) {
        if (itemStack == null || itemStack.isVoid()) return;
        //有鱼钩记录就继续管理（包括抛竿中、等待收杆、收回中；收回开始后 FISHING_POLE_USING 已为 false）
        EntityFishingHook hook = this.getHook(itemStack);
        if (hook == null) {
            if (this.onUsing(itemStack) || itemStack.onUsing()) {
                this.clearHookState(itemStack, null);
            }
            return;
        }

        if (!this.isHookValid(hook)) {
            this.removeHook(itemStack);
            return;
        }

        if (Util.getDistance(hook, hook.getOwner()) > 16f) {
            //鱼钩与使用者距离太远直接消失
            this.removeHook(itemStack);
        }
    }

    /**
     * 鱼钩是否仍然有效：持有者存在且未死亡，鱼钩仍在实体系统内（含待加入队列）
     * */
    private boolean isHookValid (EntityFishingHook hook) {
        LivingEntity<?> owner = hook.getOwner();
        EntitySystem es = hook.getEntitySystem();
        if (owner == null || owner.isDeath() || es == null) return false;
        return es.getEntities().contains(hook, true)
            || es.getPendingAddEntities().contains(hook, true);
    }

    /**
     * 从堆叠属性中取出鱼钩实体
     * */
    private EntityFishingHook getHook (ItemStack itemStack) {
        if (itemStack == null || itemStack.isVoid() || itemStack.getProperty() == null) return null;
        Object withEntity = itemStack.getProperty().get(PropertyTypes.ITEM_WITH_ENTITY);
        return withEntity instanceof EntityFishingHook hook ? hook : null;
    }

    /**
     * 外部（移除/丢弃）让鱼钩消失并清理状态
     * */
    public void removeHook (ItemStack itemStack) {
        EntityFishingHook hook = this.getHook(itemStack);
        //先清鱼竿状态再移除实体，避免回调重入
        this.clearHookState(itemStack, hook);
        if (hook != null) hook.removeSelf();
    }

    /**
     * 由鱼钩实体回调：鱼钩正常回到手中或终止时清理鱼竿状态
     * */
    public void onHookFinished (ItemStack itemStack, EntityFishingHook hook) {
        this.clearHookState(itemStack, hook);
    }

    /**
     * 统一清理鱼竿三项状态：ITEM_WITH_ENTITY / ITEM_ON_USING / FISHING_POLE_USING
     * @param expectedHook 非空时只在当前记录的鱼钩就是该鱼钩时才清理（避免旧鱼钩回调误清新鱼钩）
     * */
    private void clearHookState (ItemStack itemStack, EntityFishingHook expectedHook) {
        Item.Property property = itemStack.getProperty();
        Object current = property.get(PropertyTypes.ITEM_WITH_ENTITY);
        if (expectedHook != null && current != expectedHook) return;
        property.add(PropertyTypes.ITEM_WITH_ENTITY, null);
        property.add(PropertyTypes.ITEM_ON_USING, false);
        property.add(PropertyTypes.FISHING_POLE_USING, false);
    }

    /**
     * 抛出鱼钩
     * */
    public void throwHook (ItemStack itemStack, World world, EntityFishingHook fishingHook) {
        LivingEntity<?> owner = fishingHook.getOwner();
        if (owner instanceof Player player) {
            //玩家抛竿
            Vector2 ownerPos = player.getCenterPos();
            Vector2 mwp = Util.getMouseWorldPosition();
            float distance = Util.getDistance(ownerPos.x, ownerPos.y, mwp.x, mwp.y);
            fishingHook.setSpeed(Math.min(distance, this.castSpeed));
        }else {
            //TODO 其他生物抛竿的抛竿方向，速度方向
            fishingHook.setSpeed(this.castSpeed);

        }

        //添加鱼钩实体
        itemStack.getProperty().add(PropertyTypes.ITEM_WITH_ENTITY, fishingHook);
        itemStack.getProperty().add(PropertyTypes.ITEM_ON_USING, true);
        itemStack.getProperty().add(PropertyTypes.FISHING_POLE_USING, true);
    }

    /**
     * 收起鱼钩：开始收回并立即移除鱼钩碰撞箱
     * */
    public void pullHook (ItemStack itemStack) {
        EntityFishingHook hook = this.getHook(itemStack);
        if (hook == null) {
            this.clearHookState(itemStack, null);
            return;
        }
        hook.startReturning();
        hook.setSpeed(this.pullSpeed);
        //开始收回先清除抛竿中标志；ITEM_ON_USING 等鱼钩真正回到手中/终止时再清
        itemStack.getProperty().add(PropertyTypes.FISHING_POLE_USING, false);
    }

    /**
     * 检查鱼竿物品是否正在使用
     * */
    public boolean onUsing (ItemStack itemStack) {
        return itemStack.getProperty().get(PropertyTypes.FISHING_POLE_USING);
    }

    @Override
    public IItemStackBehaviour getBehaviour () {
        return ItemStackBehaviours.COMMON;
    }
}
