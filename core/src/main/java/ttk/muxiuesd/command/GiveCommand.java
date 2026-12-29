package ttk.muxiuesd.command;

import ttk.muxiuesd.id.Identifier;
import ttk.muxiuesd.registrant.Registries;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.item.abs.Item;
import ttk.muxiuesd.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /give <物品ID> [数量]：物品 ID 严格使用 Registries.ITEM 的完整命名空间:路径，
 * 大小写不匹配、缺少命名空间或未注册都会在执行前报错；候选和 Tab 写入的也是完整 ID。
 */
public final class GiveCommand implements Command {
    private static final int MAX_COUNT = 9999;
    private static final List<CommandParameter> PARAMETERS = List.of(
        CommandParameter.required("物品ID", "物品的完整 ID，格式为 命名空间:路径，例如 fight:grass",
            (context, precedingArguments, currentArgument) -> suggestItems(currentArgument)),
        CommandParameter.optional("数量", "要给予的数量（1-9999），省略时默认为 1", SuggestionProvider.NONE)
    );

    @Override
    public String getDescription () {
        return "给予玩家指定物品";
    }

    @Override
    public List<CommandParameter> getParameters () {
        return PARAMETERS;
    }

    private static List<CommandSuggestion> suggestItems (String currentArgument) {
        String typed = currentArgument.toLowerCase(Locale.ROOT);
        boolean hasNamespace = typed.indexOf(':') >= 0;
        List<CommandSuggestion> suggestions = new ArrayList<>();
        for (Map.Entry<Identifier, Item> entry : Registries.ITEM.getMap().entrySet()) {
            String id = entry.getKey().getID();
            String path = id.substring(id.indexOf(':') + 1);
            boolean matches = hasNamespace
                ? id.toLowerCase(Locale.ROOT).startsWith(typed)
                : path.toLowerCase(Locale.ROOT).contains(typed);
            if (matches) suggestions.add(CommandSuggestion.of(id));
        }
        suggestions.sort(Comparator.comparing(CommandSuggestion::value));
        return suggestions;
    }

    @Override
    public void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback) {
        arguments.requireCount(1, 2);
        String itemId = arguments.get(0);
        if (!Identifier.check(itemId)) {
            throw new CommandArgumentException("物品ID格式错误：" + itemId
                + "。需要完整的 命名空间:路径，例如 fight:grass");
        }
        Item item = Registries.ITEM.getOrNull(itemId);
        if (item == null) {
            throw new CommandArgumentException("未找到物品：" + itemId);
        }
        int count = arguments.size() >= 2 ? arguments.requirePositiveInt(1, MAX_COUNT) : 1;
        Player player = context.getPlayer();
        if (player == null) {
            feedback.error("给予失败：当前没有可用玩家");
            return;
        }

        int maxStack = Math.max(1, item.getProperty().getMaxCount());
        int remaining = count;
        int inserted = 0;
        int dropped = 0;
        while (remaining > 0) {
            int batch = Math.min(maxStack, remaining);
            ItemStack offered = new ItemStack(item, batch);
            ItemStack leftover = player.getBackpack().addItem(offered);
            int refused = leftover.isVoid() ? 0 : leftover.getAmount();
            inserted += batch - refused;
            remaining -= batch - refused;
            if (refused == 0) continue;

            ItemStack toDrop = leftover;
            while (refused > 0) {
                int dropThisTime = Math.min(maxStack, refused);
                ItemStack dropStack = dropThisTime == toDrop.getAmount()
                    ? toDrop : new ItemStack(item, dropThisTime);
                player.dropItem(dropStack);
                dropped += dropThisTime;
                refused -= dropThisTime;
                remaining -= dropThisTime;
            }
        }

        String message = "已给予物品：" + itemId + " × " + count;
        if (dropped > 0) {
            message += "（背包放入 " + inserted + "，掉落 " + dropped + "）";
        }
        feedback.info(message);
    }
}
