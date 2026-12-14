package com.loothud;

import java.awt.Color;
import net.runelite.client.config.*;

@ConfigGroup("detailedloottracker")
public interface LootHudConfig extends Config
{
    @ConfigItem(
            keyName = "backgroundPath",
            name = "Background Image",
            description = "Full path to your custom PNG image",
            position = 0
    )
    default String backgroundPath()
    {
        return "";
    }

    @ConfigItem(
            keyName = "backgroundColor",
            name = "Background Color",
            description = "Color used when no image is selected",
            position = 1
    )
    default Color backgroundColor()
    {
        return new Color(25, 25, 25);
    }

    @Range(min = 100, max = 2000)
    @ConfigItem(
            keyName = "overlayWidth",
            name = "Overlay Width",
            description = "Width of the loot bar in pixels",
            position = 2
    )
    default int overlayWidth()
    {
        return 520;
    }

    @Range(min = 20, max = 150)
    @ConfigItem(
            keyName = "overlayHeight",
            name = "Overlay Height",
            description = "Height of the loot bar in pixels",
            position = 3
    )
    default int overlayHeight()
    {
        return 30;
    }

    @ConfigItem(
            keyName = "textColor",
            name = "Text Color",
            description = "Color of the overlay text",
            position = 4
    )
    default Color textColor()
    {
        return Color.WHITE;
    }

    @Range(min = 8, max = 40)
    @ConfigItem(
            keyName = "fontSize",
            name = "Font Size",
            description = "Size of the overlay text",
            position = 5
    )
    default int fontSize()
    {
        return 14;
    }

    @ConfigItem(
            keyName = "trackedNpc",
            name = "Tracked NPC",
            description = "Name of the NPC to track",
            position = 6,
            hidden = true
    )
    default String trackedNpc()
    {
        return "Cow";
    }

    @ConfigItem(
            keyName = "trackedItems",
            name = "Tracked Items",
            description = "Item IDs separated by commas",
            position = 7,
            hidden = true
    )
    default String trackedItems()
    {
        return "526,1739,2132";
    }

    @Range(min = 12, max = 64)
    @ConfigItem(
            keyName = "iconSize",
            name = "Icon Size",
            description = "Size of the item images",
            position = 8
    )
    default int iconSize()
    {
        return 24;
    }

    @Range(min = 0, max = 50)
    @ConfigItem(
            keyName = "itemSpacing",
            name = "Item Spacing",
            description = "Space between tracked items",
            position = 9
    )
    default int itemSpacing()
    {
        return 12;
    }

    @ConfigItem(
            keyName = "npcImagePath",
            name = "Custom NPC Image",
            description = "Path to a custom NPC image",
            position = 10
    )
    default String npcImagePath()
    {
        return "";
    }

    @Range(min = 12, max = 100)
    @ConfigItem(
            keyName = "npcIconSize",
            name = "NPC Icon Size",
            description = "Size of the NPC image in pixels",
            position = 11
    )
    default int npcIconSize()
    {
        return 28;
    }

    @ConfigItem(
            keyName = "showKcLabel",
            name = "Show KC Label",
            description = "Display KC next to the kill count",
            position = 12
    )
    default boolean showKcLabel()
    {
        return true;
    }

    @ConfigSection(
            name = "Text Effects",
            description = "Customize overlay text readability",
            position = 13
    )
    String textEffectsSection = "textEffectsSection";

    @ConfigItem(
            keyName = "textShadow",
            name = "Text Shadow",
            description = "Draw a shadow behind overlay text",
            section = textEffectsSection,
            position = 14
    )
    default boolean textShadow()
    {
        return false;
    }

    @ConfigItem(
            keyName = "textOutline",
            name = "Text Outline",
            description = "Draw an outline around overlay text",
            section = textEffectsSection,
            position = 15
    )
    default boolean textOutline()
    {
        return true;
    }

    @ConfigItem(
            keyName = "effectColor",
            name = "Effect Color",
            description = "Color of text shadows and outlines",
            section = textEffectsSection,
            position = 16
    )
    default Color effectColor()
    {
        return Color.BLACK;
    }

    @Range(min = 1, max = 4)
    @ConfigItem(
            keyName = "effectThickness",
            name = "Effect Thickness",
            description = "Thickness of the outline or shadow",
            section = textEffectsSection,
            position = 17
    )
    default int effectThickness()
    {
        return 1;
    }
    @ConfigItem(keyName="dropProbability", name="Drop probability", description="Show selected drop probability trackers", position=25)
    default boolean dropProbability() { return false; }
    @ConfigItem(keyName="dynamicProbabilityColors", name="Dynamic Probability Colors", description="Color probability text by cumulative drop chance", position=26)
    default boolean dynamicProbabilityColors() { return true; }
    public enum BackgroundStyle { MODERN, CLASSIC, TRANSPARENT }
    @ConfigItem(keyName="backgroundStyle", name="Background Style", description="Style when no custom image is selected", position=18)
    default BackgroundStyle backgroundStyle() { return BackgroundStyle.MODERN; }
    @ConfigItem(keyName="autoSwitch", name="Auto-switch NPC", description="Switch to the NPC you attack", position=19)
    default boolean autoSwitch() { return false; }
    @ConfigItem(keyName="unnote", name="Unnote items", description="Display noted items as unnoted", position=20)
    default boolean unnote() { return false; }
    @ConfigItem(keyName="combineDoses", name="Combine potion doses", description="Add selectable combined potion entries", position=21)
    default boolean combineDoses() { return false; }
    @ConfigItem(keyName="fullPotionsOnly", name="Only show full potions", description="Hide leftover doses in combined HUD entries", position=24)
    default boolean fullPotionsOnly() { return true; }
    @ConfigItem(keyName="maxStacks", name="Show max stacks", description="Use maximum stack sprite", position=22)
    default boolean maxStacks() { return false; }
    @ConfigItem(keyName="independentKc", name="Independent KC", description="Track player-associated NPC deaths separately", position=23)
    default boolean independentKc() { return false; }
}
