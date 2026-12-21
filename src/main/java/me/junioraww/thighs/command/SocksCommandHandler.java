package me.junioraww.thighs.command;

import com.destroystokyo.paper.profile.PlayerProfile;
import me.junioraww.thighs.Main;
import me.junioraww.thighs.config.LocaleManager;
import me.junioraww.thighs.config.PluginConfig;
import me.junioraww.thighs.service.DefaultSkins;
import me.junioraww.thighs.service.MineSkinService;
import me.junioraww.thighs.service.SkinManager;
import me.junioraww.thighs.service.SocksRenderer;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerTextures;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URL;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public class SocksCommandHandler {
  private final Main plugin;
  private final PluginConfig config;
  private final LocaleManager localeManager;
  private final SkinManager skinManager;
  private final SocksRenderer socksRenderer;
  private final MineSkinService mineSkinService;
  private final DefaultSkins defaultSkins;

  public SocksCommandHandler(Main plugin, PluginConfig config, LocaleManager localeManager, SkinManager skinManager, SocksRenderer socksRenderer, MineSkinService mineSkinService, DefaultSkins defaultSkins) {
    this.plugin = plugin;
    this.config = config;
    this.localeManager = localeManager;
    this.skinManager = skinManager;
    this.socksRenderer = socksRenderer;
    this.mineSkinService = mineSkinService;
    this.defaultSkins = defaultSkins;
  }

  public void handle(CommandSender sender, String label, String[] args) {
    if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
      if (!sender.hasPermission("thighs.admin")) {
        sender.sendMessage(localeManager.getMessage(sender, "no-permission"));
        return;
      }

      plugin.reload();
      sender.sendMessage(localeManager.getMessage(sender, "reload-success"));
      return;
    }

    if (!(sender instanceof Player player)) {
      sender.sendMessage(localeManager.getMessage(sender, "players-only"));
      return;
    }

    if (!player.hasPermission("thighs.use")) {
      player.sendMessage(localeManager.getMessage(player, "no-permission"));
      return;
    }

    if (args.length > 0 && (args[0].equalsIgnoreCase("off") || args[0].equalsIgnoreCase("reset"))) {
      String messageKey = skinManager.restoreOriginalSkin(player) ? "reset-success" : "no-previous-skin";
      player.sendMessage(localeManager.getMessage(player, messageKey));
      return;
    }

    UUID uuid = player.getUniqueId();

    if (skinManager.isProcessing(uuid)) {
      player.sendMessage(localeManager.getMessage(player, "already-processing"));
      return;
    }

    if (skinManager.isOnCooldown(uuid)) {
      long remaining = skinManager.getRemainingCooldownSeconds(uuid);
      player.sendMessage(localeManager.getMessage(player, "cooldown", Placeholder.unparsed("seconds", String.valueOf(remaining))));
      return;
    }

    List<Color> requestedColors = parseColors(player, args);
    if (requestedColors == null) return;

    PlayerProfile profile = player.getPlayerProfile();
    URL skinUrl = profile.getTextures().getSkin();
    if (skinUrl == null && !config.isDefaultSkinsEnabled()) {
      player.sendMessage(localeManager.getMessage(player, "no-skin"));
      return;
    }

    String variant = (profile.getTextures().getSkinModel() == PlayerTextures.SkinModel.SLIM) ? "slim" : "classic";
    String playerName = player.getName();

    skinManager.backupOriginalSkin(player);
    skinManager.setProcessing(uuid, true);
    player.sendMessage(localeManager.getMessage(player, "processing"));

    CompletableFuture
      .supplyAsync(() -> {
        try {
          if (skinUrl != null) {
            byte[] pngBytes = renderSkinPng(skinUrl, requestedColors);
            return new RenderedSkin(pngBytes, variant);
          }
          DefaultSkins.DefaultSkin defaultSkin = defaultSkins.resolve(uuid);
          byte[] pngBytes = renderSkinPng(defaultSkin.image(), requestedColors);
          return new RenderedSkin(pngBytes, defaultSkin.variant());
        } catch (IOException e) {
          throw new CompletionException(e);
        }
      }, mineSkinService.getExecutor())
      .thenCompose(rendered -> mineSkinService.upload(rendered.pngBytes(), playerName, rendered.variant()))
      .whenComplete((result, ex) -> {
        skinManager.setProcessing(uuid, false);

        if (ex == null) {
          skinManager.setCooldown(uuid, config.getCooldownSuccess());
          if (player.isOnline()) {
            skinManager.applySkin(player, result.value(), result.signature());
            player.sendMessage(localeManager.getMessage(player, "success"));
          }
          return;
        }

        skinManager.setCooldown(uuid, config.getCooldownError());
        if (player.isOnline()) {
          String errorMsg = unwrapMessage(ex);
          player.sendMessage(localeManager.getMessage(player, "error", Placeholder.unparsed("error", errorMsg)));
        }
      });
  }

  private List<Color> parseColors(Player player, String[] args) {
    if (args.length == 0) return List.of();

    if (!player.hasPermission("thighs.colors")) {
      player.sendMessage(localeManager.getMessage(player, "no-permission"));
      return null;
    }

    List<Color> colors = new ArrayList<>(args.length);
    for (String arg : args) {
      Color color = config.getColor(arg);
      if (color == null) {
        player.sendMessage(localeManager.getMessage(player, "unknown-color", Placeholder.unparsed("color", arg)));
        return null;
      }
      colors.add(color);
    }
    return colors;
  }

  private byte[] renderSkinPng(URL skinUrl, List<Color> requestedColors) throws IOException {
    BufferedImage skinImage = ImageIO.read(skinUrl);
    if (skinImage == null) throw new IOException("Failed to decode skin image");
    return renderSkinPng(skinImage, requestedColors);
  }

  private byte[] renderSkinPng(BufferedImage skinImage, List<Color> requestedColors) throws IOException {
    BufferedImage renderedImage = socksRenderer.render(skinImage, requestedColors);
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    ImageIO.write(renderedImage, "png", baos);
    return baos.toByteArray();
  }

  private record RenderedSkin(byte[] pngBytes, String variant) {}

  private String unwrapMessage(Throwable ex) {
    Throwable cause = ex;
    while (cause instanceof CompletionException && cause.getCause() != null) {
      cause = cause.getCause();
    }
    return cause.getMessage() != null ? cause.getMessage() : "unknown";
  }

  public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
    if (args.length == 1) {
      List<String> suggestions = new ArrayList<>();
      String prefix = args[0].toLowerCase();

      if ("off".startsWith(prefix)) suggestions.add("off");
      if ("reset".startsWith(prefix)) suggestions.add("reset");
      if (sender.hasPermission("thighs.admin") && "reload".startsWith(prefix)) suggestions.add("reload");

      if (sender.hasPermission("thighs.colors")) colors(suggestions, prefix);
      return suggestions;
    }

    if (args.length > 1 && sender.hasPermission("thighs.colors")) {
      List<String> suggestions = new ArrayList<>();
      String prefix = args[args.length - 1].toLowerCase();
      colors(suggestions, prefix);
      return suggestions;
    }

    return Collections.emptyList();
  }

  private void colors(List<String> suggestions, String prefix) {
    for (String colorName : config.getColors().keySet()) {
      if (colorName.toLowerCase().startsWith(prefix)) suggestions.add(colorName.toLowerCase());
    }
  }
}