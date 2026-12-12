package ru.magmaworld.events;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;

import java.util.ArrayList;
import java.util.List;

public class MenuListener implements Listener {

    private final MagmaEvents plugin;
    private final EventManager eventManager;
    private final BossManager bossManager;

    public MenuListener(MagmaEvents plugin, EventManager eventManager, BossManager bossManager) {
        this.plugin = plugin;
        this.eventManager = eventManager;
        this.bossManager = bossManager;
    }

    private boolean isBossArenaWorld(World world) {
        String arenaWorld = plugin.getConfig().getString("boss-spawn.world", "boss_arena");
        return world != null && world.getName().equalsIgnoreCase(arenaWorld);
    }

    @EventHandler
    public void onArenaBreak(BlockBreakEvent event) {
        if (isBossArenaWorld(event.getBlock().getWorld()) && !event.getPlayer().hasPermission("magmabosses.admin")) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onArenaPlace(BlockPlaceEvent event) {
        if (isBossArenaWorld(event.getBlock().getWorld()) && !event.getPlayer().hasPermission("magmabosses.admin")) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onArenaExplode(EntityExplodeEvent event) {
        if (isBossArenaWorld(event.getLocation().getWorld())) {
            event.blockList().clear();
        }
    }

    @EventHandler
    public void onArenaBurn(BlockBurnEvent event) {
        if (isBossArenaWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onArenaFireSpread(BlockSpreadEvent event) {
        if (isBossArenaWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());

        // 1. Меню голосования /golos
        if (title.contains(EventManager.VOTE_MENU_TITLE)) {
            event.setCancelled(true);
            int clickedSlot = event.getRawSlot();

            ConfigurationSection eventsSection = plugin.getConfig().getConfigurationSection("events");
            if (eventsSection == null) return;

            for (String key : eventsSection.getKeys(false)) {
                int slot = eventsSection.getInt(key + ".slot", -1);
                if (slot == clickedSlot) {
                    eventManager.vote(player, key);
                    return;
                }
            }
        }

        // 2. Меню списка всех боссов
        if (title.contains(BossManager.LIST_MENU_TITLE)) {
            event.setCancelled(true);
            int slot = event.getRawSlot();

            if (slot == 46) {
                if (event.isLeftClick()) {
                    bossManager.adjustRewards(5000);
                } else if (event.isRightClick()) {
                    bossManager.adjustRewards(-5000);
                }
                bossManager.openBossListMenu(player);
                return;
            }
            if (slot == 48) {
                String newId = bossManager.createNewBoss("<gradient:#FF2A1F:#FF8800><bold>Новый Босс</bold></gradient>");
                bossManager.openBossEditor(player, newId);
                return;
            }
            if (slot == 50) {
                if (event.isRightClick()) {
                    player.closeInventory();
                    player.teleport(bossManager.getSpawnLocation());
                    player.sendMessage(plugin.mm().deserialize("<aqua>Вы телепортированы на арену Босса!"));
                } else {
                    bossManager.setSpawnLocation(player.getLocation());
                    player.sendMessage(plugin.mm().deserialize("<green>Точка спавна Боссов обновлена!"));
                    bossManager.openBossListMenu(player);
                }
                return;
            }

            ConfigurationSection bossesSec = plugin.getConfig().getConfigurationSection("bosses");
            if (bossesSec != null && slot >= 0 && slot < 45) {
                List<String> keys = new ArrayList<>(bossesSec.getKeys(false));
                if (slot < keys.size()) {
                    bossManager.openBossEditor(player, keys.get(slot));
                }
            }
        }

        // 3. Редактор конкретного босса
        if (title.contains(BossManager.EDITOR_MENU_TITLE)) {
            event.setCancelled(true);
            String bossId = bossManager.getEditingBossMap().get(player.getUniqueId());
            if (bossId == null) return;

            int slot = event.getRawSlot();
            switch (slot) {
                case 10 -> {
                    player.closeInventory();
                    bossManager.getAwaitingRenameMap().put(player.getUniqueId(), bossId);
                    player.sendMessage(plugin.mm().deserialize("<yellow>Введите новое имя босса в чат (или <red>отмена<yellow>):"));
                }
                case 11 -> {
                    bossManager.cycleMobType(bossId);
                    bossManager.openBossEditor(player, bossId);
                }
                case 12 -> {
                    if (event.getClick() == ClickType.SHIFT_LEFT) {
                        bossManager.changeHealth(bossId, 500);
                    } else if (event.isLeftClick()) {
                        bossManager.changeHealth(bossId, 100);
                    } else if (event.isRightClick()) {
                        bossManager.changeHealth(bossId, -100);
                    }
                    bossManager.openBossEditor(player, bossId);
                }
                case 13 -> {
                    if (event.isLeftClick()) {
                        bossManager.changeDamage(bossId, 2);
                    } else if (event.isRightClick()) {
                        bossManager.changeDamage(bossId, -2);
                    }
                    bossManager.openBossEditor(player, bossId);
                }
                case 14 -> {
                    bossManager.copyEquipmentFromPlayer(player, bossId);
                    player.sendMessage(plugin.mm().deserialize("<green>Броня и оружие из руки скопированы на этого босса!"));
                    bossManager.openBossEditor(player, bossId);
                }
                case 16 -> bossManager.openLootEditor(player, bossId);
                case 18 -> bossManager.openBossListMenu(player);
                case 22 -> {
                    player.closeInventory();
                    bossManager.spawnSpecificBoss(bossId);
                }
                case 26 -> {
                    if (event.getClick() == ClickType.SHIFT_RIGHT) {
                        bossManager.deleteBoss(bossId);
                        player.sendMessage(plugin.mm().deserialize("<red>Босс удалён!"));
                        bossManager.openBossListMenu(player);
                    }
                }
            }
        }
    }

    @EventHandler
    public void onChatRename(AsyncChatEvent event) {
        Player player = event.getPlayer();
        String bossId = bossManager.getAwaitingRenameMap().remove(player.getUniqueId());
        if (bossId == null) return;

        event.setCancelled(true);
        String msg = PlainTextComponentSerializer.plainText().serialize(event.message());

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!msg.equalsIgnoreCase("отмена")) {
                bossManager.renameBoss(bossId, msg);
                player.sendMessage(plugin.mm().deserialize("<green>Имя босса обновлено: " + msg));
            } else {
                player.sendMessage(plugin.mm().deserialize("<gray>Переименование отменено."));
            }
            bossManager.openBossEditor(player, bossId);
        });
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (title.contains(BossManager.LOOT_MENU_TITLE)) {
            bossManager.saveLootFromInventory(player, event.getInventory());
            player.sendMessage(plugin.mm().deserialize("<green>Лут этого босса сохранён!"));
        }
    }
                        }
