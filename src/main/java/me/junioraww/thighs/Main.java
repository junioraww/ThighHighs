package me.junioraww.thighs;

import me.junioraww.thighs.command.DynamicCommandRegistrar;
import me.junioraww.thighs.command.SocksCommandHandler;
import me.junioraww.thighs.config.LocaleManager;
import me.junioraww.thighs.config.PluginConfig;
import me.junioraww.thighs.service.DefaultSkins;
import me.junioraww.thighs.service.MineSkinService;
import me.junioraww.thighs.service.SkinManager;
import me.junioraww.thighs.service.SocksRenderer;
import org.bukkit.plugin.java.JavaPlugin;

public class Main extends JavaPlugin {
  private static Main instance;
  private PluginConfig pluginConfig;
  private LocaleManager localeManager;
  private SkinManager skinManager;
  private SocksRenderer socksRenderer;
  private MineSkinService mineSkinService;
  private DefaultSkins defaultSkins;
  private SocksCommandHandler commandHandler;
  private DynamicCommandRegistrar commandRegistrar;

  @Override
  public void onEnable() {
    instance = this;
    System.setProperty("java.awt.headless", "true");

    this.pluginConfig = new PluginConfig(this);
    this.localeManager = new LocaleManager(this, pluginConfig);
    this.skinManager = new SkinManager(this);
    this.socksRenderer = new SocksRenderer(pluginConfig);
    this.mineSkinService = new MineSkinService(pluginConfig);
    this.defaultSkins = new DefaultSkins(this, pluginConfig, mineSkinService.getExecutor());
    this.commandHandler = new SocksCommandHandler(this, pluginConfig, localeManager, skinManager, socksRenderer, mineSkinService, defaultSkins);
    this.commandRegistrar = new DynamicCommandRegistrar(this, pluginConfig, commandHandler);

    getServer().getPluginManager().registerEvents(skinManager, this);
    this.defaultSkins.ensureDownloaded();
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
    this.localeManager.load();
    this.defaultSkins.ensureDownloaded();
    this.commandRegistrar.register();
  }

  // kinda API
  public static Main getInstance() { return instance; }
  public PluginConfig getPluginConfig() { return pluginConfig; }
  public LocaleManager getLocaleManager() { return localeManager; }
  public SkinManager getSkinManager() { return skinManager; }
}