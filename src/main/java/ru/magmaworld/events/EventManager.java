package ru.magmaworld.events;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public class EventManager {

    private final MagmaEvents plugin;
    private final BossManager bossManager;

    private int timeUntilEvent;
    private boolean votingActive = false;
    private final Map<UUID, String> playerVotes = new HashMap<>();

    public static final String VOTE_MENU_TITLE = "Голосование за ивент";

    public EventManager(MagmaEvents plugin, BossManager bossManager) {
        this.plugin = plugin;
        this.bossManager = bossManager;
        this.timeUntilEvent = plugin.getConfig().getInt("settings.interval-seconds", 2700);
    }

    public void startScheduler() {
        new BukkitRunnable() {
            @Override
            public void run() {
                int voteDuration = plugin.getConfig().getInt("settings.vote-duration-seconds", 180);

                if (timeUntilEvent == voteDuration && !votingActive) {
                    startVoting();
                }

                if (votingActive && (timeUntilEvent == 120 || timeUntilEvent == 60 || timeUntilEvent == 30 || timeUntilEvent == 10)) {
                    broadcastVoteReminder(timeUntilEvent);
                }

                if (timeUntilEvent <= 0) {
                    finishVotingAndStartEvent();
                    timeUntilEvent = plugin.getConfig().getInt("settings.interval-seconds", 2700);
                    return;
                }

                timeUntilEvent--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void forceStartVoting() {
        int voteDuration = plugin.getConfig().getInt("settings.vote-duration-seconds", 180);
        this.timeUntilEvent = voteDuration;
        startVoting();
    }

    public void startVoting() {
        votingActive = true;
        playerVotes.clear();
        broadcastVoteReminder(timeUntilEvent);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
        }
    }

    private void broadcastVoteReminder(int secondsLeft) {
        String timeText = secondsLeft >= 60 ? (secondsLeft / 60) + " мин." : secondsLeft + " сек.";

        Component header = plugin.mm().deserialize("\n<gradient:#9D00FF:#FF2A1F><bold>⚡ ИВЕНТ НАЧНЁТСЯ ЧЕРЕЗ " + timeText.toUpperCase() + "!</bold></gradient>");
        Component sub = plugin.mm().deserialize("<gray>Выберите, какой ивент запустится следующим:\n");

        Component button = plugin.mm().deserialize("<gradient:#FF8800:#FFD000><bold>  [ ► НАЖМИТЕ, ЧТОБЫ ПРОГОЛОСОВАТЬ (/golos) ◄ ]</bold></gradient>")
                .clickEvent(ClickEvent.runCommand("/golos"))
                .hoverEvent(HoverEvent.showText(plugin.mm().deserialize("<green>Кликните, чтобы открыть меню выбора")));

        Bukkit.broadcast(header);
        Bukkit.broadcast(sub);
        Bukkit.broadcast(button);
        Bukkit.broadcast(Component.empty());
    }

    public void openVoteMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, plugin.mm().deserialize("<!italic><dark_gray>" + VOTE_MENU_TITLE));

        ItemStack glass = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta glassMeta = glass.getItemMeta();
        glassMeta.displayName(Component.empty());
        glass.setItemMeta(glassMeta);

        for (int i = 0; i < 27; i++) {
            inv.setItem(i, glass);
        }

        ConfigurationSection eventsSection = plugin.getConfig().getConfigurationSection("events");
        if (eventsSection == null) return;

        int totalVotes = playerVotes.size();
        String currentChoice = playerVotes.get(player.getUniqueId());

        for (String key : eventsSection.getKeys(false)) {
            ConfigurationSection sec = eventsSection.getConfigurationSection(key);
            if (sec == null) continue;

            int slot = sec.getInt("slot", 13);
            Material mat = Material.matchMaterial(sec.getString("material", "CHEST"));
            if (mat == null) mat = Material.CHEST;

            long votesForThis = playerVotes.values().stream().filter(v -> v.equals(key)).count();
            int percent = totalVotes == 0 ? 0 : (int) Math.round((votesForThis * 100.0) / totalVotes);

            ItemStack item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(plugin.mm().deserialize("<!italic>" + sec.getString("display-name", key)));

            List<Component> lore = new ArrayList<>();
            for (String line : sec.getStringList("lore")) {
                String formatted = "<!italic>" + line
                        .replace("%votes%", String.valueOf(votesForThis))
                        .replace("%percent%", String.valueOf(percent));
                lore.add(plugin.mm().deserialize(formatted));
            }

            if (key.equals(currentChoice)) {
                lore.add(Component.empty());
                lore.add(plugin.mm().deserialize("<!italic><green>✔ Ваш выбор"));
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }

            meta.lore(lore);
            item.setItemMeta(meta);
            inv.setItem(slot, item);
        }

        player.openInventory(inv);
    }

    public void vote(Player player, String eventKey) {
        if (!votingActive) {
            player.closeInventory();
            player.sendMessage(plugin.mm().deserialize("<red>Голосование уже завершено!"));
            return;
        }
        playerVotes.put(player.getUniqueId(), eventKey);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.3f);

        String displayName = plugin.getConfig().getString("events." + eventKey + ".display-name", eventKey);
        player.sendMessage(plugin.mm().deserialize("<green>Вы отдали голос за: " + displayName));
        openVoteMenu(player);
    }

    private void finishVotingAndStartEvent() {
        votingActive = false;
        ConfigurationSection eventsSection = plugin.getConfig().getConfigurationSection("events");
        if (eventsSection == null) return;

        List<String> keys = new ArrayList<>(eventsSection.getKeys(false));
        if (keys.isEmpty()) return;

        Map<String, Long> counts = new HashMap<>();
        long maxVotes = -1;

        for (String key : keys) {
            long c = playerVotes.values().stream().filter(v -> v.equals(key)).count();
            counts.put(key, c);
            if (c > maxVotes) {
                maxVotes = c;
            }
        }

        List<String> winners = new ArrayList<>();
        for (Map.Entry<String, Long> entry : counts.entrySet()) {
            if (entry.getValue() == maxVotes) {
                winners.add(entry.getKey());
            }
        }

        String winnerKey = winners.get(new Random().nextInt(winners.size()));
        String displayName = eventsSection.getString(winnerKey + ".display-name", winnerKey);
        String type = eventsSection.getString(winnerKey + ".type", "COMMAND");

        Bukkit.broadcast(plugin.mm().deserialize("\n<gradient:#9D00FF:#FF2A1F><bold>★ ГОЛОСОВАНИЕ ЗАВЕРШЕНО! ★</bold></gradient>"));
        Bukkit.broadcast(plugin.mm().deserialize("<white>Победил ивент: " + displayName + " <gray>(Голосов: " + Math.max(0, maxVotes) + ")\n"));

        playerVotes.clear();

        if ("INTERNAL_BOSS".equalsIgnoreCase(type)) {
            bossManager.spawnRandomBoss();
        } else {
            String cmd = eventsSection.getString(winnerKey + ".command", "");
            if (!cmd.isEmpty()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            }
        }
    }

    public boolean isVotingActive() {
        return votingActive;
    }
                }
