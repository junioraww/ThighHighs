package me.junioraww.thighs.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class SocksCommand extends Command {
  private final SocksCommandHandler handler;

  public SocksCommand(String name, List<String> aliases, SocksCommandHandler handler) {
    super(name);
    setAliases(aliases);
    setPermission("thighs.use");
    this.handler = handler;
  }

  @Override
  public boolean execute(@NotNull CommandSender sender, @NotNull String commandLabel, @NotNull String[] args) {
    handler.handle(sender, commandLabel, args);
    return true;
  }

  @Override
  public @NotNull List<String> tabComplete(@NotNull CommandSender sender, @NotNull String alias, @NotNull String[] args) {
    return handler.tabComplete(sender, alias, args);
  }
}
