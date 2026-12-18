package me.junioraww.thighs.command;

import me.junioraww.thighs.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class DynamicCommandRegistrar {
  private final JavaPlugin plugin;
  private final PluginConfig config;
  private final SocksCommandHandler handler;
  private final List<SocksCommand> registeredCommands = new ArrayList<>();

  public DynamicCommandRegistrar(JavaPlugin plugin, PluginConfig config, SocksCommandHandler handler) {
    this.plugin = plugin;
    this.config = config;
    this.handler = handler;
  }

  public void register() {
    unregister();

    List<String> commands = config.getCommands();
    if (commands.isEmpty()) return;

    CommandMap commandMap = Bukkit.getCommandMap();
    String primary = commands.getFirst().toLowerCase();
    List<String> aliases = commands.stream().skip(1).map(String::toLowerCase).toList();

    SocksCommand command = new SocksCommand(primary, aliases, handler);
    commandMap.register("thighs", command);
    registeredCommands.add(command);

    Bukkit.getOnlinePlayers().forEach(p -> p.getScheduler().run(plugin, _ -> p.updateCommands(), null));
  }

  public void unregister() {
    if (registeredCommands.isEmpty()) return;

    CommandMap commandMap = Bukkit.getCommandMap();
    Map<String, Command> known = commandMap.getKnownCommands();

    for (SocksCommand command : registeredCommands) {
      command.unregister(commandMap);
      known.remove(command.getName());
      known.remove("thighs:" + command.getName());

      for (String alias : command.getAliases()) {
        known.remove(alias);
        known.remove("thighs:" + alias);
      }
    }

    registeredCommands.clear();
  }
}