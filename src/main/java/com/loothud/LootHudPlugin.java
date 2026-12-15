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
import net.runelite.api.NPC;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.ActorDeath;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.HitsplatID;
import net.runelite.api.ItemComposition;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemVariationMapping;
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.regex.Pattern;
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

    private final Set<Integer> stackable = ConcurrentHashMap.newKeySet();
    private final Map<Integer, Integer> unnoted = new ConcurrentHashMap<>();
    private final Map<Integer, int[]> doses = new ConcurrentHashMap<>();
    private static final Pattern DOSE = Pattern.compile("^(.+)\\(([1-4])\\)$");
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

    // Read cache item definitions on the client thread, not Swing's EDT.
    void searchProbabilityItems(String query, java.util.function.Consumer<java.util.List<Map.Entry<Integer, String>>> callback)
    {
        String needle = query.toLowerCase(java.util.Locale.ROOT);
        clientThread.invokeLater(() -> {
            if (!active || client.getGameState() != GameState.LOGGED_IN) {
                SwingUtilities.invokeLater(() -> callback.accept(Collections.emptyList()));
                return;
            }
            java.util.List<Map.Entry<Integer, String>> results = new java.util.ArrayList<>();
            int count = client.getItemCount();
            for (int id = 0; id < count; id++) {
                ItemComposition item = itemManager.getItemComposition(id);
                if (item == null || item.getNote() != -1 || item.getPlaceholderTemplateId() != -1) continue;
                String name = item.getName();
                if (name == null || name.equalsIgnoreCase("null") || !name.toLowerCase(java.util.Locale.ROOT).contains(needle)) continue;
                results.add(new java.util.AbstractMap.SimpleImmutableEntry<>(id, name));
            }
            results.sort(java.util.Comparator.<Map.Entry<Integer, String>>comparingInt(e -> e.getValue().equalsIgnoreCase(query) ? 0 : 1)
                    .thenComparing(Map.Entry::getValue, String.CASE_INSENSITIVE_ORDER).thenComparingInt(Map.Entry::getKey));
            SwingUtilities.invokeLater(() -> callback.accept(results));
        });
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
        unnoted.clear();
        stackable.clear();
        doses.clear();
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

        // Preserve the independent baseline before updating Loot Tracker totals.
        int previousIndependent = getKillCount(npcName);
        // Immediately increase the kill count.
        int kc = killCounts.merge(
                npcName,
                event.getAmount(),
                Integer::sum
        );

        if (config.independentKc()) setKillCount(npcName, previousIndependent + event.getAmount());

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
            recordLastDrop(npcName, itemId, kc);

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
            ItemComposition item = itemManager.getItemComposition(itemId);
            if (item.isStackable()) stackable.add(itemId);
            int base = item.getNote() != -1 ? item.getLinkedNoteId() : itemId;
            unnoted.put(itemId, base);
            if (base != itemId) cacheItemName(base);
            java.util.regex.Matcher m = DOSE.matcher(itemName);
            if (base == itemId && m.matches())
            {
                String name = m.group(1);
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                if (java.util.Arrays.asList(item.getInventoryActions()).contains("Drink"))
                {
                    int[] variants = new int[5];
                    for (int id : ItemVariationMapping.getVariations(ItemVariationMapping.map(itemId)))
                    {
                        java.util.regex.Matcher v = DOSE.matcher(itemManager.getItemComposition(id).getName());
                        if (v.matches() && name.equals(v.group(1)))
                            variants[Integer.parseInt(v.group(2))] = id;
                    }
                    variants[Integer.parseInt(m.group(2))] = itemId;
                    int max = 4; while (max > 0 && variants[max] == 0) max--;
                    if (max > 1 && variants[1] != 0)
                    {
                        for (int i=1;i<=max;i++) if (variants[i]!=0) {
                            doses.put(variants[i], new int[]{variants[max],i,max,variants[1],variants[2],variants[3]});

                        }
                    }
                }
            }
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
        int loot = killCounts.getOrDefault(npcName, 0);
        if (!config.independentKc() || loadedProfile == null) return loot;
        String value = configManager.getConfiguration("detailedloottracker", kcKey(npcName));
        try { return value == null ? loot : Integer.parseInt(value); }
        catch (NumberFormatException e) { return loot; }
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

    private String kcKey(String npc) { return "independent_" + loadedProfile + "_" + npc; }
    public void setKillCount(String npc, Integer count) {
        if (loadedProfile == null || !loadedProfile.equals(configManager.getRSProfileKey())) return;
        if (count == null) configManager.unsetConfiguration("detailedloottracker", kcKey(npc));
        else configManager.setConfiguration("detailedloottracker", kcKey(npc), count);
        refreshPanel();
    }
    @Subscribe public void onHitsplatApplied(HitsplatApplied e) {
        if (!active || !(e.getActor() instanceof NPC) || loadedProfile == null) return;
        NPC npc = (NPC)e.getActor();
        String name = npc.getName();
        if (name == null) return;
        if (!e.getHitsplat().isMine()) {
            return;
        }
        if (config.autoSwitch() && !name.equals(config.trackedNpc())) {
            SwingUtilities.invokeLater(() -> { if (active && lootPanel != null && config.autoSwitch()) lootPanel.selectNpc(name); });
        }
    }
    // Death alone does not establish ownership. Count only confirmed loot events.
    @Subscribe public void onConfigChanged(ConfigChanged e) {
        if ("detailedloottracker".equals(e.getGroup()) && java.util.Arrays.asList("unnote","combineDoses","fullPotionsOnly","maxStacks","independentKc","dropProbability").contains(e.getKey())) {
            refreshPanel();
        }
    }
    public static final class DisplayItem {
        public final int id;
        public final long quantity;
        DisplayItem(int id, long quantity) { this.id = id; this.quantity = quantity; }
    }
    public String formatQuantity(int id, long quantity) {
        if (stackable.contains(id)) {
            if (quantity >= 10_000_000) return (quantity / 1_000_000) + "M";
            if (quantity >= 100_000) return (quantity / 1_000) + "K";
            return Long.toString(quantity);
        }
        return String.format("%,d", quantity);
    }
    private int[] family(int raw) {
        return doses.get(config.unnote() ? unnoted.getOrDefault(raw, raw) : raw);
    }
    private long totalDoses(Map<Integer, Long> totals, int maxId) {
        long count = 0;
        for (Map.Entry<Integer, Long> e : totals.entrySet()) {
            int[] d = family(e.getKey());
            if (d != null && d[0] == maxId) count += e.getValue() * d[1];
        }
        return count;
    }
    public Map<Integer, Long> sidebarLoot(String npc) {
        Map<Integer, Long> totals = getLootTotals(npc);
        Map<Integer, Long> result = new LinkedHashMap<>(totals);
        if (config.combineDoses()) {
            for (int raw : totals.keySet()) {
                int[] d = family(raw);
                if (d != null) result.putIfAbsent(-d[0], totalDoses(totals, d[0]) / d[2]);
            }
        }
        return result;
    }
    public String sidebarName(int id) {
        if (id > 0) return getTrackedItemName(id);
        return getTrackedItemName(-id).replaceFirst("\\([1-4]\\)$", "") + " (Combined)";
    }
    public String sidebarQuantity(String npc, int id, long qty) {
        if (id > 0) return String.format("%,d", qty);
        return String.format("%,d full · %,d doses", qty, totalDoses(getLootTotals(npc), -id));
    }
    public java.util.List<DisplayItem> displayLoot(String npc, java.util.List<Integer> selected) {
        java.util.List<DisplayItem> result = new java.util.ArrayList<>();
        Map<Integer, Long> totals = getLootTotals(npc);
        Map<Integer, Long> rawEntries = new LinkedHashMap<>();
        for (int raw : selected) {
            if (raw > 0) {
                int id = config.unnote() ? unnoted.getOrDefault(raw, raw) : raw;
                rawEntries.merge(id, totals.getOrDefault(raw, 0L), Long::sum);
            }
        }
        for (int raw : selected) {
            if (raw > 0) {
                int id = config.unnote() ? unnoted.getOrDefault(raw, raw) : raw;
                Long qty = rawEntries.remove(id);
                if (qty != null) result.add(new DisplayItem(id, qty));
            } else if (config.combineDoses()) {
                int[] d = doses.get(-raw);
                if (d == null) continue;
                long count = totalDoses(totals, -raw);
                if (count / d[2] > 0) result.add(new DisplayItem(-raw, count / d[2]));
                if (!config.fullPotionsOnly()) {
                    int rem = (int)(count % d[2]);
                    for (int i = rem; i > 0; i--) {
                        if (d[i+2] != 0 && rem >= i) {
                            result.add(new DisplayItem(d[i+2], rem / i));
                            rem %= i;
                        }
                    }
                }
            }
        }
        return result;
    }
    // Separate confirmed-loot KC baseline keeps dry streaks stable across manual KC edits.
    private String probabilityKey(String npc, String suffix) {
        String profile = loadedProfile;
        if (profile == null || !profile.equals(configManager.getRSProfileKey())) return null;
        return "prob_" + profile + "_" + npc + "_" + suffix;
    }
    private void recordLastDrop(String npc, int id, int lootKc) {
        int base = unnoted.getOrDefault(id, id);
        String key = probabilityKey(npc, "last_" + base);
        if (key != null) configManager.setConfiguration("detailedloottracker", key,
                lootKc + ":" + getKillCount(npc));
    }
    private int[] lastDropRecord(String npc, int id) {
        String key = probabilityKey(npc, "last_" + unnoted.getOrDefault(id, id));
        String value = key == null ? null : configManager.getConfiguration("detailedloottracker", key);
        if (value == null) return null;
        try {
            String[] parts = value.split(":", 2);
            return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
        } catch (RuntimeException ex) { return null; }
    }
    public String lastReceived(String npc, int id) {
        int[] record = null;
        if (id > 0) record = lastDropRecord(npc, id);
        else {
            for (int raw : getLootTotals(npc).keySet()) {
                int[] d = family(raw);
                if (d == null || d[0] != -id) continue;
                int[] candidate = lastDropRecord(npc, raw);
                if (candidate != null && (record == null || candidate[0] > record[0])) record = candidate;
            }
        }
        return record == null ? "Unknown" : String.format("%,d KC", record[1]);
    }
    public String killsSinceLastDrop(String npc, int id) {
        int[] record = lastDropRecord(npc, id);
        if (record == null) return "Unknown";
        int count = killCounts.getOrDefault(npc, 0) - record[0];
        return count < 0 ? "Unknown" : String.format("%,d", count);
    }
    public static final class ProbabilityDrop {
        public int id;
        public String name;
        public double rate;
        public boolean since;
        public boolean enabled;
        public ProbabilityDrop(int id, String name, double rate, boolean since, boolean enabled) {
            this.id=id; this.name=name; this.rate=rate; this.since=since; this.enabled=enabled;
        }
    }
    public java.util.List<ProbabilityDrop> probabilityDrops(String npc) {
        String key = probabilityKey(npc,"trackers");
        String value = key == null ? null : configManager.getConfiguration("detailedloottracker",key);
        java.util.List<ProbabilityDrop> result = new java.util.ArrayList<>();
        if (value != null) try {
            ProbabilityDrop[] entries = gson.fromJson(value, ProbabilityDrop[].class);
            if (entries != null) for (ProbabilityDrop d : entries)
                if (d != null && d.id > 0 && Double.isFinite(d.rate) && d.rate >= 1) result.add(d);
        } catch (RuntimeException ex) { log.debug("Invalid probability configuration",ex); }
        return result;
    }
    public void saveProbabilityDrops(String npc, java.util.List<ProbabilityDrop> entries) {
        String key = probabilityKey(npc,"trackers");
        if (key != null) configManager.setConfiguration("detailedloottracker",key,gson.toJson(entries));
        refreshPanel();
    }
    public String probabilityText(String npc, ProbabilityDrop d) {
        int kills = getKillCount(npc);
        if (d.since) {
            String key = probabilityKey(npc,"last_" + unnoted.getOrDefault(d.id,d.id));
            String value = key == null ? null : configManager.getConfiguration("detailedloottracker",key);
            if (value == null) return "N/A";
            try { kills = killCounts.getOrDefault(npc,0) - Integer.parseInt(value.split(":",2)[0]); }
            catch (RuntimeException ex) { return "N/A"; }
            if (kills < 0) return "N/A";
        }
        double percent = kills <= 0 ? 0 : d.rate == 1 ? 100 : -100 * Math.expm1(kills * Math.log1p(-1 / d.rate));
        return String.format(java.util.Locale.ROOT,"%.1f%%",percent);
    }
    @Provides
    LootHudConfig provideConfig(ConfigManager configManager)
    {
        return configManager.getConfig(LootHudConfig.class);
    }
}
