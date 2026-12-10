package com.loothud;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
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

    private BufferedImage backgroundImage;
    private String lastImagePath = null;

    private BufferedImage npcImage;
    private String lastNpcImagePath = null;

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

    private void loadBackground()
    {
        String path = config.backgroundPath()
                .trim()
                .replace("\"", "");

        if (path.equals(lastImagePath))
        {
            return;
        }

        lastImagePath = path;
        backgroundImage = null;

        if (path.isEmpty())
        {
            return;
        }

        try
        {
            File file = new File(path);

            if (!file.isFile())
            {
                log.error(
                        "Background file not found: {}",
                        path
                );
                return;
            }

            backgroundImage = ImageIO.read(file);

            if (backgroundImage == null)
            {
                log.error(
                        "Invalid background image: {}",
                        path
                );
            }
        }
        catch (Exception e)
        {
            log.error(
                    "Unable to load background image",
                    e
            );
        }
    }

    private void loadNpcImage()
    {
        String path = config.npcImagePath()
                .trim()
                .replace("\"", "");

        if (path.equals(lastNpcImagePath))
        {
            return;
        }

        lastNpcImagePath = path;
        npcImage = null;

        if (path.isEmpty())
        {
            return;
        }

        try
        {
            File file = new File(path);

            if (!file.isFile())
            {
                log.error(
                        "NPC image not found: {}",
                        path
                );
                return;
            }

            npcImage = ImageIO.read(file);

            if (npcImage == null)
            {
                log.error(
                        "Invalid NPC image: {}",
                        path
                );
            }
        }
        catch (Exception e)
        {
            log.error(
                    "Unable to load NPC image",
                    e
            );
        }
    }

    // Draw text with optional shadow and outline.
    private void drawStyledText(
            Graphics2D graphics,
            String text,
            int x,
            int y)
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

                g.setColor(config.textColor());
                g.fill(outline);
            }
            else
            {
                g.setColor(config.textColor());
                g.drawString(text, x, y);
            }
        }
        finally
        {
            g.dispose();
        }
    }

    @Override
    public Dimension render(Graphics2D graphics)
    {
        int width = config.overlayWidth();
        int height = config.overlayHeight();

        loadBackground();
        loadNpcImage();

        Graphics2D g =
                (Graphics2D) graphics.create();

        try
        {
            g.clipRect(0, 0, width, height);

            g.setColor(config.backgroundColor());
            g.fillRect(0, 0, width, height);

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

            String[] itemIds =
                    config.trackedItems().split(",");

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

                if (itemId <= 0)
                {
                    continue;
                }

                long quantity =
                        plugin.getItemQuantity(
                                npcName,
                                itemId
                        );

                String quantityText =
                        String.format("%,d", quantity);

                int requiredWidth = iconSize
                        + 4
                        + metrics.stringWidth(quantityText)
                        + effectPadding * 2;

                if (x + requiredWidth > width)
                {
                    break;
                }

                BufferedImage itemImage =
                        itemManager.getImage(itemId);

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

            return new Dimension(width, height);
        }
        finally
        {
            g.dispose();
        }
    }
}