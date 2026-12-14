package com.loothud;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayLayer;

@Slf4j
public class LootOverlay extends Overlay
{
    private final LootHudConfig config;
    private final ItemManager itemManager;

    private LootHudPlugin plugin;

    private volatile BufferedImage backgroundImage;
    private volatile BufferedImage npcImage;
    private String lastImagePath;
    private String lastNpcImagePath;
    private ExecutorService imageExecutor;
    private Future<?> backgroundTask;
    private Future<?> npcTask;
    private long backgroundGeneration;
    private long npcGeneration;

    @Inject
    public LootOverlay(
            LootHudConfig config,
            ItemManager itemManager)
    {
        this.config = config;
        this.itemManager = itemManager;

        setPosition(OverlayPosition.BOTTOM_LEFT);
        setLayer(OverlayLayer.ABOVE_WIDGETS);
    }

    public void setPlugin(LootHudPlugin plugin)
    {
        this.plugin = plugin;
    }

    public synchronized void startImages()
    {
        imageExecutor = Executors.newSingleThreadExecutor();
        lastImagePath = null;
        lastNpcImagePath = null;
    }

    public synchronized void stopImages()
    {
        backgroundGeneration++;
        npcGeneration++;
        if (backgroundTask != null) backgroundTask.cancel(true);
        if (npcTask != null) npcTask.cancel(true);
        if (imageExecutor != null) imageExecutor.shutdownNow();
        imageExecutor = null;
        backgroundImage = null;
        npcImage = null;
    }

    private synchronized void requestImages()
    {
        if (imageExecutor == null) return;
        String bg = config.backgroundPath();
        String npc = config.npcImagePath();
        if (!bg.equals(lastImagePath))
        {
            lastImagePath = bg;
            backgroundImage = null;
            long generation = ++backgroundGeneration;
            if (backgroundTask != null) backgroundTask.cancel(true);
            if (!bg.isEmpty()) backgroundTask = imageExecutor.submit(() -> loadImage(bg, true, generation));
        }
        if (!npc.equals(lastNpcImagePath))
        {
            lastNpcImagePath = npc;
            npcImage = null;
            long generation = ++npcGeneration;
            if (npcTask != null) npcTask.cancel(true);
            if (!npc.isEmpty()) npcTask = imageExecutor.submit(() -> loadImage(npc, false, generation));
        }
    }

    private void loadImage(String name, boolean background, long generation)
    {
        BufferedImage image = null;
        try
        {
            image = LootImages.read(plugin.imageDirectory().joinSegment(name), background);
        }
        catch (Exception e)
        {
            log.debug("Unable to load custom image; select it again using Browse", e);
        }
        synchronized (this)
        {
            if (background && generation == backgroundGeneration) backgroundImage = image;
            if (!background && generation == npcGeneration) npcImage = image;
        }
    }

    // Draw text with optional shadow and outline.
    private void drawStyledText(
            Graphics2D graphics,
            String text,
            int x,
            int y)
    {
        drawStyledText(graphics, text, x, y, config.textColor());
    }

    private void drawStyledText(Graphics2D graphics, String text, int x, int y, Color color)
    {
        int thickness = Math.max(
                1,
                Math.min(4, config.effectThickness())
        );

        Graphics2D g =
                (Graphics2D) graphics.create();

        try
        {
            if (config.textShadow())
            {
                g.setColor(config.effectColor());

                g.drawString(
                        text,
                        x + thickness,
                        y + thickness
                );
            }

            if (config.textOutline())
            {
                GlyphVector glyphs = g.getFont()
                        .createGlyphVector(
                                g.getFontRenderContext(),
                                text
                        );

                Shape outline =
                        glyphs.getOutline(x, y);

                g.setColor(config.effectColor());

                g.setStroke(new BasicStroke(
                        thickness * 2.0f,
                        BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND
                ));

                g.draw(outline);

                g.setColor(color);
                g.fill(outline);
            }
            else
            {
                g.setColor(color);
                g.drawString(text, x, y);
            }
        }
        finally
        {
            g.dispose();
        }
    }

