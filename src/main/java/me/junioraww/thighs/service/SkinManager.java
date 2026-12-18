package me.junioraww.thighs.service;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SkinManager implements Listener {
  private final JavaPlugin plugin;
  private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
  private final Map<UUID, Boolean> processing = new ConcurrentHashMap<>();
  private final Map<UUID, ProfileProperty> originalSkins = new ConcurrentHashMap<>();

  public SkinManager(JavaPlugin plugin) {
    this.plugin = plugin;
  }

  @EventHandler
  public void onPlayerQuit(PlayerQuitEvent event) {
    UUID uuid = event.getPlayer().getUniqueId();
    processing.remove(uuid);
    originalSkins.remove(uuid);
  }

  public boolean isProcessing(UUID uuid) {
    return processing.getOrDefault(uuid, false);
  }

  public void setProcessing(UUID uuid, boolean state) {
    if (state) processing.put(uuid, true);
    else processing.remove(uuid);
  }

  public boolean isOnCooldown(UUID uuid) {
    return System.currentTimeMillis() < cooldowns.getOrDefault(uuid, 0L);
  }

  public long getRemainingCooldownSeconds(UUID uuid) {
    long finishTime = cooldowns.getOrDefault(uuid, 0L);
    long remaining = finishTime - System.currentTimeMillis();
    return remaining > 0 ? (remaining / 1000L) : 0L;
  }

  public void setCooldown(UUID uuid, long durationMs) {
    cooldowns.put(uuid, System.currentTimeMillis() + durationMs);
  }

  public void backupOriginalSkin(Player player) {
    UUID uuid = player.getUniqueId();
    if (originalSkins.containsKey(uuid)) return;

    PlayerProfile profile = player.getPlayerProfile();

    for (ProfileProperty prop : profile.getProperties()) {
      if ("textures".equalsIgnoreCase(prop.getName())) {
        originalSkins.put(uuid, new ProfileProperty("textures", prop.getValue(), prop.getSignature()));
        break;
      }
    }
  }

  public boolean restoreOriginalSkin(Player player) {
    UUID uuid = player.getUniqueId();
    ProfileProperty original = originalSkins.remove(uuid);

    if (original == null) return false;

    applySkin(player, original.getValue(), original.getSignature());
    return true;
  }

  public void applySkin(Player player, String value, String signature) {
    if (!player.isOnline()) return;

    player.getScheduler().run(plugin, task -> {
      if (!player.isOnline()) return;

      ProfileProperty textures = new ProfileProperty("textures", value, signature);
      PlayerProfile profile = player.getPlayerProfile();
      profile.clearProperties();
      profile.setProperty(textures);
      player.setPlayerProfile(profile);

      for (Player online : Bukkit.getOnlinePlayers()) {
        online.getScheduler().run(plugin, onlineTask -> {
          if (online.isOnline() && player.isOnline()) {
            online.hidePlayer(plugin, player);
            online.showPlayer(plugin, player);
          }
        }, null);
      }
    }, null);
  }

  public void clear() {
    cooldowns.clear();
    processing.clear();
    originalSkins.clear();
  }
}