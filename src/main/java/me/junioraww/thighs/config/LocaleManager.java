package me.junioraww.thighs.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class LocaleManager {
  private final JavaPlugin plugin;
  private final PluginConfig config;
  private final MiniMessage miniMessage = MiniMessage.miniMessage();
  private final Map<String, Map<String, String>> locales = new ConcurrentHashMap<>();

  public LocaleManager(JavaPlugin plugin, PluginConfig config) {
    this.plugin = plugin;
    this.config = config;
    load();
  }

  public void load() {
    File file = new File(plugin.getDataFolder(), "locales.yml");
    if (!file.exists()) plugin.saveResource("locales.yml", false);

    YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
    InputStream stream = plugin.getResource("locales.yml");

    if (stream != null) {
      YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
      yaml.setDefaults(defaults);
    }

    Map<String, Map<String, String>> loaded = new ConcurrentHashMap<>();
    for (String langKey : yaml.getKeys(false)) {
      ConfigurationSection section = yaml.getConfigurationSection(langKey);
      if (section == null) continue;

      Map<String, String> messages = new HashMap<>();

      for (String msgKey : section.getKeys(false)) {
        String value = section.getString(msgKey);
        if (value != null) messages.put(msgKey, value);
      }
      loaded.put(normalizeCode(langKey), messages);
    }

    locales.clear();
    locales.putAll(loaded);
  }

  public Component getMessage(CommandSender sender, String key, TagResolver... tags) {
    Locale locale = (sender instanceof Player player) ? player.locale() : null;
    return getMessage(locale, key, tags);
  }

  public Component getMessage(Locale locale, String key, TagResolver... tags) {
    String raw = resolveRawMessage(locale, key);
    return miniMessage.deserialize(raw, tags);
  }

  private String resolveRawMessage(Locale locale, String key) {
    if (locale != null) {
      String full = normalizeCode(locale.toString());
      String found = findInLocale(full, key);
      if (found != null) return found;

      String language = normalizeCode(locale.getLanguage());
      found = findInLocale(language, key);
      if (found != null) return found;
    }

    String defaultCode = normalizeCode(config.getDefaultLocale());
    String found = findInLocale(defaultCode, key);
    if (found != null) return found;

    found = findInLocale("en", key);
    if (found != null) return found;

    for (Map<String, String> messages : locales.values()) {
      String value = messages.get(key);
      if (value != null) return value;
    }

    return key;
  }

  private String findInLocale(String code, String key) {
    if (code == null || code.isBlank()) return null;

    Map<String, String> messages = locales.get(code);
    if (messages == null) return null;

    return messages.get(key);
  }

  private String normalizeCode(String code) {
    if (code == null) return "";

    return code.trim().toLowerCase(Locale.ROOT).replace('-', '_');
  }
}