    private static final double[] PROBABILITY_STOPS = {0, 50, 63, 86, 99, 100};
    private static final Color[] PROBABILITY_COLORS = {
            new Color(53, 204, 69), new Color(244, 208, 63),
            new Color(255, 152, 31), new Color(255, 64, 64),
            new Color(196, 90, 255), new Color(196, 90, 255)
    };

    private Color probabilityColor(String text)
    {
        if (!config.dynamicProbabilityColors()) return config.textColor();
        if ("N/A".equals(text)) return Color.GRAY;
        double value;
        try { value = Double.parseDouble(text.replace("%", "")); }
        catch (NumberFormatException e) { return Color.GRAY; }
        if (!Double.isFinite(value)) return Color.GRAY;
        value = Math.max(0, Math.min(100, value));
        for (int i = 1; i < PROBABILITY_STOPS.length; i++)
        {
            if (value <= PROBABILITY_STOPS[i])
            {
                double t = (value - PROBABILITY_STOPS[i - 1]) /
                        (PROBABILITY_STOPS[i] - PROBABILITY_STOPS[i - 1]);
                Color a = PROBABILITY_COLORS[i - 1], b = PROBABILITY_COLORS[i];
                return new Color((int) Math.round(a.getRed() + t * (b.getRed() - a.getRed())),
                        (int) Math.round(a.getGreen() + t * (b.getGreen() - a.getGreen())),
                        (int) Math.round(a.getBlue() + t * (b.getBlue() - a.getBlue())));
            }
        }
        return PROBABILITY_COLORS[PROBABILITY_COLORS.length - 1];
    }

    @Override
    public Dimension render(Graphics2D graphics)
    {
        int width = config.overlayWidth();
        int height = config.overlayHeight();

        requestImages();
        BufferedImage backgroundImage = this.backgroundImage;
        BufferedImage npcImage = this.npcImage;

        Graphics2D g =
                (Graphics2D) graphics.create();

        try
        {
            g.clipRect(0, 0, width, height);

            if (backgroundImage == null && config.backgroundStyle() == LootHudConfig.BackgroundStyle.MODERN) {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new java.awt.GradientPaint(0,0,config.backgroundColor().brighter(),0,height,config.backgroundColor().darker()));
                g.fillRoundRect(0,0,width,height,12,12);
                g.setColor(new java.awt.Color(100,100,100));
                g.drawRoundRect(0,0,width-1,height-1,12,12);
                g.setColor(new java.awt.Color(255,152,31));
                g.fillRoundRect(2,5,3,height-10,3,3);
            } else if (backgroundImage == null && config.backgroundStyle() == LootHudConfig.BackgroundStyle.CLASSIC) {
                g.setColor(config.backgroundColor()); g.fillRect(0,0,width,height);
            }

            if (backgroundImage != null)
            {
                g.drawImage(
                        backgroundImage,
                        0, 0, width, height,
                        null
                );
            }

            if (plugin == null)
            {
                return new Dimension(width, height);
            }

            g.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON
            );

