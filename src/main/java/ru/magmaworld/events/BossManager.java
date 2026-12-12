package ru.magmaworld.events;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;

public class BossManager implements Listener {

    private final MagmaEvents plugin;
    private LivingEntity activeBoss;
    private String activeBossId;
    private BossBar bossBar;
    private BukkitTask bossTask;
    private int bossSecondsLeft;
    private boolean minionsSpawned = false;

    private final Random random = new Random();
    private final List<LivingEntity> spawnedMinions = new ArrayList<>();
    private final Map<UUID, Double> damageMap = new HashMap<>();
    private final Map<UUID, String> editingBossMap = new HashMap<>();
    private final Map<UUID, String> awaitingRenameMap = new HashMap<>();

    public static final String LIST_MENU_TITLE = "Список Боссов";
    public static final String EDITOR_MENU_TITLE = "Редактор Босса";
    public static final String LOOT_MENU_TITLE = "Лут Босса (Закройте)";

    private final List<EntityType> availableMobs = List.of(
            EntityType.WITHER_SKELETON,
            EntityType.RAVAGER,
            EntityType.IRON_GOLEM,
            EntityType.PIGLIN_BRUTE,
            EntityType.WARDEN,
            EntityType.ZOMBIE,
            EntityType.BLAZE,
            EntityType.SKELETON,
            EntityType.BREEZE
    );

    public BossManager(MagmaEvents plugin) {
        this.plugin = plugin;
    }

    public void setSpawnLocation(Location loc) {
        plugin.getConfig().set("boss-spawn.world", loc.getWorld().getName());
        plugin.getConfig().set("boss-spawn.x", Math.round(loc.getX() * 10.0) / 10.0);
        plugin.getConfig().set("boss-spawn.y", Math.round(loc.getY() * 10.0) / 10.0);
        plugin.getConfig().set("boss-spawn.z", Math.round(loc.getZ() * 10.0) / 10.0);
        plugin.saveConfig();
    }

    public Location getSpawnLocation() {
        String worldName = plugin.getConfig().getString("boss-spawn.world", "boss_arena");
        World world = Bukkit.getWorld(worldName);
        if (world == null) world = Bukkit.getWorlds().get(0);

        double x = plugin.getConfig().getDouble("boss-spawn.x", 0.5);
        double y = plugin.getConfig().getDouble("boss-spawn.y", 100.0);
        double z = plugin.getConfig().getDouble("boss-spawn.z", 0.5);
        return new Location(world, x, y, z);
    }

