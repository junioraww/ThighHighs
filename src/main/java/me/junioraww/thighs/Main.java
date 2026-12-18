package me.junioraww.thighs;

import me.junioraww.thighs.command.DynamicCommandRegistrar;
import me.junioraww.thighs.command.SocksCommandHandler;
import me.junioraww.thighs.config.PluginConfig;
import me.junioraww.thighs.service.MineSkinService;
import me.junioraww.thighs.service.SkinManager;
import me.junioraww.thighs.service.SocksRenderer;
import org.bukkit.plugin.java.JavaPlugin;

public class Main extends JavaPlugin {
  private static Main instance;
  private PluginConfig pluginConfig;
  private SkinManager skinManager;
  private SocksRenderer socksRenderer;
  private MineSkinService mineSkinService;
  private SocksCommandHandler commandHandler;
  private DynamicCommandRegistrar commandRegistrar;

  @Override
  public void onEnable() {
    instance = this;
    System.setProperty("java.awt.headless", "true");

    this.pluginConfig = new PluginConfig(this);
    this.skinManager = new SkinManager(this);
    this.socksRenderer = new SocksRenderer(pluginConfig);
    this.mineSkinService = new MineSkinService(pluginConfig);
    this.commandHandler = new SocksCommandHandler(this, pluginConfig, skinManager, socksRenderer, mineSkinService);
    this.commandRegistrar = new DynamicCommandRegistrar(this, pluginConfig, commandHandler);

    getServer().getPluginManager().registerEvents(skinManager, this);
    this.commandRegistrar.register();
  }

  @Override
  public void onDisable() {
    this.commandRegistrar.unregister();
    this.mineSkinService.close();
    this.skinManager.clear();
    instance = null;
  }

  public void reload() {
    this.pluginConfig.load();
    this.commandRegistrar.register();
  }

  public static Main getInstance() { return instance; }
  public PluginConfig getPluginConfig() { return pluginConfig; }
  public SkinManager getSkinManager() { return skinManager; }
}