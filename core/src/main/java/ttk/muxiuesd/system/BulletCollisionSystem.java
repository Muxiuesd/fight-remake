package ttk.muxiuesd.system;

import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import ttk.muxiuesd.interfaces.Tickable;
import ttk.muxiuesd.registry.DamageTypes;
import ttk.muxiuesd.registry.EntityTypes;
import ttk.muxiuesd.system.abs.WorldSystem;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.abs.Bullet;
import ttk.muxiuesd.world.entity.abs.Entity;
import ttk.muxiuesd.world.entity.abs.LivingEntity;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.hitbox.Hitbox;
import ttk.muxiuesd.world.hitbox.RectHitbox;

/**
 * 子弹碰撞系统
 * <p>
 * 只负责子弹与目标实体的命中检测；子弹的位移与墙体碰撞由
 * {@link GroundEntityCollisionSystem} 统一处理，撞墙销毁由 {@link Bullet#onWallCollision()} 响应。
 * 子弹的目标检测同样只在持有碰撞箱时进行，并使用实际碰撞箱做扫掠检测。
 * */
public class BulletCollisionSystem extends WorldSystem implements Tickable {
    public final String TAG = this.getClass().getName();

    private EntitySystem es;

    public BulletCollisionSystem (World world) {
        super(world);
        this.es = world.getSystem(EntitySystem.class);
    }

    @Override
    public void initialize () {
        getWorld().getSystem(TimeSystem.class).add(this);
    }

    @Override
    public void tick (World world, float delta) {
        this.checkBulletCollision(delta);
    }

    private void checkBulletCollision(float delta) {
        Array<Bullet<?>> allBullets = new Array<>();
        allBullets.addAll(es.getPlayerBulletEntity());
        allBullets.addAll(es.getEnemyBulletEntity());

        for (Bullet<?> bullet : allBullets) {
            //子弹同样遵守活跃规则：失活后冻结（不移动、不检测碰撞、不扣寿命）
            if (!bullet.isAlive() || bullet.isDestroyed()) continue;
            if (es.getIncationEntity().contains(bullet, true)) continue;
            //holder 为空不参与任何碰撞检测
            if (!bullet.hasHitbox()) continue;

            this.checkBulletHitEntities(bullet, delta);
        }
    }

    /**
     * 检测子弹本 tick 移动路径上是否命中目标实体
     * <p>
     * 子弹位置已由统一碰撞流程更新，这里用上一 tick 位置到当前位置的线段做分步扫掠检测；
     * 命中后把子弹退回命中前的位置、结算伤害并销毁子弹
     * */
    private void checkBulletHitEntities (Bullet<?> bullet, float delta) {
        Entity<?> owner = bullet.getOwner();
        if (owner == null) return;

        Array<LivingEntity<?>> targets = new Array<>();
        //子弹的目标由所属阵营决定
        if (owner.getType() == EntityTypes.PLAYER) {
            targets.addAll(es.getEnemyEntity());
        } else if (owner.getType() == EntityTypes.ENEMY) {
            Player player = es.getPlayer();
            //创造模式玩家不进入敌方子弹的目标列表：子弹直接穿过，不造成伤害也不销毁
            if (player != null && !player.isCreative()) targets.add(player);
        }
        if (targets.isEmpty()) return;

        float prevX = bullet.getPrevX();
        float prevY = bullet.getPrevY();
        float curX = bullet.getX();
        float curY = bullet.getY();
        float moveX = curX - prevX;
        float moveY = curY - prevY;
        float totalDistance = Vector2.len(moveX, moveY);

        //步长取子弹实际矩形碰撞箱的最小半尺寸，避免穿透小目标
        float maxStep = Float.MAX_VALUE;
        for (Hitbox box : bullet.getHitboxHolder().getBoxes().values()) {
            if (box instanceof RectHitbox rect) {
                Rectangle rectangle = rect.getRectangle();
                maxStep = Math.min(maxStep, Math.min(rectangle.width, rectangle.height) * 0.5f);
            }
        }
        if (maxStep == Float.MAX_VALUE) return;
        maxStep = Math.max(maxStep, 0.05f);

        int steps = Math.max(1, (int) Math.ceil(totalDistance / maxStep));
        for (int i = 1; i <= steps; i++) {
            float t = (float) i / steps;
            float sampleX = prevX + moveX * t;
            float sampleY = prevY + moveY * t;
            LivingEntity<?> hitTarget = findHitTarget(bullet, targets, sampleX, sampleY);
            if (hitTarget != null) {
                //退回命中前一个采样点，避免子弹停在目标内部或目标后方
                float prevT = (float) (i - 1) / steps;
                bullet.setPosition(prevX + moveX * prevT, prevY + moveY * prevT);
                hitTarget.applyDamage(DamageTypes.BULLET, bullet);
                bullet.destroy();
                return;
            }
        }
    }

    /**
     * 在给定采样位置查找被子弹碰撞箱重叠的目标实体
     * */
    private LivingEntity<?> findHitTarget (Bullet<?> bullet, Array<LivingEntity<?>> targets, float sampleX, float sampleY) {
        for (LivingEntity<?> target : targets) {
            if (target == null || target.isDeath()) continue;
            if (!target.canBeDamaged()) continue;
            if (es.getIncationEntity().contains(target, true)) continue;
            if (!target.hasHitbox()) continue;
            if (this.overlaps(bullet, target, sampleX - bullet.getX(), sampleY - bullet.getY())) {
                return target;
            }
        }
        return null;
    }

    /**
     * 检测两个实体的任意一对实际矩形碰撞箱是否重叠
     * @param offsetAX A 实体采样位置相对当前位置的 X 偏移
     * @param offsetAY A 实体采样位置相对当前位置的 Y 偏移
     * */
    private boolean overlaps (Entity<?> a, Entity<?> b, float offsetAX, float offsetAY) {
        for (Hitbox boxA : a.getHitboxHolder().getBoxes().values()) {
            if (!(boxA instanceof RectHitbox rectA)) continue;
            Rectangle rectangleA = rectA.getRectangle();
            float leftA = rectangleA.x + offsetAX;
            float bottomA = rectangleA.y + offsetAY;
            for (Hitbox boxB : b.getHitboxHolder().getBoxes().values()) {
                if (!(boxB instanceof RectHitbox rectB)) continue;
                Rectangle rectangleB = rectB.getRectangle();
                if (leftA < rectangleB.x + rectangleB.width
                    && leftA + rectangleA.width > rectangleB.x
                    && bottomA < rectangleB.y + rectangleB.height
                    && bottomA + rectangleA.height > rectangleB.y) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public void renderShape(ShapeRenderer batch) {
        Array<Bullet<?>> playerBulletEntity = es.getPlayerBulletEntity();
        Array<Bullet<?>> enemyBulletEntity = es.getEnemyBulletEntity();
        this.renderBulletShape(batch, playerBulletEntity);
        this.renderBulletShape(batch, enemyBulletEntity);
    }

    private void renderBulletShape (ShapeRenderer batch, Array<Bullet<?>> bullets) {
        for (Bullet<?> bullet : bullets) {
            if (bullet.isDestroyed() || es.getIncationEntity().contains(bullet, true)) continue;
            for (Hitbox hitbox : bullet.getHitboxHolder().getBoxes().values()) {
                if (hitbox instanceof RectHitbox rectHitbox) {
                    Rectangle box = rectHitbox.getRectangle();
                    batch.rect(box.getX(), box.getY(), box.getWidth(), box.getHeight());
                }
            }
        }
    }
}
