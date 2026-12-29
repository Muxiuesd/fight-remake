package ttk.muxiuesd.registry;

import game.muxiuesd.bedrockcore.util.Log;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.command.Command;
import ttk.muxiuesd.command.GamemodeCommand;
import ttk.muxiuesd.command.GiveCommand;
import ttk.muxiuesd.command.HelpCommand;
import ttk.muxiuesd.command.TeleportCommand;
import ttk.muxiuesd.command.TimeCommand;
import ttk.muxiuesd.id.Identifier;
import ttk.muxiuesd.registrant.Registries;

/**
 * 所有内置聊天命令的注册。命令和物品、方块一样使用游戏注册表；
 * 命令输入名与补全候选都从 Registries.COMMAND 读取，不再维护第二份命令名单。
 */
public final class Commands {
    public static final Command HELP = register("help", new HelpCommand());
    public static final Command GAMEMODE = register("gamemode", new GamemodeCommand());
    public static final Command TIME = register("time", new TimeCommand());
    public static final Command TP = register("tp", new TeleportCommand());
    public static final Command GIVE = register("give", new GiveCommand());

    private Commands () {
    }

    private static Command register (String id, Command command) {
        return Registries.COMMAND.register(Identifier.of(Fight.ID(id)), command);
    }

    public static void init () {
        Log.print(Commands.class.getName(), "所有聊天命令注册完成");
    }
}
