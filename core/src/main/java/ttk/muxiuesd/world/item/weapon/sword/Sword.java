package ttk.muxiuesd.world.item.weapon.sword;

import com.badlogic.gdx.utils.Array;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.audio.AudioHolder;
import ttk.muxiuesd.event.EventBus;
import ttk.muxiuesd.event.EventTypes;
import ttk.muxiuesd.event.poster.EventPosterEntityHurt;
import ttk.muxiuesd.interfaces.world.item.IItemStackBehaviour;
import ttk.muxiuesd.registry.*;
import ttk.muxiuesd.system.EntitySystem;
import ttk.muxiuesd.system.SoundSystem;
import ttk.muxiuesd.ui.text.Text;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.abs.Enemy;
import ttk.muxiuesd.world.entity.abs.LivingEntity;
import ttk.muxiuesd.world.item.ItemStack;
import ttk.muxiuesd.world.item.abs.Weapon;

/**
 * 剑一类的近战武器
 * */
public class Sword extends Weapon {
    /**
     * 新建一个默认的近战武器的属性
     */
    public static Property createDefaultProperty() {
        return Weapon.createDefaultProperty()
            .add(PropertyTypes.WEAPON_ATTACK_RANGE, 2.5f)
            .setUseSound(Sounds.ENTITY_SWEEP);
    }

    public Sword (Property property) {
        super(property);
    }

    @Override
    public boolean use (ItemStack itemStack, World world, LivingEntity<?> user) {
        Float range = itemStack.getProperty().get(PropertyTypes.WEAPON_ATTACK_RANGE);
        EntitySystem es = world.getSystem(EntitySystem.class);
        boolean hitAnything = false;   //是否至少命中一个目标（命中才扣耐久，空挥不扣）
        //检测剑的伤害区域内的敌人实体
        Array<Enemy<?>> entities = Util.sectorArea(
            es.getEnemyEntity(),
            user.getCenterPos(), user.getDirection().toVector2(),
            range, 60f
        );
        for (Enemy<?> enemy : entities) {
            //只攻击活跃实体，失活实体的状态保持冻结
            if (es.getIncationEntity().contains(enemy, true)) continue;
            enemy.applyDamage(DamageTypes.SWORD, user);
            //发送事件
            EventBus.post(EventTypes.ENTITY_HURT, new EventPosterEntityHurt(world, user, enemy));
            hitAnything = true;
        }
        //检测剑的伤害区域内的生物实体
        Array<LivingEntity<?>> livingEntities = Util.sectorArea(
            es.getEntityArray(EntityTypes.CREATURE),
            user.getCenterPos(), user.getDirection().toVector2(),
            range, 60f
        );
        for (LivingEntity<?> le : livingEntities) {
            if (es.getIncationEntity().contains(le, true)) continue;
            le.applyDamage(DamageTypes.SWORD, user);
            //发送事件
            EventBus.post(EventTypes.ENTITY_HURT, new EventPosterEntityHurt(world, user, le));
            hitAnything = true;
        }

        AudioHolder useSound = this.getProperty().getUseSound();
        SoundSystem ses = world.getSystem(SoundSystem.class);
        ses.playSpatialSound(useSound, user);
        //命中才返回 true（空挥返回 false → 上层不扣耐久）
        return hitAnything;
    }

    @Override
    public Array<Text> getTooltips (Array<Text> array, ItemStack itemStack) {
        array.add(Text.ofText(Fight.ID("weapon_attack_range")).set(0, itemStack.getProperty().get(PropertyTypes.WEAPON_ATTACK_RANGE)));
        return super.getTooltips(array, itemStack);
    }

    @Override
    public IItemStackBehaviour getBehaviour () {
        return ItemStackBehaviours.SWORD;
    }
}
