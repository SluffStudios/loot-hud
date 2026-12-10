package com.loothud;

import com.google.inject.Provides;
import com.google.gson.Gson;

import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.http.api.loottracker.LootRecordType;
import net.runelite.client.util.ImageUtil;
import java.io.IOException;
@Slf4j
@PluginDescriptor(
        name = "Loot HUD",
        internalName = "loot-display",
        description = "A fully customizable loot overlay displaying NPC kill counts and cumulative item quantities in real time."
)
public class LootHudPlugin extends Plugin
{
    @Inject
    private Client client;

    @Inject
    private OverlayManager overlayManager;

    @Inject
    private LootOverlay lootOverlay;

    @Inject
    private LootHudConfig config;

    @Inject
    private ConfigManager configManager;

    @Inject
    private ItemManager itemManager;

    @Inject
    private ClientToolbar clientToolbar;

    @Inject
    private ClientThread clientThread;

    @Inject
    private Gson gson;

    private LootPanel lootPanel;
    private NavigationButton navigationButton;

    private volatile boolean active;

    private String loadedProfile = null;

    private final Map<String, Integer> killCounts =
            new ConcurrentHashMap<>();

    private final Map<String, Map<Integer, Long>> lootTotals =
            new ConcurrentHashMap<>();

    private final Map<Integer, String> itemNames =
            new ConcurrentHashMap<>();

    private static class StoredLoot
    {
        String type;
        String name;
        int kills;
        long[] drops;
    }

    @Override
    protected void startUp() throws Exception
    {
        active = true;

        lootOverlay.setPlugin(this);
        lootOverlay.startImages();
        overlayManager.add(lootOverlay);

        lootPanel = new LootPanel(
                this,
                configManager,
                config,
                itemManager
        );

        navigationButton = NavigationButton.builder()
                .tooltip("Loot HUD")
                .icon(createSidebarIcon())
                .priority(8)
                .panel(lootPanel)
                .build();

        clientToolbar.addNavigation(navigationButton);

        clientThread.invokeLater(this::loadHistoricalLoot);

        log.debug("Detailed Loot Tracker started!");
    }

    @Override
    protected void shutDown() throws Exception
    {
        active = false;
        lootOverlay.stopImages();

        overlayManager.remove(lootOverlay);

        if (navigationButton != null)
        {
            clientToolbar.removeNavigation(navigationButton);
        }

        navigationButton = null;
        lootPanel = null;

        clearLootData();
    }

    @Subscribe
    public void onRuneScapeProfileChanged(
            RuneScapeProfileChanged event)
    {
        clientThread.invokeLater(() ->
        {
            if (!active)
            {
                return;
            }

            String profile = configManager.getRSProfileKey();

            if (profile == null
                    || !profile.equals(loadedProfile))
            {
                clearLootData();
                loadHistoricalLoot();
            }
        });
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event)
    {
        if (event.getGameState() == GameState.LOGGED_IN)
        {
            clientThread.invokeLater(
                    this::loadHistoricalLoot
            );
        }
        else if (event.getGameState() == GameState.LOGIN_SCREEN)
        {
            clearLootData();
            refreshPanel();
        }
    }

    private void clearLootData()
    {
        loadedProfile = null;

        killCounts.clear();
        lootTotals.clear();
        itemNames.clear();
    }

    private void loadHistoricalLoot()
    {
        if (!active)
        {
            return;
        }

        if (client.getGameState() != GameState.LOGGED_IN)
        {
            return;
        }

        String profile = configManager.getRSProfileKey();

        if (profile == null)
        {
            return;
        }

        // Do not reload history if this account
        // has already been imported.
        if (profile.equals(loadedProfile))
        {
            return;
        }

        clearLootData();

        for (String key :
                configManager.getRSProfileConfigurationKeys(
                        "loottracker",
                        profile,
                        "drops_NPC_"))
        {
            try
            {
                String json = configManager.getConfiguration(
                        "loottracker",
                        profile,
                        key
                );

                if (json == null || json.isEmpty())
                {
                    continue;
                }

                StoredLoot record =
                        gson.fromJson(json, StoredLoot.class);

                if (record == null
                        || record.name == null
                        || !"NPC".equals(record.type))
                {
                    continue;
                }

                killCounts.put(
                        record.name,
                        record.kills
                );

                Map<Integer, Long> items =
                        new ConcurrentHashMap<>();

                if (record.drops != null)
                {
                    for (int i = 0;
                         i + 1 < record.drops.length;
                         i += 2)
                    {
                        int itemId = (int) record.drops[i];
                        long quantity = record.drops[i + 1];

                        items.merge(
                                itemId,
                                quantity,
                                Long::sum
                        );

                        cacheItemName(itemId);
                    }
                }

                lootTotals.put(record.name, items);
            }
            catch (Exception e)
            {
                log.warn(
                        "Unable to import loot record: {}",
                        key,
                        e
                );
            }
        }

        loadedProfile = profile;

        log.debug(
                "Historical loot imported from {} NPCs",
                killCounts.size()
        );

        refreshPanel();
    }

