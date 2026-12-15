package com.loothud;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.image.BufferedImage;
import net.runelite.client.util.Filepath;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.PluginPanel;

public class LootPanel extends PluginPanel
{
    private static final String GROUP =
            "detailedloottracker";

    private static final Color ORANGE =
            new Color(255, 152, 31);

    private static final Color DARK =
            new Color(30, 30, 30);

    private static final Color ROW_COLOR =
            new Color(42, 42, 42);

    private static final Color SELECTED_COLOR =
            new Color(52, 52, 52);

    private final LootHudPlugin plugin;
    private final ConfigManager configManager;
    private final LootHudConfig config;
    private final ItemManager itemManager;

    private final JTextField npcSearch =
            new JTextField();

    private final JComboBox<String> npcSelector =
            new JComboBox<>();

    private final JLabel npcNameLabel =
            new JLabel();

    private final JLabel kcLabel =
            new JLabel("0");

    private final JLabel selectedCount =
            new JLabel("0 selected");

    private final JLabel imageLabel =
            new JLabel("No custom image");

    private final JCheckBox showKc =
            new JCheckBox("Show KC label");

    private final JSpinner npcSize =
            new JSpinner(
                    new SpinnerNumberModel(
                            28, 12, 100, 1
                    )
            );

    private final JPanel customizationPanel =
            new JPanel();

    private final JPanel probabilityPanel = new JPanel();
    private final JPanel itemList =
            new JPanel();

    private final JComboBox<String> favorites = new JComboBox<>();
    private final JButton favoriteButton = new JButton("Add favorite");
    private boolean refreshing = false;
    private Set<String> favoriteNames() {
        Set<String> names = new TreeSet<>();
        if (currentProfile != null) {
            String value = configManager.getConfiguration(GROUP,"favorites_"+currentProfile);
            if (value != null && !value.isEmpty()) Collections.addAll(names,value.split("\\|"));
        }
        return names;
    }


    private String currentNpc;
    private String currentProfile;

