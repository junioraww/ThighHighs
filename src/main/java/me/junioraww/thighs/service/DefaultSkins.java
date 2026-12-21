package me.junioraww.thighs.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.junioraww.thighs.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.locks.ReentrantLock;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class DefaultSkins {
  private static final String[] NAMES = { "alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri" };
  private static final String PREFIX = "assets/minecraft/textures/entity/player/";

  private final JavaPlugin plugin;
  private final PluginConfig config;
  private final ExecutorService executor;
  private final HttpClient httpClient;
  private final File cacheDir;
  private final ReentrantLock downloadLock = new ReentrantLock();
  private volatile CompletableFuture<Void> downloadTask;

  public record DefaultSkin(BufferedImage image, String variant) {}

  public DefaultSkins(JavaPlugin plugin, PluginConfig config, ExecutorService executor) {
    this.plugin = plugin;
    this.config = config;
    this.executor = executor;
    this.cacheDir = new File(plugin.getDataFolder(), "default_skins");
    this.httpClient = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(10))
      .executor(executor)
      .build();
  }

  public synchronized CompletableFuture<Void> ensureDownloaded() {
    if (!config.isDefaultSkinsEnabled() || hasAllSkins()) return CompletableFuture.completedFuture(null);

    CompletableFuture<Void> current = this.downloadTask;
    if (current != null && !current.isDone()) return current;

    CompletableFuture<Void> task = CompletableFuture.runAsync(() -> {
      try {
        downloadAll();
      } catch (Exception e) {
        plugin.getLogger().warning("Failed to download default skins: " + e.getMessage());
      }
    }, executor);

    this.downloadTask = task;
    return task;
  }

  public DefaultSkin resolve(UUID uuid) throws IOException {
    if (!config.isDefaultSkinsEnabled()) throw new IOException("Default skins are disabled");

    if (!hasAllSkins()) ensureDownloaded().join();
    if (!hasAllSkins()) throw new IOException("Default skins are not available");

    int index = Math.floorMod(uuid.hashCode(), NAMES.length * 2);
    boolean slim = index < NAMES.length;
    String folder = slim ? "slim" : "wide";
    String variant = slim ? "slim" : "classic";
    String name = NAMES[slim ? index : index - NAMES.length];

    File file = new File(cacheDir, folder + "/" + name + ".png");
    BufferedImage image = ImageIO.read(file);
    if (image == null) throw new IOException("Failed to decode default skin: " + file.getName());
    return new DefaultSkin(image, variant);
  }

  private boolean hasAllSkins() {
    for (String name : NAMES) {
      if (!new File(cacheDir, "slim/" + name + ".png").exists()) return false;
      if (!new File(cacheDir, "wide/" + name + ".png").exists()) return false;
    }
    return true;
  }

  private void downloadAll() throws IOException, InterruptedException {
    downloadLock.lock();
    try {
      if (hasAllSkins()) return;

      plugin.getLogger().info("Downloading default skins from Mojang client assets...");
      String manifestUrl = config.getDefaultSkinsManifestUrl();
      JsonObject manifest = getJson(manifestUrl);

      String targetVersion = Bukkit.getMinecraftVersion();
      String latestRelease = manifest.getAsJsonObject("latest").get("release").getAsString();
      String versionUrl = null;
      String fallbackUrl = null;

      for (JsonElement el : manifest.getAsJsonArray("versions")) {
        JsonObject v = el.getAsJsonObject();
        String id = v.get("id").getAsString();
        if (id.equals(targetVersion)) {
          versionUrl = v.get("url").getAsString();
          break;
        }
        if (id.equals(latestRelease)) fallbackUrl = v.get("url").getAsString();
      }

      if (versionUrl == null) versionUrl = fallbackUrl;
      if (versionUrl == null) throw new IOException("Could not resolve Minecraft version URL");

      JsonObject versionJson = getJson(versionUrl);
      String clientUrl = versionJson
              .getAsJsonObject("downloads").getAsJsonObject("client").get("url").getAsString();

      Set<String> expected = new HashSet<>(NAMES.length * 2);
      for (String name : NAMES) {
        expected.add("slim/" + name + ".png");
        expected.add("wide/" + name + ".png");
      }

      HttpRequest request = HttpRequest.newBuilder()
        .uri(URI.create(clientUrl))
        .timeout(Duration.ofSeconds(60))
        .GET()
        .build();

      HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
      if (response.statusCode() >= 400) throw new IOException("Mojang CDN HTTP " + response.statusCode());

      try (InputStream in = response.body(); ZipInputStream zip = new ZipInputStream(in)) {
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null && !expected.isEmpty()) {
          if (entry.isDirectory()) continue;

          String entryName = entry.getName();
          if (!entryName.startsWith(PREFIX)) continue;

          String rel = entryName.substring(PREFIX.length());
          if (!expected.remove(rel)) continue;

          File out = new File(cacheDir, rel);
          if (out.getParentFile() != null) out.getParentFile().mkdirs();
          Files.copy(zip, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
      }

      plugin.getLogger().info("Default skins cached successfully.");
    } finally {
      downloadLock.unlock();
    }
  }

  private JsonObject getJson(String url) throws IOException, InterruptedException {
    HttpRequest request = HttpRequest.newBuilder()
      .uri(URI.create(url))
      .timeout(Duration.ofSeconds(15))
      .GET()
      .build();

    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    if (response.statusCode() >= 400) throw new IOException("HTTP " + response.statusCode() + " for " + url);
    return JsonParser.parseString(response.body()).getAsJsonObject();
  }
}
