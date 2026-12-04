package pl.generatory;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class GeneratoryPlugin extends JavaPlugin {

    public static final String WAND_NAME = "§6§lRóżdżka generatorów";

    public final Map<String, Gen> types = new LinkedHashMap<>();
    public final Map<String, String> placed = new HashMap<>();   // "świat;x;y;z" -> id typu
    private final Map<UUID, PlayerSettings> settings = new HashMap<>();
    private final Map<UUID, Selection> selections = new HashMap<>();

    public Economy econ;
    private File typesFile, dataFile, playersFile;
    private YamlConfiguration playersCfg;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        typesFile = new File(getDataFolder(), "generators.yml");
        dataFile = new File(getDataFolder(), "data.yml");
        playersFile = new File(getDataFolder(), "players.yml");
        if (!typesFile.exists()) saveResource("generators.yml", false);
        playersCfg = YamlConfiguration.loadConfiguration(playersFile);

        setupEconomy();
        loadTypes();
        loadData();

        Listeners ui = new Listeners(this);
        getServer().getPluginManager().registerEvents(ui, this);
        Commands cmd = new Commands(this, ui);
        getCommand("ageneratory").setExecutor(cmd);
        getCommand("ageneratory").setTabCompleter(cmd);
        getCommand("ustawienia").setExecutor(cmd);

        // przywróć wszystkie generatory (po restarcie wszystkie mają stać jako blok)
        Bukkit.getScheduler().runTask(this, this::restoreBlocks);
        getLogger().info("Wczytano " + types.size() + " typów i " + placed.size() + " generatorów. Vault: " + (econ != null));
    }

    @Override
    public void onDisable() {
        restoreBlocks(); // nie zostawiaj bedrocka po wyłączeniu
        saveData();
    }

    private void setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) return;
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp != null) econ = rsp.getProvider();
    }

    // ---------------------------------------------------------------- typy

    public void loadTypes() {
        types.clear();
        YamlConfiguration c = YamlConfiguration.loadConfiguration(typesFile);
        ConfigurationSection sec = c.getConfigurationSection("generators");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) continue;
            Gen g = new Gen(id.toLowerCase());
            g.name = s.getString("name", id);
            g.block = mat(s.getString("block"), Material.STONE);
            g.placeholder = mat(s.getString("placeholder"), Material.BEDROCK);
            g.drop = mat(s.getString("drop"), Material.COBBLESTONE);
            g.amount = Math.max(1, s.getInt("amount", 1));
            g.respawn = Math.max(1, s.getInt("respawn", 5));
            g.price = s.getDouble("price", 1.0);
            g.sellable = s.getBoolean("sellable", true);
            types.put(g.id, g);
        }
    }

    public void saveTypes() {
        YamlConfiguration c = new YamlConfiguration();
        for (Gen g : types.values()) {
            String p = "generators." + g.id + ".";
            c.set(p + "name", g.name);
            c.set(p + "block", g.block.name());
            c.set(p + "placeholder", g.placeholder.name());
            c.set(p + "drop", g.drop.name());
            c.set(p + "amount", g.amount);
            c.set(p + "respawn", g.respawn);
            c.set(p + "price", g.price);
            c.set(p + "sellable", g.sellable);
        }
        try { c.save(typesFile); } catch (IOException e) { e.printStackTrace(); }
    }

    public static Material mat(String s, Material def) {
        if (s == null) return def;
        Material m = Material.matchMaterial(s);
        return m == null ? def : m;
    }

    public static String color(String s) {
        return s.replace('&', '§');
    }

    // ---------------------------------------------------------------- dane

    private void loadData() {
        placed.clear();
        YamlConfiguration c = YamlConfiguration.loadConfiguration(dataFile);
        for (String line : c.getStringList("placed")) {
            String[] p = line.split(";");
            if (p.length == 5) placed.put(p[0] + ";" + p[1] + ";" + p[2] + ";" + p[3], p[4]);
        }
    }

    public void saveData() {
        YamlConfiguration c = new YamlConfiguration();
        List<String> list = new ArrayList<>(placed.size());
        for (Map.Entry<String, String> e : placed.entrySet()) list.add(e.getKey() + ";" + e.getValue());
        c.set("placed", list);
        try { c.save(dataFile); } catch (IOException e) { e.printStackTrace(); }
    }

    public String key(Block b) {
        return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

    private Block blockFromKey(String key) {
        String[] p = key.split(";");
        World w = Bukkit.getWorld(p[0]);
        if (w == null) return null;
        return w.getBlockAt(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
    }

    public void restoreBlocks() {
        for (Map.Entry<String, String> e : new ArrayList<>(placed.entrySet())) {
            Gen g = types.get(e.getValue());
            Block b = blockFromKey(e.getKey());
            if (g != null && b != null) b.setType(g.block, false);
        }
    }

    /** Po zmianie bloku typu – odśwież już postawione generatory. */
    public void refreshType(Gen g) {
        for (Map.Entry<String, String> e : placed.entrySet()) {
            if (!e.getValue().equals(g.id)) continue;
            Block b = blockFromKey(e.getKey());
            if (b != null) b.setType(g.block, false);
        }
    }

    /** Usuwa typ razem z jego postawionymi generatorami. */
    public int removeType(String id) {
        int n = 0;
        Iterator<Map.Entry<String, String>> it = placed.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, String> e = it.next();
            if (!e.getValue().equals(id)) continue;
            Block b = blockFromKey(e.getKey());
            if (b != null) b.setType(Material.AIR, false);
            it.remove();
            n++;
        }
        types.remove(id);
        saveTypes();
        saveData();
        return n;
    }

    // ---------------------------------------------------------------- region

    /** @return liczba postawionych bloków, -1 gdy region za duży */
    public int fill(Selection s, Gen g) {
        World w = s.p1.getWorld();
        int x1 = Math.min(s.p1.getBlockX(), s.p2.getBlockX()), x2 = Math.max(s.p1.getBlockX(), s.p2.getBlockX());
        int y1 = Math.min(s.p1.getBlockY(), s.p2.getBlockY()), y2 = Math.max(s.p1.getBlockY(), s.p2.getBlockY());
        int z1 = Math.min(s.p1.getBlockZ(), s.p2.getBlockZ()), z2 = Math.max(s.p1.getBlockZ(), s.p2.getBlockZ());
        long total = (long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1);
        if (total > getConfig().getInt("max-blocks", 50000)) return -1;
        boolean onlyAir = getConfig().getBoolean("fill-only-air", false);
        int c = 0;
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (onlyAir && !b.getType().isAir()) continue;
                    b.setType(g.block, false);
                    placed.put(key(b), g.id);
                    c++;
                }
        saveData();
        return c;
    }

    /** Usuwa generatory z zaznaczonego regionu. */
    public int clear(Selection s) {
        World w = s.p1.getWorld();
        int x1 = Math.min(s.p1.getBlockX(), s.p2.getBlockX()), x2 = Math.max(s.p1.getBlockX(), s.p2.getBlockX());
        int y1 = Math.min(s.p1.getBlockY(), s.p2.getBlockY()), y2 = Math.max(s.p1.getBlockY(), s.p2.getBlockY());
        int z1 = Math.min(s.p1.getBlockZ(), s.p2.getBlockZ()), z2 = Math.max(s.p1.getBlockZ(), s.p2.getBlockZ());
        int c = 0;
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (placed.remove(key(b)) != null) {
                        b.setType(Material.AIR, false);
                        c++;
                    }
                }
        saveData();
        return c;
    }

    public void doFill(Player p, Selection s) {
        if (!s.complete()) { p.sendMessage("§cZaznacz oba punkty w tym samym świecie (LPM = punkt 1, PPM = punkt 2)."); return; }
        Gen g = s.type == null ? null : types.get(s.type);
        if (g == null) { p.sendMessage("§cNajpierw wybierz typ generatora: /ageneratory (kliknij w GUI) lub /ageneratory typ <id>."); return; }
        int n = fill(s, g);
        if (n < 0) p.sendMessage("§cRegion jest za duży (limit: " + getConfig().getInt("max-blocks", 50000) + " bloków).");
        else p.sendMessage("§aPostawiono §e" + n + " §agenerator(ów): " + color(g.name));
    }

    // ---------------------------------------------------------------- gracze

    public Selection sel(Player p) {
        return selections.computeIfAbsent(p.getUniqueId(), k -> new Selection());
    }

    public PlayerSettings settings(Player p) {
        return settings.computeIfAbsent(p.getUniqueId(), id -> {
            PlayerSettings s = new PlayerSettings();
            ConfigurationSection c = playersCfg.getConfigurationSection(id.toString());
            if (c != null) {
                s.autopickup = c.getBoolean("autopickup", true);
                s.autosell = c.getBoolean("autosell", false);
                s.sellFull = c.getBoolean("sell-when-full", false);
                s.messages = c.getBoolean("messages", true);
                s.sounds = c.getBoolean("sounds", true);
            } else {
                s.autopickup = getConfig().getBoolean("defaults.autopickup", true);
                s.autosell = getConfig().getBoolean("defaults.autosell", false);
                s.sellFull = getConfig().getBoolean("defaults.sell-when-full", false);
                s.messages = getConfig().getBoolean("defaults.messages", true);
                s.sounds = getConfig().getBoolean("defaults.sounds", true);
            }
            return s;
        });
    }

    public void saveSettings(Player p) {
        PlayerSettings s = settings(p);
        String k = p.getUniqueId().toString() + ".";
        playersCfg.set(k + "autopickup", s.autopickup);
        playersCfg.set(k + "autosell", s.autosell);
        playersCfg.set(k + "sell-when-full", s.sellFull);
        playersCfg.set(k + "messages", s.messages);
        playersCfg.set(k + "sounds", s.sounds);
        try { playersCfg.save(playersFile); } catch (IOException e) { e.printStackTrace(); }
    }

    // ---------------------------------------------------------------- drop

    /** Wydaje drop z generatora wg ustawień gracza. */
    public void give(Player p, Gen g, Block b) {
        PlayerSettings s = settings(p);
        boolean canSell = g.sellable && econ != null;

        if (canSell && s.autosell) {
            sell(p, s, g, g.amount);
            return;
        }
        if (s.autopickup) {
            Map<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack(g.drop, g.amount));
            if (!left.isEmpty()) {
                int rest = 0;
                for (ItemStack l : left.values()) rest += l.getAmount();
                if (canSell && s.sellFull) {
                    sell(p, s, g, rest);
                } else {
                    for (ItemStack l : left.values())
                        b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 1, 0.5), l);
                    if (s.messages) actionbar(p, "§cEkwipunek pełny!");
                }
            }
            if (s.sounds) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.3f, 1f);
        } else {
            b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 1, 0.5), new ItemStack(g.drop, g.amount));
        }
    }

    private void sell(Player p, PlayerSettings s, Gen g, int amount) {
        double money = amount * g.price;
        econ.depositPlayer(p, money);
        if (s.messages) actionbar(p, "§a+" + String.format("%.2f", money) + "$ §7(" + amount + "x " + color(g.name) + "§7)");
        if (s.sounds) p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4f, 1.3f);
    }

    public void actionbar(Player p, String text) {
        p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
    }

    // ---------------------------------------------------------------- różdżka

    public ItemStack wand() {
        ItemStack it = new ItemStack(Material.BLAZE_ROD);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(WAND_NAME);
        m.setLore(Arrays.asList("§7LPM §f- punkt 1", "§7PPM §f- punkt 2 (od razu stawia generatory)",
                "§7Typ wybierasz w §e/ageneratory"));
        it.setItemMeta(m);
        return it;
    }

    public boolean isWand(ItemStack it) {
        if (it == null || it.getType() != Material.BLAZE_ROD || !it.hasItemMeta()) return false;
        ItemMeta m = it.getItemMeta();
        return m.hasDisplayName() && WAND_NAME.equals(m.getDisplayName());
    }
}