    public LootPanel(
            LootHudPlugin plugin,
            ConfigManager configManager,
            LootHudConfig config,
            ItemManager itemManager)
    {
        this.plugin = plugin;
        this.configManager = configManager;
        this.config = config;
        this.itemManager = itemManager;

        setLayout(new BorderLayout());
        setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel content = new JPanel();

        content.setLayout(
                new BoxLayout(
                        content,
                        BoxLayout.Y_AXIS
                )
        );

        JLabel title =
                new JLabel("Loot HUD");

        title.setForeground(ORANGE);

        title.setFont(
                title.getFont().deriveFont(
                        Font.BOLD, 15f
                )
        );

        title.setAlignmentX(LEFT_ALIGNMENT);

        content.add(title);
        content.add(Box.createVerticalStrut(12));

        // NPC search section
        JLabel searchLabel =
                new JLabel("Search NPCs");

        searchLabel.setAlignmentX(LEFT_ALIGNMENT);
        content.add(searchLabel);

        npcSearch.setToolTipText(
                "Type to filter tracked NPCs"
        );

        npcSearch.setMaximumSize(
                new Dimension(
                        Integer.MAX_VALUE, 28
                )
        );

        npcSearch.setAlignmentX(LEFT_ALIGNMENT);

        content.add(npcSearch);
        content.add(Box.createVerticalStrut(5));

        npcSelector.setMaximumSize(
                new Dimension(
                        Integer.MAX_VALUE, 28
                )
        );

        npcSelector.setAlignmentX(LEFT_ALIGNMENT);

        content.add(npcSelector);
        favorites.setMaximumSize(new Dimension(Integer.MAX_VALUE,28));
        favorites.setAlignmentX(LEFT_ALIGNMENT);
        content.add(new JLabel("Favorite NPCs"));
        content.add(favorites);
        content.add(favoriteButton);
        favoriteButton.addActionListener(e -> {
            if (currentProfile == null) return;
            Set<String> names = favoriteNames();
            String npc = config.trackedNpc();
            if (!names.remove(npc)) names.add(npc);
            configManager.setConfiguration(GROUP,"favorites_"+currentProfile,String.join("|",names));
            refresh();
        });
        favorites.addActionListener(e -> { if (!refreshing && favorites.getSelectedItem()!=null) selectNpc((String)favorites.getSelectedItem()); });
        JButton editKc = new JButton("Edit KC");
        JButton resetKc = new JButton("Reset KC to Loot Tracker");
        content.add(editKc); content.add(resetKc);
        editKc.addActionListener(e -> {
            if (!config.independentKc()) { JOptionPane.showMessageDialog(this,"Enable Independent KC in settings first."); return; }
            String value = JOptionPane.showInputDialog(this,"Actual kill count",plugin.getKillCount(config.trackedNpc()));
            if (value == null) return;
            try { int count = Integer.parseInt(value.trim()); if(count<0) throw new NumberFormatException(); plugin.setKillCount(config.trackedNpc(),count); }
            catch(NumberFormatException ex) { JOptionPane.showMessageDialog(this,"Enter a non-negative whole number."); }
        });
        resetKc.addActionListener(e -> { if(JOptionPane.showConfirmDialog(this,"Reset independent KC?","Reset KC",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION) plugin.setKillCount(config.trackedNpc(),null); });
        content.add(Box.createVerticalStrut(10));

        // NPC summary card
        JPanel summary =
                new JPanel(new BorderLayout());

        summary.setBackground(DARK);

        summary.setBorder(
                new EmptyBorder(10, 10, 10, 10)
        );

        JPanel npcDetails = new JPanel();

        npcDetails.setOpaque(false);

        npcDetails.setLayout(
                new BoxLayout(
                        npcDetails,
                        BoxLayout.Y_AXIS
                )
        );

        npcNameLabel.setFont(
                npcNameLabel.getFont().deriveFont(
                        Font.BOLD, 13f
                )
        );

        JLabel recordedKills =
                new JLabel("Recorded kills");

        recordedKills.setForeground(Color.GRAY);

        npcDetails.add(npcNameLabel);
        npcDetails.add(recordedKills);

        kcLabel.setForeground(ORANGE);

        kcLabel.setFont(
                kcLabel.getFont().deriveFont(
                        Font.BOLD, 20f
                )
        );

        summary.add(
                npcDetails,
                BorderLayout.CENTER
        );

        summary.add(
                kcLabel,
                BorderLayout.EAST
        );

        summary.setAlignmentX(LEFT_ALIGNMENT);

        summary.setMaximumSize(
                new Dimension(
                        Integer.MAX_VALUE, 65
                )
        );

        content.add(summary);
        content.add(Box.createVerticalStrut(10));

        // Collapsible customization
        JButton customizeButton =
                new JButton("NPC Customization  +");

        customizeButton.setFocusPainted(false);

        customizeButton.setHorizontalAlignment(
                SwingConstants.LEFT
        );

        customizeButton.setAlignmentX(
                LEFT_ALIGNMENT
        );

        customizeButton.setMaximumSize(
                new Dimension(
                        Integer.MAX_VALUE, 30
                )
        );

        content.add(customizeButton);

        customizationPanel.setLayout(
                new BoxLayout(
                        customizationPanel,
                        BoxLayout.Y_AXIS
                )
        );

        customizationPanel.setBorder(
                new EmptyBorder(8, 4, 8, 4)
        );

        customizationPanel.setAlignmentX(
                LEFT_ALIGNMENT
        );

        JLabel customImageTitle =
                new JLabel("Custom NPC image");

        customizationPanel.add(customImageTitle);
        customizationPanel.add(imageLabel);

        JButton browseImage =
                new JButton("Browse");

        JButton clearImage =
                new JButton("Clear");

        JPanel imageButtons =
                new JPanel(
                        new FlowLayout(
                                FlowLayout.LEFT, 4, 3
                        )
                );

        imageButtons.setAlignmentX(
                LEFT_ALIGNMENT
        );

        imageButtons.add(browseImage);
        imageButtons.add(clearImage);

        customizationPanel.add(imageButtons);

        JPanel sizePanel =
                new JPanel(
                        new FlowLayout(
                                FlowLayout.LEFT, 4, 3
                        )
                );

        sizePanel.setAlignmentX(LEFT_ALIGNMENT);

        sizePanel.add(new JLabel("Image size:"));
        sizePanel.add(npcSize);

        customizationPanel.add(sizePanel);

        showKc.setAlignmentX(LEFT_ALIGNMENT);

        customizationPanel.add(showKc);

        customizationPanel.setVisible(false);

        content.add(customizationPanel);

        customizeButton.addActionListener(e ->
        {
            boolean visible =
                    !customizationPanel.isVisible();

            customizationPanel.setVisible(visible);

            customizeButton.setText(
                    visible
                            ? "NPC Customization  -"
                            : "NPC Customization  +"
            );

            revalidate();
            repaint();
        });

        content.add(Box.createVerticalStrut(12));

        // Loot section
        JPanel lootHeader =
                new JPanel(new BorderLayout());

        JLabel lootTitle =
                new JLabel("Displayed Loot");

        lootTitle.setFont(
                lootTitle.getFont().deriveFont(
                        Font.BOLD
                )
        );

        selectedCount.setForeground(Color.GRAY);

        lootHeader.add(
                lootTitle,
                BorderLayout.WEST
        );

        lootHeader.add(
                selectedCount,
                BorderLayout.EAST
        );

        lootHeader.setAlignmentX(LEFT_ALIGNMENT);

        content.add(lootHeader);

        JButton selectAll =
                new JButton("Select All");

        JButton deselectAll =
                new JButton("Clear");

        JPanel buttons =
                new JPanel(
                        new FlowLayout(
                                FlowLayout.LEFT, 4, 4
                        )
                );

        buttons.setAlignmentX(LEFT_ALIGNMENT);

        buttons.add(selectAll);
        buttons.add(deselectAll);

        content.add(buttons);

        itemList.setLayout(
                new BoxLayout(
                        itemList,
                        BoxLayout.Y_AXIS
                )
        );

        itemList.setAlignmentX(LEFT_ALIGNMENT);

        content.add(itemList);
        probabilityPanel.setLayout(new BoxLayout(probabilityPanel, BoxLayout.Y_AXIS));
        probabilityPanel.setAlignmentX(LEFT_ALIGNMENT);
        content.add(probabilityPanel);

        add(content, BorderLayout.NORTH);

        // Search as the user types
        npcSearch.getDocument().addDocumentListener(
                new DocumentListener()
                {
                    @Override
                    public void insertUpdate(
                            DocumentEvent e)
                    {
                        filterNpcList();
                    }

                    @Override
                    public void removeUpdate(
                            DocumentEvent e)
                    {
                        filterNpcList();
                    }

                    @Override
                    public void changedUpdate(
                            DocumentEvent e)
                    {
                        filterNpcList();
                    }
                }
        );

        // Press Enter to select the first result.
        npcSearch.addActionListener(e ->
        {
            if (npcSelector.getItemCount() > 0)
            {
                selectNpc(
                        npcSelector.getItemAt(0)
                );
            }
        });

        npcSelector.addActionListener(e ->
        {
            if (refreshing)
            {
                return;
            }

            String npc =
                    (String) npcSelector
                            .getSelectedItem();

            if (npc != null)
            {
                selectNpc(npc);
            }
        });

        browseImage.addActionListener(e -> chooseImage(false));
        JButton browseBackground = new JButton("Browse Background");
        JButton clearBackground = new JButton("Clear Background");
        customizationPanel.add(browseBackground);
        customizationPanel.add(clearBackground);
        browseBackground.addActionListener(e -> chooseImage(true));
        clearBackground.addActionListener(e -> configManager.setConfiguration(GROUP, "backgroundPath", ""));

        clearImage.addActionListener(e ->
        {
            configManager.setConfiguration(
                    GROUP,
                    "npcImagePath",
                    ""
            );

            saveNpcSettings();
            refresh();
        });

        npcSize.addChangeListener(e ->
        {
            if (refreshing)
            {
                return;
            }

            configManager.setConfiguration(
                    GROUP,
                    "npcIconSize",
                    (Integer) npcSize.getValue()
            );

            saveNpcSettings();
        });

        showKc.addActionListener(e ->
        {
            if (refreshing)
            {
                return;
            }

            configManager.setConfiguration(
                    GROUP,
                    "showKcLabel",
                    showKc.isSelected()
            );

            saveNpcSettings();
        });

        selectAll.addActionListener(e ->
        {
            List<Integer> selected =
                    getSelectedItems();

            for (Integer id :
                    plugin.getLootTotals(
                            config.trackedNpc()
                    ).keySet())
            {
                if (!selected.contains(id))
                {
                    selected.add(id);
                }
            }

            saveSelection(selected);
            refresh();
        });

        deselectAll.addActionListener(e ->
        {
            saveSelection(new ArrayList<>());
            refresh();
        });

        refresh();
    }

    private void chooseImage(boolean background)
    {
        List<Filepath> files = new Filepath.Chooser()
                .setIsOpen().setAcceptsFiles()
                .addExtensionFilter("PNG Images", "png")
                .showDialog(this);
        if (files == null || files.isEmpty()) return;
        String profile = currentProfile;
        String npc = currentNpc;
        new SwingWorker<String, Void>()
        {
            @Override
            protected String doInBackground() throws Exception
            {
                return LootImages.importImage(files.get(0), plugin.imageDirectory(), background);
            }

            @Override
            protected void done()
            {
                try
                {
                    String name = get();
                    if (!plugin.isImagePanelActive(LootPanel.this)) return;
                    if (!background && (!java.util.Objects.equals(profile, currentProfile)
                            || !java.util.Objects.equals(npc, currentNpc))) return;
                    configManager.setConfiguration(GROUP, background ? "backgroundPath" : "npcImagePath", name);
                    if (!background) saveNpcSettings();
                    refresh();
                }
                catch (Exception ex)
                {
                    if (plugin.isImagePanelActive(LootPanel.this))
                        JOptionPane.showMessageDialog(LootPanel.this,
                                "Choose a valid PNG within " + (background ? "2048 x 512" : "512 x 512") + " pixels and 4 MB.",
                                "Image not loaded", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    void selectNpc(String npc)
    {
        if (npc == null)
        {
            return;
        }

        if (!npc.equals(currentNpc))
        {
            saveNpcSettings();

            currentNpc = npc;

            configManager.setConfiguration(
                    GROUP,
                    "trackedNpc",
                    npc
            );

            loadNpcSettings();
            saveNpcSettings();
        }

        npcSearch.setText("");

        refresh();
    }

    private void filterNpcList()
    {
        boolean wasRefreshing = refreshing;

        refreshing = true;

        try
        {
            String query = npcSearch.getText()
                    .trim()
                    .toLowerCase(Locale.ROOT);

            String activeNpc =
                    config.trackedNpc();

            Set<String> names =
                    new TreeSet<>(
                            String.CASE_INSENSITIVE_ORDER
                    );

            names.addAll(plugin.getTrackedNpcs());
            names.add(activeNpc);

            npcSelector.removeAllItems();

            for (String name : names)
            {
                if (name.toLowerCase(Locale.ROOT)
                        .contains(query))
                {
                    npcSelector.addItem(name);
                }
            }

            // Searching does not change the overlay
            // until the user explicitly selects an NPC.
            if (activeNpc.toLowerCase(Locale.ROOT)
                    .contains(query))
            {
                npcSelector.setSelectedItem(
                        activeNpc
                );
            }
            else
            {
                npcSelector.setSelectedIndex(-1);
            }

            npcSelector.setToolTipText(
                    npcSelector.getItemCount() == 0
                            ? "No matching NPCs"
                            : "Select a matching NPC"
            );
        }
        finally
        {
            refreshing = wasRefreshing;
        }
    }

    private String settingsKey(String setting)
    {
        return "npc_"
                + currentProfile
                + "_"
                + currentNpc
                + "_"
                + setting;
    }

    private void saveNpcSettings()
    {
        if (currentProfile == null
                || currentNpc == null)
        {
            return;
        }

        if (!currentProfile.equals(
                configManager.getRSProfileKey()))
        {
            return;
        }

        configManager.setConfiguration(
                GROUP,
                settingsKey("items"),
                config.trackedItems()
        );

        configManager.setConfiguration(
                GROUP,
                settingsKey("image"),
                config.npcImagePath()
        );

        configManager.setConfiguration(
                GROUP,
                settingsKey("size"),
                config.npcIconSize()
        );

        configManager.setConfiguration(
                GROUP,
                settingsKey("showKc"),
                config.showKcLabel()
        );

        configManager.setConfiguration(
                GROUP,
                "lastNpc_" + currentProfile,
                currentNpc
        );
    }

    private String readSetting(
            String setting,
            String fallback)
    {
        String value =
                configManager.getConfiguration(
                        GROUP,
                        settingsKey(setting)
                );

        return value == null
                ? fallback
                : value;
    }

    private void loadNpcSettings()
    {
        if (currentProfile == null
                || currentNpc == null)
        {
            return;
        }

        configManager.setConfiguration(
                GROUP,
                "trackedItems",
                readSetting("items", "")
        );

        configManager.setConfiguration(
                GROUP,
                "npcImagePath",
                readSetting("image", "")
        );

        int size = 28;

        try
        {
            size = Integer.parseInt(
                    readSetting("size", "28")
            );
        }
        catch (NumberFormatException ignored)
        {
        }

        size = Math.max(
                12,
                Math.min(100, size)
        );

        configManager.setConfiguration(
                GROUP,
                "npcIconSize",
                size
        );

        configManager.setConfiguration(
                GROUP,
                "showKcLabel",
                Boolean.parseBoolean(
                        readSetting(
                                "showKc",
                                "true"
                        )
                )
        );
    }

    private List<Integer> getSelectedItems()
    {
        List<Integer> selected =
                new ArrayList<>();

        for (String value :
                config.trackedItems().split(","))
        {
            try
            {
                int id = Integer.parseInt(
                        value.trim()
                );

                if (id != 0 && id != Integer.MIN_VALUE
                        && !selected.contains(id))
                {
                    selected.add(id);
                }
            }
            catch (NumberFormatException ignored)
            {
            }
        }

        return selected;
    }

    private void saveSelection(
            List<Integer> selected)
    {
        String value = selected.stream()
                .map(String::valueOf)
                .collect(Collectors.joining(","));

        configManager.setConfiguration(
                GROUP,
                "trackedItems",
                value
        );

        saveNpcSettings();
    }

    private void moveItem(
            int itemId,
            int direction)
    {
        List<Integer> selected =
                getSelectedItems();

        int index =
                selected.indexOf(itemId);

        int newIndex =
                index + direction;

        if (index < 0
                || newIndex < 0
                || newIndex >= selected.size())
        {
            return;
        }

        Collections.swap(
                selected,
                index,
                newIndex
        );

        saveSelection(selected);
        refresh();
    }

    private JButton createArrowButton(
            String text,
            String tooltip)
    {
        JButton button = new JButton(text);

        button.setMargin(
                new Insets(0, 4, 0, 4)
        );

        button.setPreferredSize(
                new Dimension(22, 18)
        );

        button.setFocusPainted(false);
        button.setToolTipText(tooltip);

        return button;
    }

    private void refreshProbability(String npc) {
        probabilityPanel.removeAll();
        probabilityPanel.setVisible(config.dropProbability() && currentProfile != null);
        if (!probabilityPanel.isVisible()) return;
        probabilityPanel.add(new JLabel("Drop probability"));
        JButton add = new JButton("Add tracked drop");
        add.addActionListener(e -> editProbability(npc, null));
        probabilityPanel.add(add);
        List<LootHudPlugin.ProbabilityDrop> entries = plugin.probabilityDrops(npc);
        for (int i=0; i<entries.size(); i++) {
            final int index=i;
            LootHudPlugin.ProbabilityDrop d=entries.get(i);
            JPanel row = new JPanel(new BorderLayout());
            JCheckBox enabled = new JCheckBox(d.name, d.enabled);
            enabled.setToolTipText("Last received: " + plugin.lastReceived(npc,d.id));
            enabled.addActionListener(e -> { d.enabled=enabled.isSelected(); plugin.saveProbabilityDrops(npc,entries); });
            row.add(enabled,BorderLayout.NORTH);
            JLabel value = new JLabel(plugin.probabilityText(npc,d) + " · 1/" + d.rate + (d.since ? " · Dry" : " · Total"));
            JPanel info = new JPanel();
            info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
            value.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            enabled.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            info.add(value);
            JLabel last = new JLabel("Last drop: " + plugin.lastReceived(npc, d.id));
            JLabel dry = new JLabel("Kills since: " + plugin.killsSinceLastDrop(npc, d.id));
            for (JLabel label : new JLabel[]{last, dry}) {
                label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
                label.setForeground(new Color(200, 200, 200));
                info.add(label);
            }
            row.add(info,BorderLayout.CENTER);
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT,2,0));
            JButton edit = new JButton("Edit"), remove = new JButton("×"), up = new JButton("↑"), down = new JButton("↓");
            edit.addActionListener(e -> editProbability(npc,d));
            remove.addActionListener(e -> { entries.remove(index); plugin.saveProbabilityDrops(npc,entries); });
            up.setEnabled(i>0); down.setEnabled(i+1<entries.size());
            up.addActionListener(e -> { Collections.swap(entries,index,index-1); plugin.saveProbabilityDrops(npc,entries); });
            down.addActionListener(e -> { Collections.swap(entries,index,index+1); plugin.saveProbabilityDrops(npc,entries); });
            buttons.add(edit); buttons.add(remove); buttons.add(up); buttons.add(down);
            row.add(buttons,BorderLayout.SOUTH); probabilityPanel.add(row);
        }
        probabilityPanel.revalidate(); probabilityPanel.repaint();
    }
    private void editProbability(String npc, LootHudPlugin.ProbabilityDrop existing) {
        String profile = currentProfile;
        if (existing != null) {
            showProbabilityForm(npc, existing, profile, existing.id, existing.name);
            return;
        }
        String query = JOptionPane.showInputDialog(this, "Search item name");
        if (query == null || query.trim().isEmpty()) return;
        plugin.searchProbabilityItems(query.trim(), results -> {
            if (!plugin.isImagePanelActive(this) || !java.util.Objects.equals(profile, currentProfile)
                    || !java.util.Objects.equals(profile, configManager.getRSProfileKey())
                    || !java.util.Objects.equals(npc, currentNpc)) return;
            if (results.isEmpty()) { JOptionPane.showMessageDialog(this, "No items found. Try a more specific name."); return; }
            String[] options = results.stream().limit(100).map(r -> r.getValue() + " [" + r.getKey() + "]").toArray(String[]::new);
            String choice = (String) JOptionPane.showInputDialog(this, "Choose item", "Track drop", JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
            if (choice == null) return;
            int selected = java.util.Arrays.asList(options).indexOf(choice);
            if (selected < 0) return;
            Map.Entry<Integer, String> item = results.get(selected);
            showProbabilityForm(npc, null, profile, item.getKey(), item.getValue());
        });
    }

    private void showProbabilityForm(String npc, LootHudPlugin.ProbabilityDrop existing, String profile, int id, String name) {
        JTextField rate = new JTextField(existing == null ? "10000" : Double.toString(existing.rate));
        JComboBox<String> mode = new JComboBox<>(new String[]{"Total KC","Since last drop"});
        if (existing != null && existing.since) mode.setSelectedIndex(1);
        JPanel form = new JPanel(new java.awt.GridLayout(0,1));
        form.add(new JLabel("Drop rate (1 in X)")); form.add(rate); form.add(mode);
        if (JOptionPane.showConfirmDialog(this,form,name,JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION) return;
        try {
            double r=Double.parseDouble(rate.getText().trim());
            if (!Double.isFinite(r) || r<1) throw new NumberFormatException();
            if (!plugin.isImagePanelActive(this) || !java.util.Objects.equals(profile,configManager.getRSProfileKey()) || !java.util.Objects.equals(npc,currentNpc)) return;
            List<LootHudPlugin.ProbabilityDrop> entries=plugin.probabilityDrops(npc);
            LootHudPlugin.ProbabilityDrop replacement=new LootHudPlugin.ProbabilityDrop(id,name,r,mode.getSelectedIndex()==1,existing==null || existing.enabled);
            int index=-1;
            for (int i=0;i<entries.size();i++) if(entries.get(i).id==id) {index=i;break;}
            if(index<0) entries.add(replacement); else entries.set(index,replacement);
            plugin.saveProbabilityDrops(npc,entries);
        } catch(NumberFormatException ex) { JOptionPane.showMessageDialog(this,"Enter a finite drop rate of at least 1."); }
    }
    public void refresh()
    {
        refreshing = true;

        try
        {
            String profile =
                    configManager.getRSProfileKey();

            if (profile == null)
            {
                currentProfile = null;
                currentNpc = null;
            }
            else if (!profile.equals(currentProfile))
            {
                currentProfile = profile;

                String savedNpc =
                        configManager.getConfiguration(
                                GROUP,
                                "lastNpc_" + profile
                        );

                currentNpc = savedNpc == null
                        ? config.trackedNpc()
                        : savedNpc;

                configManager.setConfiguration(
                        GROUP,
                        "trackedNpc",
                        currentNpc
                );

                loadNpcSettings();
            }

            String npc = config.trackedNpc();

            if (!npc.equals(currentNpc)
                    && currentProfile != null)
            {
                currentNpc = npc;
                loadNpcSettings();
            }

            filterNpcList();

            favorites.removeAllItems();
            for (String name : favoriteNames()) favorites.addItem(name);
            favorites.setSelectedItem(favoriteNames().contains(npc) ? npc : null);
            favoriteButton.setText(favoriteNames().contains(npc) ? "Remove favorite" : "Add favorite");
            npcNameLabel.setText(npc);
            refreshProbability(npc);

            kcLabel.setText(
                    String.format(
                            "%,d",
                            plugin.getKillCount(npc)
                    )
            );

            String path = config.npcImagePath();

            imageLabel.setText(
                    path.isEmpty()
                            ? "No custom image"
                            : path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1)
            );

            imageLabel.setToolTipText(path);

            npcSize.setValue(
                    Math.max(
                            12,
                            Math.min(
                                    100,
                                    config.npcIconSize()
                            )
                    )
            );

            showKc.setSelected(
                    config.showKcLabel()
            );

            itemList.removeAll();

            Map<Integer, Long> items =
                    plugin.sidebarLoot(npc);

            List<Integer> selected =
                    getSelectedItems();

            selectedCount.setText(
                    selected.size() + " selected"
            );

            List<Integer> ordered =
                    new ArrayList<>();

            // Selected items appear first,
            // in their overlay display order.
            for (Integer id : selected)
            {
                if (items.containsKey(id))
                {
                    ordered.add(id);
                }
            }

            for (Integer id : items.keySet())
            {
                if (!ordered.contains(id))
                {
                    ordered.add(id);
                }
            }

            for (Integer itemId : ordered)
            {
                long quantity =
                        items.getOrDefault(
                                itemId, 0L
                        );

                boolean isSelected =
                        selected.contains(itemId);

                JPanel row =
                        new JPanel(
                                new BorderLayout(4, 0)
                        );

                row.setBackground(
                        isSelected
                                ? SELECTED_COLOR
                                : ROW_COLOR
                );

                row.setBorder(
                        new EmptyBorder(
                                3, 2, 3, 3
                        )
                );

                row.setAlignmentX(
                        LEFT_ALIGNMENT
                );

                JCheckBox checkbox =
                        new JCheckBox();

                checkbox.setOpaque(false);
                checkbox.setSelected(isSelected);

                JLabel iconLabel =
                        new JLabel();

                BufferedImage image =
                        itemManager.getImage(Math.abs(itemId), config.maxStacks() ? Integer.MAX_VALUE : 1, false);

                if (image != null)
                {
                    iconLabel.setIcon(
                            new ImageIcon(image)
                    );
                }

                JPanel left =
                        new JPanel(
                                new FlowLayout(
                                        FlowLayout.LEFT,
                                        0,
                                        0
                                )
                        );

                left.setOpaque(false);
                left.add(checkbox);
                left.add(iconLabel);

                JPanel details =
                        new JPanel();

                details.setOpaque(false);

                details.setLayout(
                        new BoxLayout(
                                details,
                                BoxLayout.Y_AXIS
                        )
                );

                String itemName =
                        plugin.sidebarName(itemId);

                JLabel nameLabel =
                        new JLabel(itemName);

                nameLabel.setFont(
                        new Font(Font.SANS_SERIF, Font.BOLD, 12)
                );

                nameLabel.setToolTipText(
                        itemName
                );

                JLabel quantityLabel =
                        new JLabel(
                                plugin.sidebarQuantity(npc, itemId, quantity)
                        );

                quantityLabel.setForeground(
                        ORANGE
                );

                quantityLabel.setFont(
                        new Font(Font.SANS_SERIF, Font.BOLD, 12)
                );

                details.add(nameLabel);
                details.add(quantityLabel);
                JLabel lastLabel = new JLabel("Last drop: " + plugin.lastReceived(npc, itemId));
                lastLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
                lastLabel.setForeground(new Color(200, 200, 200));
                details.add(lastLabel);
                row.setToolTipText(lastLabel.getText());

                JButton up = createArrowButton(
                        "\u2191",
                        "Move left on overlay"
                );

                JButton down = createArrowButton(
                        "\u2193",
                        "Move right on overlay"
                );

                int index =
                        selected.indexOf(itemId);

                up.setEnabled(index > 0);

                down.setEnabled(
                        index >= 0
                                && index
                                < selected.size() - 1
                );

                up.addActionListener(e ->
                        moveItem(itemId, -1)
                );

                down.addActionListener(e ->
                        moveItem(itemId, 1)
                );

                JPanel orderButtons =
                        new JPanel();

                orderButtons.setOpaque(false);

                orderButtons.setLayout(
                        new BoxLayout(
                                orderButtons,
                                BoxLayout.Y_AXIS
                        )
                );

                orderButtons.add(up);
                orderButtons.add(down);

                row.add(
                        left,
                        BorderLayout.WEST
                );

                row.add(
                        details,
                        BorderLayout.CENTER
                );

                row.add(
                        orderButtons,
                        BorderLayout.EAST
                );

                row.setMaximumSize(
                        new Dimension(
                                Integer.MAX_VALUE,
                                Math.max(60, row.getPreferredSize().height)
                        )
                );

                checkbox.addActionListener(e ->
                {
                    List<Integer> updated =
                            getSelectedItems();

                    if (checkbox.isSelected())
                    {
                        if (!updated.contains(itemId))
                        {
                            updated.add(itemId);
                        }
                    }
                    else
                    {
                        updated.remove(
                                Integer.valueOf(itemId)
                        );
                    }

                    saveSelection(updated);
                    refresh();
                });

                itemList.add(row);

                itemList.add(
                        Box.createVerticalStrut(3)
                );
            }

            if (items.isEmpty())
            {
                JLabel empty =
                        new JLabel(
                                "No loot recorded yet."
                        );

                empty.setForeground(Color.GRAY);

                itemList.add(empty);
            }
        }
        finally
        {
            refreshing = false;

            revalidate();
            repaint();
        }
    }
}
