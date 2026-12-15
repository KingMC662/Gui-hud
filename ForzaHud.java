package id.forza.hud;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.*;

import java.util.*;

public class ForzaHud extends JavaPlugin implements Listener, CommandExecutor {
    private static final LegacyComponentSerializer L = LegacyComponentSerializer.legacyAmpersand();
    private static final int[] BIOME_SLOTS = {11, 12, 13, 14, 15};
    private static final int SLOT_RANDOM = 29, SLOT_1V1 = 33;

    private final Map<UUID, Integer> streak = new HashMap<>();
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final List<String> biomeIds = new ArrayList<>();

    static class Menu implements InventoryHolder {
        public Inventory getInventory() { return null; }
    }

    @Override public void onEnable() {
        saveDefaultConfig();
        ConfigurationSection s = getConfig().getConfigurationSection("biomes");
        if (s != null) biomeIds.addAll(s.getKeys(false));
        getCommand("rtp").setExecutor(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, () -> Bukkit.getOnlinePlayers().forEach(this::updateBoard), 20L, 20L);
    }

    // ---------- GUI ----------
    @Override public boolean onCommand(CommandSender snd, Command c, String l, String[] a) {
        if (snd instanceof Player p) openMenu(p);
        return true;
    }

    private ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(L.deserialize(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        List<Component> lines = new ArrayList<>();
        for (String s : lore) lines.add(L.deserialize(s).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        meta.lore(lines);
        it.setItemMeta(meta);
        return it;
    }

    private int playing(String world) {
        World w = Bukkit.getWorld(world);
        return w == null ? 0 : w.getPlayerCount();
    }

    public void openMenu(Player p) {
        Inventory inv = Bukkit.createInventory(new Menu(), 36, L.deserialize("&a&lRANDOM TELEPORT"));
        ItemStack bg = item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 36; i++) inv.setItem(i, bg);
        for (int i = 0; i < biomeIds.size() && i < BIOME_SLOTS.length; i++) {
            ConfigurationSection b = getConfig().getConfigurationSection("biomes." + biomeIds.get(i));
            int n = playing(b.getString("world"));
            String dot = n > 0 ? "&a● " : "&8● ";
            inv.setItem(BIOME_SLOTS[i], item(Material.valueOf(b.getString("material", "GRASS_BLOCK")),
                    b.getString("name"), dot + "&7" + n + " playing", "", "&a▶ Klik untuk teleport"));
        }
        inv.setItem(SLOT_RANDOM, item(Material.EMERALD_BLOCK, "&a&l✦ RANDOM BIOME TELEPORT", "&7Teleport ke biome acak"));
        inv.setItem(SLOT_1V1, item(Material.IRON_SWORD, "&b&l⚔ SWITCH TO 1V1 QUEUE", "&7Masuk antrean 1v1"));
        p.openInventory(inv);
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        for (int i = 0; i < BIOME_SLOTS.length && i < biomeIds.size(); i++)
            if (slot == BIOME_SLOTS[i]) { teleport(p, biomeIds.get(i)); return; }
        if (slot == SLOT_RANDOM && !biomeIds.isEmpty())
            teleport(p, biomeIds.get(new Random().nextInt(biomeIds.size())));
        else if (slot == SLOT_1V1) { p.closeInventory(); p.performCommand("queue 1v1"); }
    }

    private void teleport(Player p, String id) {
        ConfigurationSection b = getConfig().getConfigurationSection("biomes." + id);
        World w = Bukkit.getWorld(b.getString("world"));
        p.closeInventory();
        if (w == null) { p.sendMessage(L.deserialize("&cArena belum tersedia.")); return; }
        int r = b.getInt("radius", 500);
        Random rnd = new Random();
        int x = rnd.nextInt(r * 2 + 1) - r, z = rnd.nextInt(r * 2 + 1) - r;
        Location loc = new Location(w, x + .5, w.getHighestBlockYAt(x, z) + 1, z + .5);
        p.teleportAsync(loc);
        p.sendMessage(L.deserialize("&aTeleport ke " + b.getString("name")));
    }

    // ---------- Sidebar HUD ----------
    @EventHandler public void onJoin(PlayerJoinEvent e) { updateBoard(e.getPlayer()); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { boards.remove(e.getPlayer().getUniqueId()); streak.remove(e.getPlayer().getUniqueId()); }
    @EventHandler public void onDeath(PlayerDeathEvent e) {
        streak.put(e.getEntity().getUniqueId(), 0);
        Player k = e.getEntity().getKiller();
        if (k != null) streak.merge(k.getUniqueId(), 1, Integer::sum);
    }

    private void updateBoard(Player p) {
        Scoreboard sb = boards.computeIfAbsent(p.getUniqueId(), id -> {
            Scoreboard s = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = s.registerNewObjective("hud", Criteria.DUMMY, Component.empty());
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            for (int i = 0; i < 10; i++) {
                Team t = s.registerNewTeam("l" + i);
                String entry = ChatColor.values()[i].toString() + ChatColor.RESET;
                t.addEntry(entry);
                o.getScore(entry).setScore(10 - i);
            }
            return s;
        });
        sb.getObjective("hud").displayName(L.deserialize("&b&lFORZA PRACTICE"));
        int kills = p.getStatistic(Statistic.PLAYER_KILLS), deaths = p.getStatistic(Statistic.DEATHS);
        int st = streak.getOrDefault(p.getUniqueId(), 0);
        double kd = deaths == 0 ? kills : (double) kills / deaths;
        int mins = p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20 / 60;
        String[] lines = {
            "&b⚡ &f" + p.getName() + " &7" + p.getPing() + "ms", " ",
            "&c⚔ &fKills &c" + kills, "&6☠ &fDeaths &c" + deaths,
            "&d★ &fStreak &d" + st + " &7(" + String.format("%.2f", kd) + " KD)",
            "&a● &fOnline &a" + Bukkit.getOnlinePlayers().size(), "&e⌚ &fPlaytime &e" + mins + "m",
            "  ", "&7↗ " + getConfig().getString("server-ip"), "   "
        };
        for (int i = 0; i < lines.length; i++) sb.getTeam("l" + i).prefix(L.deserialize(lines[i]));
        p.setScoreboard(sb);
    }
}