            g.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON
            );

            g.setFont(new Font(
                    "Arial",
                    Font.BOLD,
                    config.fontSize()
            ));

            FontMetrics metrics = g.getFontMetrics();

            int textY = (
                    height + metrics.getAscent()
                            - metrics.getDescent()
            ) / 2;

            int effectPadding =
                    config.textOutline()
                            || config.textShadow()
                            ? Math.max(
                            1,
                            Math.min(
                                    4,
                                    config.effectThickness()
                            )
                    )
                            : 0;

            int x = 8;

            String npcName =
                    config.trackedNpc().trim();

            int kc = plugin.getKillCount(npcName);

            String kcText =
                    String.format("%,d", kc);

            if (config.showKcLabel())
            {
                kcText += " KC";
            }

            if (npcImage != null)
            {
                int npcSize = Math.min(
                        config.npcIconSize(),
                        height
                );

                double scale = Math.min(
                        (double) npcSize
                                / npcImage.getWidth(),
                        (double) npcSize
                                / npcImage.getHeight()
                );

                int npcWidth = Math.max(
                        1,
                        (int) (
                                npcImage.getWidth() * scale
                        )
                );

                int npcHeight = Math.max(
                        1,
                        (int) (
                                npcImage.getHeight() * scale
                        )
                );

                int npcY =
                        (height - npcHeight) / 2;

                g.drawImage(
                        npcImage,
                        x,
                        npcY,
                        npcWidth,
                        npcHeight,
                        null
                );

                x += npcWidth + 4 + effectPadding;
            }
            else
            {
                kcText = npcName + ": " + kcText;
            }

            drawStyledText(g, kcText, x, textY);

            x += metrics.stringWidth(kcText)
                    + config.itemSpacing()
                    + effectPadding;

            int iconSize = Math.min(
                    config.iconSize(),
                    height
            );

            int iconY = (height - iconSize) / 2;

            // Measure the right-hand section before drawing ordinary loot.
            java.util.List<LootHudPlugin.ProbabilityDrop> probabilityEntries = new java.util.ArrayList<>();
            java.util.List<String> probabilityTexts = new java.util.ArrayList<>();
            int rightEdge = width - 8 - effectPadding;
            int probabilityWidth = 0;
            int spacing = config.itemSpacing();
            int dividerGap = 8;
            if (config.dropProbability())
            {
                for (LootHudPlugin.ProbabilityDrop drop : plugin.probabilityDrops(npcName))
                {
                    if (!drop.enabled) continue;
                    String text = plugin.probabilityText(npcName, drop);
                    int entryWidth = iconSize + 4 + effectPadding + metrics.stringWidth(text);
                    int extra = entryWidth + (probabilityEntries.isEmpty() ? 0 : spacing + effectPadding);
                    if (rightEdge - probabilityWidth - extra - dividerGap * 2 - 1 < x) break;
                    probabilityEntries.add(drop);
                    probabilityTexts.add(text);
                    probabilityWidth += extra;
                }
            }
            int probabilityStart = rightEdge - probabilityWidth;
            int lootLimit = probabilityEntries.isEmpty() ? width : probabilityStart - dividerGap * 2 - 1;

            String[] itemIds =
                    config.trackedItems().split(",");

            java.util.List<Integer> selected = new java.util.ArrayList<>();
            for (String idText : itemIds)
            {
                int itemId;

                try
                {
                    itemId = Integer.parseInt(
                            idText.trim()
                    );
                }
                catch (NumberFormatException e)
                {
                    continue;
                }

                if (itemId == 0 || itemId == Integer.MIN_VALUE)
                {
                    continue;
                }

                if (!selected.contains(itemId)) selected.add(itemId);
            }
            for (LootHudPlugin.DisplayItem entry : plugin.displayLoot(npcName, selected)) {
                int itemId = entry.id;
                long quantity = entry.quantity;

                String quantityText =
                        plugin.formatQuantity(itemId, quantity);

                int requiredWidth = iconSize
                        + 4
                        + metrics.stringWidth(quantityText)
                        + effectPadding * 2;

                if (x + requiredWidth > lootLimit)
                {
                    break;
                }

                BufferedImage itemImage =
                        itemManager.getImage(itemId, config.maxStacks() ? Integer.MAX_VALUE : 1, false);

                if (itemImage != null)
                {
                    g.drawImage(
                            itemImage,
                            x,
                            iconY,
                            iconSize,
                            iconSize,
                            null
                    );
                }

                x += iconSize + 4 + effectPadding;

                drawStyledText(
                        g,
                        quantityText,
                        x,
                        textY
                );

                x += metrics.stringWidth(quantityText)
                        + config.itemSpacing()
                        + effectPadding;
            }

            if (!probabilityEntries.isEmpty())
            {
                int dividerX = probabilityStart - dividerGap;
                g.setColor(new Color(130, 130, 130, 180));
                g.drawLine(dividerX, 5, dividerX, height - 6);
                int px = probabilityStart;
                for (int i = 0; i < probabilityEntries.size(); i++)
                {
                    LootHudPlugin.ProbabilityDrop drop = probabilityEntries.get(i);
                    String text = probabilityTexts.get(i);
                    BufferedImage image = itemManager.getImage(drop.id);
                    if (image != null) g.drawImage(image, px, iconY, iconSize, iconSize, null);
                    px += iconSize + 4 + effectPadding;
                    drawStyledText(g, text, px, textY, probabilityColor(text));
                    px += metrics.stringWidth(text) + spacing + effectPadding;
                }
            }
            return new Dimension(width, height);
        }
        finally
        {
            g.dispose();
        }
    }
}
