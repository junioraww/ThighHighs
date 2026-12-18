package me.junioraww.thighs.service;

import me.junioraww.thighs.config.PluginConfig;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class SocksRenderer {
  private final PluginConfig config;
  private final Random random = new Random();
  private final int[] possibleCounts = {2, 3, 4};
  private final int[] possibleHeights = {8, 10, 12};

  public SocksRenderer(PluginConfig config) {
    this.config = config;
  }

  public BufferedImage render(BufferedImage source, List<Color> customColors) {
    BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = image.createGraphics();
    g.drawImage(source, 0, 0, null);
    g.setComposite(AlphaComposite.Src);

    List<Color> selectedColors;
    if (customColors != null && !customColors.isEmpty()) selectedColors = customColors;
    else {
      List<Color> pool = new ArrayList<>(config.getColors().values());
      Collections.shuffle(pool, random);
      int count = possibleCounts[random.nextInt(possibleCounts.length)];
      selectedColors = pool.stream().limit(Math.min(count, pool.size())).toList();
    }

    int h = possibleHeights[random.nextInt(possibleHeights.length)];

    drawStripePattern(g, 0, 32 - h, 16, h, selectedColors);
    drawStripePattern(g, 0, 48 - h, 16, h, selectedColors);
    drawStripePattern(g, 16, 64 - h, 16, h, selectedColors);
    drawStripePattern(g, 0, 64 - h, 16, h, selectedColors);

    g.setColor(selectedColors.getFirst());
    g.fillRect(8, 16, 4, 4);
    g.fillRect(8, 32, 4, 4);
    g.fillRect(24, 48, 4, 4);
    g.fillRect(8, 48, 4, 4);

    g.dispose();
    return image;
  }

  private void drawStripePattern(Graphics2D g, int x, int y, int w, int h, List<Color> colors) {
    if (colors.isEmpty()) return;

    for (int i = 0; i < h; i++) {
      Color currentColor = colors.get(i % colors.size());
      g.setColor(currentColor);
      g.fillRect(x, y + i, w, 1);
    }
  }
}