    @Subscribe
    public void onLootReceived(LootReceived event)
    {
        if (!active)
        {
            return;
        }

        if (event.getType() != LootRecordType.NPC)
        {
            return;
        }

        if (client.getGameState() != GameState.LOGGED_IN)
        {
            return;
        }

        String profile = configManager.getRSProfileKey();

        if (profile == null)
        {
            return;
        }

        // Ensure historical loot belongs to
        // the currently logged-in account.
        if (!profile.equals(loadedProfile))
        {
            loadHistoricalLoot();

            // Avoid counting this event twice if it
            // was already included in the import.
            return;
        }

        String npcName = event.getName();

        // Immediately increase the kill count.
        int kc = killCounts.merge(
                npcName,
                event.getAmount(),
                Integer::sum
        );

        Map<Integer, Long> items =
                lootTotals.computeIfAbsent(
                        npcName,
                        key -> new ConcurrentHashMap<>()
                );

        // Immediately increase item quantities.
        for (ItemStack item : event.getItems())
        {
            int itemId = item.getId();
            int quantity = item.getQuantity();

            long total = items.merge(
                    itemId,
                    (long) quantity,
                    Long::sum
            );

            cacheItemName(itemId);

            log.debug(
                    "Item: {} | Received: {} | Total: {}",
                    getTrackedItemName(itemId),
                    quantity,
                    total
            );
        }

        log.debug(
                "LIVE UPDATE: {} | Total KC: {}",
                npcName,
                kc
        );

        refreshPanel();
    }

    private void cacheItemName(int itemId)
    {
        if (!itemNames.containsKey(itemId))
        {
            String itemName = itemManager
                    .getItemComposition(itemId)
                    .getName();

            itemNames.put(itemId, itemName);
        }
    }

    private void refreshPanel()
    {
        SwingUtilities.invokeLater(() ->
        {
            if (active && lootPanel != null)
            {
                lootPanel.refresh();
            }
        });
    }

    private BufferedImage createSidebarIcon()
    {
        return ImageUtil.loadImageResource(
                LootHudPlugin.class,
                "/loot_hud_icon.png"
        );
    }

    net.runelite.client.util.Filepath imageDirectory()throws IOException
    {
        return getPluginDirectory();
    }

    boolean isImagePanelActive(LootPanel panel)
    {
        return active && lootPanel == panel;
    }

    public int getKillCount(String npcName)
    {
        return killCounts.getOrDefault(npcName, 0);
    }

    public long getItemQuantity(
            String npcName,
            int itemId)
    {
        Map<Integer, Long> items =
                lootTotals.get(npcName);

        if (items == null)
        {
            return 0;
        }

        return items.getOrDefault(itemId, 0L);
    }

    public Set<String> getTrackedNpcs()
    {
        return new HashSet<>(killCounts.keySet());
    }

    public Map<Integer, Long> getLootTotals(String npcName)
    {
        Map<Integer, Long> items =
                lootTotals.get(npcName);

        if (items == null)
        {
            return new TreeMap<>();
        }

        return new TreeMap<>(items);
    }

    public String getTrackedItemName(int itemId)
    {
        return itemNames.getOrDefault(
                itemId,
                "Item " + itemId
        );
    }

    @Provides
    LootHudConfig provideConfig(ConfigManager configManager)
    {
        return configManager.getConfig(LootHudConfig.class);
    }
}
