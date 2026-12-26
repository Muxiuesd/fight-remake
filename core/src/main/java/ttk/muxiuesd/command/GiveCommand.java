package ttk.muxiuesd.command;

import ttk.muxiuesd.Fight;
import ttk.muxiuesd.id.Identifier;
import ttk.muxiuesd.registrant.Registries;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.item.ItemStack;
import ttk.muxiuesd.world.item.abs.Item;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 给予当前玩家指定物品；背包放不下的余量掉落在玩家附近。 */
public final class GiveCommand implements Command {
    public static final int MAX_COUNT = 9999;

    @Override
    public String getName () {
        return "give";
    }

    @Override
    public String getUsage () {
        return "/give <物品id> [数量]";
    }

    @Override
    public String getDescription () {
        return "给予玩家指定物品";
    }

    @Override
    public void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback) {
        arguments.requireCount(1, 2);
        String rawId = arguments.get(0).toLowerCase(Locale.ROOT);
        boolean qualified = rawId.contains(":");
        String registryId = qualified ? rawId : Fight.NAMESPACE + ":" + rawId;
        Item item = Registries.ITEM.getOrNull(registryId);
        if (item == null) {
            throw new CommandArgumentException("未找到物品：" + arguments.get(0));
        }
        int count = arguments.size() == 2 ? arguments.requirePositiveInt(1, MAX_COUNT) : 1;
        Player player = context.getPlayer();
        if (player == null) {
            feedback.error("给予失败：当前没有可用玩家");
            return;
        }
        String displayId = qualified ? registryId : registryId.substring(registryId.indexOf(':') + 1);
        int maxStack = Math.max(1, item.getProperty().getMaxCount());
        int remaining = count;
        int inserted = 0;
        int dropped = 0;
        while (remaining > 0) {
            int batch = Math.min(maxStack, remaining);
            ItemStack offered = new ItemStack(item, batch);
            ItemStack leftover = player.getBackpack().addItem(offered);
            int refused = leftover.isVoid() ? 0 : leftover.getAmount();
            int accepted = batch - refused;
            inserted += accepted;
            remaining -= accepted;
            if (refused == 0) continue;

            player.dropItem(leftover);
            dropped += refused;
            remaining -= refused;
            // The backpack could not accept this entire remainder; drop the rest in valid stack sizes.
            while (remaining > 0) {
                int dropBatch = Math.min(maxStack, remaining);
                player.dropItem(new ItemStack(item, dropBatch));
                dropped += dropBatch;
                remaining -= dropBatch;
            }
        }
        if (dropped == 0) {
            feedback.info("已给予物品：" + displayId + " × " + count);
        } else {
            feedback.info("已给予物品：" + displayId + " × " + count
                + "（背包放入 " + inserted + "，掉落 " + dropped + "）");
        }
    }

    @Override
    public List<String> getSuggestions (CommandContext context, List<String> arguments, int argumentIndex, String currentArgument) {
        if (argumentIndex != 0 || !arguments.isEmpty()) return List.of();
        boolean qualified = currentArgument.contains(":");
        List<String> ids = new ArrayList<>();
        for (Map.Entry<Identifier, Item> entry : Registries.ITEM.getMap().entrySet()) {
            String id = entry.getKey().getID();
            if (qualified) {
                ids.add(id);
            } else {
                int separator = id.indexOf(':');
                ids.add(separator >= 0 ? id.substring(separator + 1) : id);
            }
        }
        Collections.sort(ids);
        return ids;
    }
}
