package ttk.muxiuesd.registry;

import ttk.muxiuesd.world.item.abs.Item;

import java.util.HashMap;
import java.util.LinkedHashMap;

/**
 * 燃料的注册
 * */
public final class Fuels {
    private static final HashMap<Item, Float> FUELS = new LinkedHashMap<>();

    static {
        register(Items.STICK, 6f);
        register(Items.COAL, 15f);
    }


    /**
     * @param item 物品
     * @param seconds 燃烧时长（现实秒）
     * */
    public static void register(Item item, float seconds) {
        FUELS.put(item, seconds);
    }

    /**
     * 获取燃料物品对应的能量值
     * @return 没有这个燃料时返回0
     * */
    public static float get (Item item) {
        if (!FUELS.containsKey(item)) {
            return 0;
        }
        return FUELS.get(item);
    }
}
