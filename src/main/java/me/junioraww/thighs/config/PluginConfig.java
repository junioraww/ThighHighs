package me.junioraww.thighs.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.awt.Color;
import java.util.*;

public class PluginConfig {
  private final JavaPlugin plugin;
  private String apiKey;
  private String userAgent;
  private List<String> commands;
  private long cooldownSuccess;
  private long cooldownError;
  private final Map<String, Color> colors = new LinkedHashMap<>();
  private final Map<String, String> messages = new HashMap<>();
  private final MiniMessage miniMessage = MiniMessage.miniMessage();

  public PluginConfig(JavaPlugin plugin) {
    this.plugin = plugin;
    load();
  }

  public void load() {
    plugin.saveDefaultConfig();
    plugin.reloadConfig();
    FileConfiguration config = plugin.getConfig();

    this.apiKey = config.getString("mineskin.api-key", "");
    this.userAgent = config.getString("mineskin.user-agent", "ThighHighs/1.0");

    List<String> configuredCommands = config.getStringList("commands");
    if (configuredCommands.isEmpty()) {
      configuredCommands = List.of("thighs", "highs", "socks");
    }
    this.commands = Collections.unmodifiableList(configuredCommands);

    this.cooldownSuccess = config.getLong("cooldown.success", 5L) * 1000L;
    this.cooldownError = config.getLong("cooldown.error", 15L) * 1000L;

    this.colors.clear();
    ConfigurationSection colorsSection = config.getConfigurationSection("colors");
    if (colorsSection != null) {
      for (String colorName : colorsSection.getKeys(false)) {
        List<Integer> rgb = colorsSection.getIntegerList(colorName);
        if (rgb.size() == 3) {
          colors.put(colorName.toUpperCase(), new Color(rgb.get(0), rgb.get(1), rgb.get(2)));
        }
      }
    }

    if (this.colors.isEmpty()) {
      this.colors.put("WHITE", Color.WHITE);
      this.colors.put("BLACK", Color.BLACK);
      this.colors.put("RED", new Color(220, 20, 60));
      this.colors.put("BLUE", new Color(30, 144, 255));
      this.colors.put("YELLOW", new Color(255, 215, 0));
      this.colors.put("PINK", new Color(255, 105, 180));
    }

    this.messages.clear();
    ConfigurationSection messagesSection = config.getConfigurationSection("messages");
    if (messagesSection != null) {
      for (String key : messagesSection.getKeys(false)) {
        messages.put(key, messagesSection.getString(key, ""));
      }
    }
  }

  public String getApiKey() {
    return apiKey;
  }

  public String getUserAgent() {
    return userAgent;
  }

  public List<String> getCommands() {
    return commands;
  }

  public long getCooldownSuccess() {
    return cooldownSuccess;
  }

  public long getCooldownError() {
    return cooldownError;
  }

  public Map<String, Color> getColors() {
    return Collections.unmodifiableMap(colors);
  }

  public Color getColor(String name) {
    if (name == null) return null;
    return colors.get(name.toUpperCase());
  }

  public Component getMessage(String key, TagResolver... tags) {
    String raw = messages.getOrDefault(key, key);
    return miniMessage.deserialize(raw, tags);
  }
}
