package ru.magmaworld.events;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

public class MagmaEvents extends JavaPlugin {

    private static MagmaEvents instance;
    private EventManager eventManager;
    private BossManager bossManager;
    private final MiniMessage mm = MiniMessage.miniMessage();

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        this.bossManager = new BossManager(this);
        this.eventManager = new EventManager(this, bossManager);

        getServer().getPluginManager().registerEvents(new MenuListener(this, eventManager, bossManager), this);
        getServer().getPluginManager().registerEvents(bossManager, this);

        eventManager.startScheduler();
        getLogger().info("MagmaBosses успешно запущен!");
    }

    @Override
    public void onDisable() {
        if (bossManager != null) {
            bossManager.despawnBoss();
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (command.getName().equalsIgnoreCase("golos")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Команда только для игроков.");
                return true;
            }
            if (!eventManager.isVotingActive()) {
                player.sendMessage(mm.deserialize("<red>Сейчас голосование за ивент не проводится!"));
                return true;
            }
            eventManager.openVoteMenu(player);
            return true;
        }

        if (command.getName().equalsIgnoreCase("bossadmin")) {
            if (!sender.hasPermission("magmabosses.admin")) {
                sender.sendMessage(mm.deserialize("<red>У вас нет прав!"));
                return true;
            }
            if (args.length == 0) {
                if (sender instanceof Player player) {
                    bossManager.openBossListMenu(player);
                } else {
                    sender.sendMessage("Используйте: /bossadmin <setspawn|vote|spawnboss|create|reload>");
                }
                return true;
            }

            switch (args[0].toLowerCase()) {
                case "setspawn" -> {
                    if (sender instanceof Player player) {
                        bossManager.setSpawnLocation(player.getLocation());
                        player.sendMessage(mm.deserialize("<green>Точка спавна Боссов установлена на ваши координаты!"));
                    }
                }
                case "vote" -> {
                    eventManager.forceStartVoting();
                    sender.sendMessage(mm.deserialize("<green>Голосование за ивент запущено принудительно!"));
                }
                case "spawnboss" -> {
                    if (args.length >= 2) {
                        bossManager.spawnSpecificBoss(args[1]);
                    } else {
                        bossManager.spawnRandomBoss();
                    }
                    sender.sendMessage(mm.deserialize("<green>Босс заспавнен вручную!"));
                }
                case "create" -> {
                    String name = args.length >= 2
                            ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                            : "<gradient:#FF2A1F:#FF8800><bold>Новый Босс</bold></gradient>";
                    String id = bossManager.createNewBoss(name);
                    sender.sendMessage(mm.deserialize("<green>Создан новый босс: " + name + " <gray>(ID: " + id + ")"));
                    if (sender instanceof Player player) {
                        bossManager.openBossEditor(player, id);
                    }
                }
                case "reload" -> {
                    reloadConfig();
                    sender.sendMessage(mm.deserialize("<green>Конфигурация MagmaBosses перезагружена!"));
                }
                default -> sender.sendMessage(mm.deserialize("<yellow>Команды: /bossadmin (меню), create <имя>, setspawn, vote, spawnboss [id], reload"));
            }
            return true;
        }
        return false;
    }

    public static MagmaEvents getInstance() {
        return instance;
    }

    public MiniMessage mm() {
        return mm;
    }
}
