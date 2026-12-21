package ttk.muxiuesd.render.world.entity;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector2;
import ttk.muxiuesd.interfaces.render.world.entity.EntityRenderer;
import ttk.muxiuesd.interfaces.render.world.item.ItemRenderer;
import ttk.muxiuesd.registrant.ItemRendererRegistry;
import ttk.muxiuesd.world.entity.ItemEntity;
import ttk.muxiuesd.world.item.ItemStack;
import ttk.muxiuesd.world.item.abs.Item;

/**
 * 物品实体的渲染器
 * */
public class ItemEntityRenderer implements EntityRenderer<ItemEntity> {
    @Override
    public boolean hasShadow () {
        return true;
    }

    @Override
    public void drawShadow (Batch batch, ItemEntity entity, Context context) {
        //影子不随物品浮动偏移而上下移动，所以只用渲染上下文里的坐标（始终贴地）
        EntityRenderer.Shadow.draw(batch, context);
    }

    @Override
    public void draw (Batch batch, ItemEntity entity, Context context) {
        // 渲染物品贴图（带浮动偏移）
        ItemStack stack = entity.getItemStack();
        if (!stack.isVoid()) {
            Item item = stack.getItem();
            ItemRenderer<Item> renderer = ItemRendererRegistry.get(item);
            if (renderer == null) return;
            TextureRegion textureRegion = renderer.getTextureRegion();
            if (textureRegion != null) {
                Vector2 origin = entity.getOrigin();
                Vector2 scale = entity.getScale();
                batch.draw(textureRegion,
                    entity.getRenderX() - entity.getWidth() / 2f,
                    entity.getRenderY() - entity.getHeight() / 2f + entity.getPositionOffset().y,
                    origin.x, origin.y,
                    entity.getWidth(), entity.getHeight(),
                    scale.x, scale.y,
                    entity.getRotation()
                );
            }
        }
    }

    @Override
    public void drawShape (ShapeRenderer batch, ItemEntity entity, Context context) {

    }
}