    public void openBossListMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, plugin.mm().deserialize("<!italic><dark_red>" + LIST_MENU_TITLE));

        ConfigurationSection bossesSec = plugin.getConfig().getConfigurationSection("bosses");
        int slot = 0;
        if (bossesSec != null) {
            for (String id : bossesSec.getKeys(false)) {
                if (slot >= 45) break;
                String name = bossesSec.getString(id + ".name", id);
                String mob = bossesSec.getString(id + ".entity-type", "WITHER_SKELETON");
                double hp = bossesSec.getDouble(id + ".max-health", 500.0);
                double dmg = bossesSec.getDouble(id + ".damage", 14.0);
                List<?> loot = bossesSec.getList(id + ".loot");
                int lootCount = loot != null ? loot.size() : 0;

                inv.setItem(slot++, createButton(Material.WITHER_SKELETON_SKULL, name, List.of(
                        "<gray>Моб: <yellow>" + mob,
                        "<gray>HP: <red>" + (int) hp + " <gray>| Урон: <gold>" + (int) dmg,
                        "<gray>Лута: <aqua>" + lootCount + " шт.",
                        "",
                        "<green>Клик — настроить"
                )));
            }
        }

        int top1 = plugin.getConfig().getInt("rewards.top1", 65000);
        int top2 = plugin.getConfig().getInt("rewards.top2", 35000);
        int top3 = plugin.getConfig().getInt("rewards.top3", 15000);

        inv.setItem(46, createButton(Material.GOLD_INGOT, "<gold><bold>Награды Топ-3 монет</bold>", List.of(
                "<white>1 место: <gold>" + top1,
                "<white>2 место: <gold>" + top2,
                "<white>3 место: <gold>" + top3,
                "",
                "<green>ЛКМ: +5 000 ко всем",
                "<red>ПКМ: -5 000 от всех"
        )));

        inv.setItem(48, createButton(Material.EMERALD_BLOCK, "<green><bold>+ Новый Босс</bold>",
                List.of("<gray>Создать босса в пул")));

        Location spawn = getSpawnLocation();
        inv.setItem(50, createButton(Material.ENDER_PEARL, "<aqua><bold>Точка спавна арены</bold>",
                List.of(
                        "<gray>Мир: <white>" + spawn.getWorld().getName(),
                        "<gray>XYZ: <white>" + (int) spawn.getX() + ", " + (int) spawn.getY() + ", " + (int) spawn.getZ(),
                        "",
                        "<green>ЛКМ: задать здесь",
                        "<yellow>ПКМ: телепорт туда"
                )));

        player.openInventory(inv);
    }

    public void openBossEditor(Player player, String bossId) {
        editingBossMap.put(player.getUniqueId(), bossId);
        Inventory inv = Bukkit.createInventory(null, 27, plugin.mm().deserialize("<!italic><dark_gray>" + EDITOR_MENU_TITLE + " [" + bossId + "]"));

        String path = "bosses." + bossId;
        String name = plugin.getConfig().getString(path + ".name", bossId);
        String mobName = plugin.getConfig().getString(path + ".entity-type", "WITHER_SKELETON");
        double hp = plugin.getConfig().getDouble(path + ".max-health", 500.0);
        double dmg = plugin.getConfig().getDouble(path + ".damage", 14.0);

        inv.setItem(10, createButton(Material.NAME_TAG, "<yellow>Имя: " + name,
                List.of("<gray>Клик — ввести в чат")));

        inv.setItem(11, createButton(Material.ZOMBIE_HEAD, "<gold>Моб: <white>" + mobName,
                List.of("<gray>Клик — сменить моба")));

        inv.setItem(12, createButton(Material.GOLDEN_APPLE, "<red>HP: <white>" + (int) hp,
                List.of("<green>ЛКМ: +100", "<red>ПКМ: -100", "<yellow>Shift+ЛКМ: +500")));

        inv.setItem(13, createButton(Material.IRON_SWORD, "<gold>Урон: <white>" + (int) dmg,
                List.of("<green>ЛКМ: +2", "<red>ПКМ: -2")));

        inv.setItem(14, createButton(Material.DIAMOND_CHESTPLATE, "<light_purple>Броня и меч с себя",
                List.of("<gray>Копирует вашу броню", "<gray>и предмет из правой руки")));

        inv.setItem(16, createButton(Material.CHEST, "<aqua>Лут босса (15x15)",
                List.of("<gray>Клик — открыть сундук")));

        inv.setItem(18, createButton(Material.ARROW, "<gray>◄ Назад", List.of()));

        inv.setItem(22, createButton(Material.NETHER_STAR, "<green><bold>Заспавнить сейчас</bold>",
                List.of("<gray>Тест на арене")));

        inv.setItem(26, createButton(Material.BARRIER, "<dark_red><bold>Удалить босса</bold>",
                List.of("<red>Shift+ПКМ для удаления")));

        player.openInventory(inv);
                                                 }
        public void copyEquipmentFromPlayer(Player player, String bossId) {
        String path = "bosses." + bossId + ".equipment";
        plugin.getConfig().set(path + ".helmet", player.getInventory().getHelmet());
        plugin.getConfig().set(path + ".chestplate", player.getInventory().getChestplate());
        plugin.getConfig().set(path + ".leggings", player.getInventory().getLeggings());
        plugin.getConfig().set(path + ".boots", player.getInventory().getBoots());
        plugin.getConfig().set(path + ".hand", player.getInventory().getItemInMainHand());
        plugin.saveConfig();
    }

    public void adjustRewards(int delta) {
        int t1 = Math.max(5000, plugin.getConfig().getInt("rewards.top1", 65000) + delta);
        int t2 = Math.max(2500, plugin.getConfig().getInt("rewards.top2", 35000) + delta);
        int t3 = Math.max(1000, plugin.getConfig().getInt("rewards.top3", 15000) + delta);
        plugin.getConfig().set("rewards.top1", t1);
        plugin.getConfig().set("rewards.top2", t2);
        plugin.getConfig().set("rewards.top3", t3);
        plugin.saveConfig();
    }

    public void openLootEditor(Player player, String bossId) {
        editingBossMap.put(player.getUniqueId(), bossId);
        Inventory inv = Bukkit.createInventory(null, 54, plugin.mm().deserialize("<!italic><dark_gray>" + LOOT_MENU_TITLE));
        List<?> saved = plugin.getConfig().getList("bosses." + bossId + ".loot");
        if (saved != null) {
            for (int i = 0; i < Math.min(saved.size(), 54); i++) {
                if (saved.get(i) instanceof ItemStack item) {
                    inv.setItem(i, item);
                }
            }
        }
        player.openInventory(inv);
    }

    public void saveLootFromInventory(Player player, Inventory inv) {
        String bossId = editingBossMap.get(player.getUniqueId());
        if (bossId == null) return;

        List<ItemStack> items = new ArrayList<>();
        for (ItemStack item : inv.getContents()) {
            if (item != null && item.getType() != Material.AIR) {
                items.add(item);
            }
        }
        plugin.getConfig().set("bosses." + bossId + ".loot", items);
        plugin.saveConfig();
    }

    public String createNewBoss(String displayName) {
        String id = "boss_" + (System.currentTimeMillis() % 100000);
        String path = "bosses." + id;
        plugin.getConfig().set(path + ".name", displayName);
        plugin.getConfig().set(path + ".entity-type", "WITHER_SKELETON");
        plugin.getConfig().set(path + ".max-health", 500.0);
        plugin.getConfig().set(path + ".damage", 14.0);
        plugin.getConfig().set(path + ".loot", new ArrayList<>());
        plugin.saveConfig();
        return id;
    }

    public void deleteBoss(String bossId) {
        plugin.getConfig().set("bosses." + bossId, null);
        plugin.saveConfig();
    }

    public void renameBoss(String bossId, String newName) {
        plugin.getConfig().set("bosses." + bossId + ".name", newName);
        plugin.saveConfig();
    }

    public void cycleMobType(String bossId) {
        String path = "bosses." + bossId + ".entity-type";
        String current = plugin.getConfig().getString(path, "WITHER_SKELETON");
        EntityType currentType;
        try {
            currentType = EntityType.valueOf(current);
        } catch (IllegalArgumentException e) {
            currentType = EntityType.WITHER_SKELETON;
        }
        int idx = availableMobs.indexOf(currentType);
        EntityType next = availableMobs.get((idx + 1) % availableMobs.size());
        plugin.getConfig().set(path, next.name());
        plugin.saveConfig();
    }

    public void changeHealth(String bossId, double delta) {
        String path = "bosses." + bossId + ".max-health";
        double hp = plugin.getConfig().getDouble(path, 500.0);
        hp = Math.max(50.0, hp + delta);
        plugin.getConfig().set(path, hp);
        plugin.saveConfig();
    }

    public void changeDamage(String bossId, double delta) {
        String path = "bosses." + bossId + ".damage";
        double dmg = plugin.getConfig().getDouble(path, 14.0);
        dmg = Math.max(1.0, dmg + delta);
        plugin.getConfig().set(path, dmg);
        plugin.saveConfig();
    }

    public void spawnRandomBoss() {
        ConfigurationSection bossesSec = plugin.getConfig().getConfigurationSection("bosses");
        if (bossesSec == null || bossesSec.getKeys(false).isEmpty()) {
            plugin.getLogger().warning("Нет настроенных боссов в config.yml!");
            return;
        }
        List<String> keys = new ArrayList<>(bossesSec.getKeys(false));
        String chosenId = keys.get(random.nextInt(keys.size()));
        spawnSpecificBoss(chosenId);
    }

    public void spawnSpecificBoss(String bossId) {
        String path = "bosses." + bossId;
        if (!plugin.getConfig().contains(path)) return;

        despawnBoss();
        damageMap.clear();
        minionsSpawned = false;

        Location loc = getSpawnLocation();
        loc.getChunk().load();

        EntityType type;
        try {
            type = EntityType.valueOf(plugin.getConfig().getString(path + ".entity-type", "WITHER_SKELETON"));
        } catch (IllegalArgumentException e) {
            type = EntityType.WITHER_SKELETON;
        }

        Entity entity = loc.getWorld().spawnEntity(loc, type);
        if (!(entity instanceof LivingEntity living)) {
            entity.remove();
            return;
        }

        double maxHp = plugin.getConfig().getDouble(path + ".max-health", 500.0);
        double damage = plugin.getConfig().getDouble(path + ".damage", 14.0);
        String rawName = plugin.getConfig().getString(path + ".name", "<red>Босс");
        Component bossName = plugin.mm().deserialize(rawName);

        living.customName(bossName);
        living.setCustomNameVisible(true);
        living.setRemoveWhenFarAway(false);

        if (living.getAttribute(Attribute.MAX_HEALTH) != null) {
            living.getAttribute(Attribute.MAX_HEALTH).setBaseValue(maxHp);
        }
        living.setHealth(maxHp);

        if (living.getAttribute(Attribute.ATTACK_DAMAGE) != null) {
            living.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(damage);
        }

        EntityEquipment eq = living.getEquipment();
        if (eq != null) {
            eq.setHelmet(plugin.getConfig().getItemStack(path + ".equipment.helmet"));
            eq.setChestplate(plugin.getConfig().getItemStack(path + ".equipment.chestplate"));
            eq.setLeggings(plugin.getConfig().getItemStack(path + ".equipment.leggings"));
            eq.setBoots(plugin.getConfig().getItemStack(path + ".equipment.boots"));
            eq.setItemInMainHand(plugin.getConfig().getItemStack(path + ".equipment.hand"));

            eq.setHelmetDropChance(0f);
            eq.setChestplateDropChance(0f);
            eq.setLeggingsDropChance(0f);
            eq.setBootsDropChance(0f);
            eq.setItemInMainHandDropChance(0f);
        }

        this.activeBoss = living;
        this.activeBossId = bossId;
        this.bossSecondsLeft = plugin.getConfig().getInt("settings.boss-lifetime-seconds", 1800);
        this.bossBar = BossBar.bossBar(formatBossBarTitle(rawName, bossSecondsLeft), 1.0f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(bossBar);
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.8f, 1.0f);
        }

        Bukkit.broadcast(plugin.mm().deserialize(
                "\n<gradient:#FF2A1F:#FF5500><bold>🔥 ПОЯВИЛСЯ БОСС:</bold></gradient> " + rawName
                        + "\n<white>Координаты: <gold>" + (int) loc.getX() + " " + (int) loc.getY() + " " + (int) loc.getZ()
                        + " <gray>(" + loc.getWorld().getName() + ") • Время: <yellow>30 мин.\n"
        ));

        startBossTracker(rawName);
    }
        private Component formatBossBarTitle(String rawName, int secondsLeft) {
        int mins = secondsLeft / 60;
        int secs = secondsLeft % 60;
        String timeStr = String.format("%02d:%02d", mins, secs);
        return plugin.mm().deserialize(rawName + " <gray>• <white>Осталось: <gold>" + timeStr);
    }

    private void startBossTracker(String rawName) {
        bossTask = new BukkitRunnable() {
            int ticksCounter = 0;

            @Override
            public void run() {
                if (activeBoss == null || activeBoss.isDead() || !activeBoss.isValid()) {
                    despawnBoss();
                    return;
                }

                if (bossSecondsLeft <= 0) {
                    Bukkit.broadcast(plugin.mm().deserialize(
                            "\n<gradient:#FF2A1F:#FF5500><bold>⌛ ВРЕМЯ ВЫШЛО!</bold></gradient> <white>Босса не успели убить за 30 минут, и он исчез.\n"
                    ));
                    despawnBoss();
                    return;
                }

                double maxHp = activeBoss.getAttribute(Attribute.MAX_HEALTH) != null
                        ? activeBoss.getAttribute(Attribute.MAX_HEALTH).getValue() : 500.0;
                double currentHp = activeBoss.getHealth();
                float progress = (float) Math.max(0.0, Math.min(1.0, currentHp / maxHp));

                bossBar.progress(progress);
                bossBar.name(formatBossBarTitle(rawName, bossSecondsLeft));

                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.showBossBar(bossBar);
                }

                if (!minionsSpawned && currentHp <= maxHp * 0.5) {
                    minionsSpawned = true;
                    triggerMinionSummon();
                }

                if (ticksCounter > 0 && ticksCounter % 18 == 0) {
                    triggerShockwaveAbility();
                }

                if (ticksCounter > 0 && ticksCounter % 25 == 0) {
                    triggerLightningAbility();
                }

                ticksCounter++;
                bossSecondsLeft--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void triggerShockwaveAbility() {
        List<Player> nearbyPlayers = activeBoss.getNearbyEntities(8.0, 5.0, 8.0).stream()
                .filter(e -> e instanceof Player p && p.getGameMode() == GameMode.SURVIVAL)
                .map(e -> (Player) e)
                .toList();
        if (nearbyPlayers.isEmpty()) return;

        Location center = activeBoss.getLocation();
        World world = center.getWorld();

        world.playSound(center, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.2f, 0.8f);
        world.spawnParticle(Particle.FLAME, center.clone().add(0, 0.5, 0), 60, 3.5, 0.3, 3.5, 0.08);
        world.spawnParticle(Particle.EXPLOSION, center.clone().add(0, 1.0, 0), 3);

        for (Player target : nearbyPlayers) {
            Vector push = target.getLocation().toVector().subtract(center.toVector());
            if (push.lengthSquared() < 0.01) push = new Vector(1, 0, 0);
            push.normalize().multiply(1.4).setY(0.65);
            target.setVelocity(push);
            target.damage(4.0);
            target.sendMessage(plugin.mm().deserialize("<gold>💥 Босс сотряс землю ударной волной!"));
        }
    }

    private void triggerLightningAbility() {
        List<Player> nearbyPlayers = activeBoss.getNearbyEntities(14.0, 10.0, 14.0).stream()
                .filter(e -> e instanceof Player p && p.getGameMode() == GameMode.SURVIVAL)
                .map(e -> (Player) e)
                .toList();
        if (nearbyPlayers.isEmpty()) return;

        Player target = nearbyPlayers.get(random.nextInt(nearbyPlayers.size()));
        Location tLoc = target.getLocation();

        tLoc.getWorld().strikeLightningEffect(tLoc);
        target.damage(6.0);
        target.setVelocity(new Vector(0, 0.5, 0));
        target.sendMessage(plugin.mm().deserialize("<yellow>⚡ Босс призвал на вас удар молнии!"));
    }

    private void triggerMinionSummon() {
        Location center = activeBoss.getLocation();
        World world = center.getWorld();

        world.playSound(center, Sound.ENTITY_EVOKER_PREPARE_SUMMON, 1.5f, 0.8f);
        world.spawnParticle(Particle.SOUL_FIRE_FLAME, center.clone().add(0, 1.5, 0), 50, 2.0, 1.0, 2.0, 0.05);

        for (Entity e : activeBoss.getNearbyEntities(20.0, 15.0, 20.0)) {
            if (e instanceof Player p) {
                p.sendMessage(plugin.mm().deserialize("<red><bold>⚠ Босс впал в ярость и призвал стражей!"));
            }
        }

        for (int i = 0; i < 3; i++) {
            double offsetX = (random.nextDouble() * 4.0) - 2.0;
            double offsetZ = (random.nextDouble() * 4.0) - 2.0;
            WitherSkeleton minion = (WitherSkeleton) world.spawnEntity(center.clone().add(offsetX, 0.5, offsetZ), EntityType.WITHER_SKELETON);
            minion.customName(plugin.mm().deserialize("<red>Страж Босса"));
            minion.setCustomNameVisible(true);
            if (minion.getEquipment() != null) {
                minion.getEquipment().setHelmet(new ItemStack(Material.GOLDEN_HELMET));
                minion.getEquipment().setHelmetDropChance(0f);
            }
            spawnedMinions.add(minion);
        }
                }
        public void despawnBoss() {
        if (bossTask != null) {
            bossTask.cancel();
            bossTask = null;
        }
        if (bossBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(bossBar);
            }
            bossBar = null;
        }
        for (LivingEntity minion : spawnedMinions) {
            if (minion != null && !minion.isDead()) {
                minion.remove();
            }
        }
        spawnedMinions.clear();
        if (activeBoss != null && !activeBoss.isDead()) {
            activeBoss.remove();
        }
        activeBoss = null;
    }

    @EventHandler
    public void onBossDamage(EntityDamageByEntityEvent event) {
        if (activeBoss == null) return;

        if (event.getEntity().equals(activeBoss)) {
            Player damager = null;
            if (event.getDamager() instanceof Player p) {
                damager = p;
            } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
                damager = p;
            }

            if (damager != null) {
                damageMap.merge(damager.getUniqueId(), event.getFinalDamage(), Double::sum);
                tryTriggerBossDebuffAura();
            }
        }

        if (event.getDamager().equals(activeBoss) && event.getEntity() instanceof Player) {
            tryTriggerBossDebuffAura();
        }
    }

    private void tryTriggerBossDebuffAura() {
        if (random.nextDouble() >= 0.02) return;

        Location loc = activeBoss.getLocation();
        World world = loc.getWorld();

        world.playSound(loc, Sound.ENTITY_WITHER_HURT, 1.3f, 0.7f);
        world.spawnParticle(Particle.SQUID_INK, loc.clone().add(0, 1.2, 0), 35, 3.0, 1.0, 3.0, 0.05);

        for (Entity nearby : activeBoss.getNearbyEntities(8.0, 8.0, 8.0)) {
            if (nearby instanceof Player target) {
                target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 200, 0));
                target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 0));
                target.sendMessage(plugin.mm().deserialize("<dark_purple>☠ Босс выпустил ядовитую ауру! <gray>(Иссушение 10с, Отравление 5с)"));
            }
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        if (activeBoss == null || !event.getEntity().equals(activeBoss)) return;

        event.getDrops().clear();
        Location deathLoc = event.getEntity().getLocation();
        String killedBossId = this.activeBossId;

        activeBoss = null;
        despawnBoss();

        List<Map.Entry<UUID, Double>> sorted = damageMap.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
                .toList();

        int[] prizes = {
                plugin.getConfig().getInt("rewards.top1", 65000),
                plugin.getConfig().getInt("rewards.top2", 35000),
                plugin.getConfig().getInt("rewards.top3", 15000)
        };

        String rewardCmdTemplate = plugin.getConfig().getString("settings.reward-command", "eco give %player% %amount%");

        Bukkit.broadcast(plugin.mm().deserialize("\n<gradient:#FF2A1F:#FF8800><bold>🏆 БОСС ПОВЕРЖЕН! ТОП ПО УРОНУ:</bold></gradient>"));

        for (int i = 0; i < 3; i++) {
            if (i < sorted.size()) {
                UUID uuid = sorted.get(i).getKey();
                double dmg = sorted.get(i).getValue();
                OfflinePlayer offPlayer = Bukkit.getOfflinePlayer(uuid);
                String name = offPlayer.getName() != null ? offPlayer.getName() : "Неизвестный";
                int prize = prizes[i];

                Bukkit.broadcast(plugin.mm().deserialize(
                        "<gold>#" + (i + 1) + " <white>" + name + " <gray>(" + (int) dmg + " урона) — <green>+" + prize + " монет"
                ));

                String cmd = rewardCmdTemplate
                        .replace("%player%", name)
                        .replace("%amount%", String.valueOf(prize));
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            }
        }
        Bukkit.broadcast(Component.empty());

        scatterLoot(deathLoc, killedBossId);
    }

    private void scatterLoot(Location center, String bossId) {
        if (bossId == null) return;
        List<?> lootList = plugin.getConfig().getList("bosses." + bossId + ".loot");
        if (lootList == null || lootList.isEmpty()) return;

        World world = center.getWorld();

        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 1.0f);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center.clone().add(0, 1, 0), 2);

        for (Object obj : lootList) {
            if (!(obj instanceof ItemStack item) || item.getType() == Material.AIR) continue;

            double offsetX = (random.nextDouble() * 15.0) - 7.5;
            double offsetZ = (random.nextDouble() * 15.0) - 7.5;

            Location dropLoc = center.clone().add(offsetX, 1.2, offsetZ);
            Item dropped = world.dropItem(dropLoc, item.clone());

            dropped.setVelocity(new Vector(offsetX * 0.04, 0.45 + random.nextDouble() * 0.25, offsetZ * 0.04));
            world.spawnParticle(Particle.FLAME, dropLoc, 8, 0.2, 0.2, 0.2, 0.02);
        }
    }

    private ItemStack createButton(Material mat, String name, List<String> loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(plugin.mm().deserialize("<!italic>" + name));
        List<Component> lore = new ArrayList<>();
        for (String line : loreLines) {
            lore.add(plugin.mm().deserialize("<!italic>" + line));
        }
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public Map<UUID, String> getEditingBossMap() {
        return editingBossMap;
    }

    public Map<UUID, String> getAwaitingRenameMap() {
        return awaitingRenameMap;
    }
}
