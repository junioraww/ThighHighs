package me.junioraww.thighs.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.junioraww.thighs.config.PluginConfig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MineSkinService {
  private static final int MAX_CACHE_SIZE = 256;
  private final PluginConfig config;
  private final HttpClient httpClient;
  private final ExecutorService executor;
  private final Map<String, SkinResult> cache;

  public MineSkinService(PluginConfig config) {
    this.config = config;
    this.executor = Executors.newVirtualThreadPerTaskExecutor();

    this.httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .executor(executor)
        .build();

    this.cache = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, SkinResult> eldest) { return size() > MAX_CACHE_SIZE; }
    });
  }

  public ExecutorService getExecutor() {
    return executor;
  }

  public void close() {
    executor.shutdownNow();
  }

  public CompletableFuture<SkinResult> upload(byte[] imageBytes, String playerName, String variant) {
    String normalizedVariant = (variant == null || variant.isBlank()) ? "classic" : variant.toLowerCase();
    String cacheKey = sha256(imageBytes) + ":" + normalizedVariant;
    SkinResult cached = cache.get(cacheKey);

    if (cached != null) return CompletableFuture.completedFuture(cached);

    return CompletableFuture.supplyAsync(() -> {
      try {
        String apiKey = config.getApiKey();
        if (apiKey == null || apiKey.isBlank()) throw new IOException("MineSkin API key is not configured");

        JsonObject initial = queueUpload(imageBytes, playerName, normalizedVariant, apiKey.trim());
        JsonObject skinData = resolveSkinFromResponse(initial, apiKey.trim());

        JsonObject textureData = skinData.getAsJsonObject("texture").getAsJsonObject("data");
        String value = textureData.get("value").getAsString();
        String signature = textureData.get("signature").getAsString();
        SkinResult result = new SkinResult(value, signature);
        cache.put(cacheKey, result);
        return result;
      } catch (Exception e) {
        throw new CompletionException(e);
      }
    }, executor);
  }

  private JsonObject queueUpload(byte[] imageBytes, String name, String variant, String apiKey) throws IOException, InterruptedException {
    String boundary = "Boundary-" + UUID.randomUUID();
    byte[] body = createMultipartBody(boundary, imageBytes, name, variant);

    HttpRequest request = HttpRequest.newBuilder()
        .uri(URI.create("https://api.mineskin.org/v2/queue"))
        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
        .header("User-Agent", config.getUserAgent())
        .header("Authorization", "Bearer " + apiKey)
        .timeout(Duration.ofSeconds(15))
        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
        .build();

    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    return parseAndValidateResponse(response);
  }

  private JsonObject resolveSkinFromResponse(JsonObject initial, String apiKey) throws IOException, InterruptedException {
    if (initial.has("skin") && initial.get("skin").isJsonObject())
      return initial.getAsJsonObject("skin");

    if (!initial.has("job") || !initial.get("job").isJsonObject())
      throw new IOException("API response missing job object");

    JsonObject job = initial.getAsJsonObject("job");
    String status = job.has("status") ? job.get("status").getAsString() : "";

    if ("completed".equalsIgnoreCase(status) && initial.has("skin"))
      return initial.getAsJsonObject("skin");

    if ("failed".equalsIgnoreCase(status))
      throw new IOException(extractErrors(initial, "MineSkin generation failed"));

    String jobId = job.get("id").getAsString();
    long initialEta = job.has("eta") && !job.get("eta").isJsonNull() ? job.get("eta").getAsLong() : 0L;
    return pollJob(jobId, initialEta, apiKey);
  }

  private JsonObject pollJob(String jobId, long eta, String apiKey) throws IOException, InterruptedException {
    if (eta > System.currentTimeMillis()) {
      long initialWait = Math.min(eta - System.currentTimeMillis(), 5000L);
      if (initialWait > 500L) Thread.sleep(initialWait);
    }

    for (int i = 0; i < 20; i++) {
      HttpRequest request = HttpRequest.newBuilder()
          .uri(URI.create("https://api.mineskin.org/v2/queue/" + jobId))
          .header("User-Agent", config.getUserAgent())
          .header("Authorization", "Bearer " + apiKey)
          .timeout(Duration.ofSeconds(10))
          .GET()
          .build();

      HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
      if (response.statusCode() == 404) {
        Thread.sleep(1500L + (i * 250L));
        continue;
      }

      JsonObject json = parseAndValidateResponse(response);
      if (json.has("skin") && json.get("skin").isJsonObject()) {
        return json.getAsJsonObject("skin");
      }

      if (json.has("job") && json.get("job").isJsonObject()) {
        JsonObject job = json.getAsJsonObject("job");
        String status = job.has("status") ? job.get("status").getAsString() : "";
        if ("completed".equalsIgnoreCase(status) && json.has("skin"))
          return json.getAsJsonObject("skin");

        if ("failed".equalsIgnoreCase(status))
          throw new IOException(extractErrors(json, "MineSkin generation failed"));
      }

      Thread.sleep(1500L + (i * 250L));
    }

    throw new IOException("MineSkin timeout");
  }

  private JsonObject parseAndValidateResponse(HttpResponse<String> response) throws IOException {
    int statusCode = response.statusCode();
    String body = response.body();

    if (statusCode == 429) throw new IOException("MineSkin rate limit exceeded (HTTP 429)");

    JsonObject json;
    try {
      json = JsonParser.parseString(body).getAsJsonObject();
    } catch (Exception e) {
      throw new IOException("Unexpected MineSkin response (HTTP " + statusCode + ")");
    }

    if (statusCode >= 400 || (json.has("success") && !json.get("success").getAsBoolean()))
      throw new IOException(extractErrors(json, "MineSkin HTTP " + statusCode));

    if (json.has("error"))
      throw new IOException(json.get("error").getAsString());

    return json;
  }

  private String extractErrors(JsonObject json, String fallback) {
    if (json.has("errors") && json.get("errors").isJsonArray()) {
      JsonArray errors = json.getAsJsonArray("errors");
      List<String> messages = new ArrayList<>();

      for (JsonElement element : errors) {
        if (!element.isJsonObject()) continue;

        JsonObject err = element.getAsJsonObject();

        String msg = err.has("message") ? err.get("message").getAsString() : "";
        String code = err.has("code") ? err.get("code").getAsString() : "";

        if (!msg.isBlank() && !code.isBlank()) messages.add(code + ": " + msg);
        else if (!msg.isBlank()) messages.add(msg);
        else if (!code.isBlank()) messages.add(code);
      }

      if (!messages.isEmpty()) return String.join("; ", messages);
    }

    if (json.has("error")) return json.get("error").getAsString();
    return fallback;
  }

  private byte[] createMultipartBody(String boundary, byte[] fileBytes, String name, String variant) throws IOException {
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    String line = "\r\n";

    baos.write(("--" + boundary + line).getBytes(StandardCharsets.UTF_8));
    baos.write(("Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"" + line).getBytes(StandardCharsets.UTF_8));
    baos.write(("Content-Type: image/png" + line + line).getBytes(StandardCharsets.UTF_8));
    baos.write(fileBytes);
    baos.write(line.getBytes(StandardCharsets.UTF_8));

    writeField(baos, boundary, "name", name);
    writeField(baos, boundary, "variant", variant);
    writeField(baos, boundary, "visibility", "public");

    baos.write(("--" + boundary + "--" + line).getBytes(StandardCharsets.UTF_8));
    return baos.toByteArray();
  }

  private void writeField(ByteArrayOutputStream baos, String boundary, String field, String value) throws IOException {
    baos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
    baos.write(("Content-Disposition: form-data; name=\"" + field + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
    baos.write((value + "\r\n").getBytes(StandardCharsets.UTF_8));
  }

  private String sha256(byte[] data) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(data);
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException e) {
      return String.valueOf(Arrays.hashCode(data));
    }
  }
}